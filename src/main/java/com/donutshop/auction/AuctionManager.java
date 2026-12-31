package com.donutshop.auction;

import com.donutshop.economy.Economy;
import com.donutshop.economy.Money;
import com.donutshop.gui.G;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** All auction logic. Runs only on the server thread, so purchases cannot overlap. */
public final class AuctionManager {
	private AuctionManager() {}

	private static final int MAX_LISTINGS_PER_PLAYER = 45;
	private static final long MAX_PRICE_CENTS = 100_000_000_000_000L; // $1T
	private static final Pattern PRICE = Pattern.compile("([0-9]+(\\.[0-9]+)?)([kmbt]?)");

	private static List<MarketGenerator.Offer> market;
	private static long marketSeed;
	private static int ticks;

	public static AuctionState state(MinecraftServer server) {
		return server.getOverworld().getPersistentStateManager().getOrCreate(AuctionState.TYPE);
	}

	/** Call when a server starts so nothing carries over between worlds. */
	public static void reset() {
		market = null;
	}

	/** Player listings (newest first), then the NPC market from cheap to expensive. */
	public static List<MarketGenerator.Offer> offers(MinecraftServer server) {
		AuctionState s = state(server);
		long now = server.getOverworld().getTime();
		if (s.seed == 0 || now - s.restockedAt > AuctionConfig.get().restockMinutes * 1200L) {
			s.seed = ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
			s.restockedAt = now;
			s.sold.clear();
			s.markDirty();
		}
		if (market == null || marketSeed != s.seed) {
			market = MarketGenerator.market(server, s.seed);
			marketSeed = s.seed;
		}
		List<MarketGenerator.Offer> out = new ArrayList<>(playerOffers(server));
		for (MarketGenerator.Offer o : market) {
			if (!s.sold.contains(o.botId())) out.add(o);
		}
		return out;
	}

	public static List<MarketGenerator.Offer> playerOffers(MinecraftServer server) {
		List<MarketGenerator.Offer> out = new ArrayList<>();
		for (AuctionState.PlayerListing l : state(server).listings) {
			out.add(0, new MarketGenerator.Offer(l.stack().copy(), l.price(), l.sellerName(), -1, l.id()));
		}
		return out;
	}

	public static List<Item> findItems(String query) {
		String wanted = query.trim().toLowerCase(Locale.ROOT).replace("minecraft:", "").replace(' ', '_');
		List<Item> partial = new ArrayList<>();
		for (Item item : Registries.ITEM) {
			Identifier id = Registries.ITEM.getId(item);
			if (!MarketGenerator.tradable(item)) continue;
			if (id.getPath().equals(wanted)) return List.of(item);
			boolean all = true;
			for (String word : wanted.split("_")) all &= id.getPath().contains(word);
			if (all) partial.add(item);
		}
		return partial;
	}

	/** Returns cents, or -1 if the text is not a valid price. Accepts 500, 2.5k, 700M, 1b. */
	public static long parsePrice(String text) {
		Matcher m = PRICE.matcher(text.toLowerCase(Locale.ROOT));
		if (!m.matches()) return -1;
		double mult = switch (m.group(3)) {
			case "k" -> 1e3;
			case "m" -> 1e6;
			case "b" -> 1e9;
			case "t" -> 1e12;
			default -> 1;
		};
		double cents = Double.parseDouble(m.group(1)) * mult * 100;
		return cents < 1 || cents > MAX_PRICE_CENTS ? -1 : Math.round(cents);
	}

	public static boolean list(ServerPlayerEntity player, MinecraftServer server, long price) {
		ItemStack held = player.getMainHandStack();
		if (held.isEmpty()) return error(player, "Hold the item you want to sell.");
		if (!MarketGenerator.tradable(held.getItem())) {
			return error(player, "That item can't be auctioned.");
		}
		AuctionState s = state(server);
		String uuid = player.getUuid().toString();
		if (s.listings.stream().filter(l -> l.seller().equals(uuid)).count() >= MAX_LISTINGS_PER_PLAYER) {
			return error(player, "You have too many listings.");
		}
		ItemStack stack = held.copy();
		player.setStackInHand(Hand.MAIN_HAND, ItemStack.EMPTY);
		long sellAt = server.getOverworld().getTime() + delayTicks(price);
		s.listings.add(new AuctionState.PlayerListing(UUID.randomUUID().toString(), uuid,
				player.getName().getString(), stack, price, sellAt));
		s.markDirty();
		G.msg(player, G.t("Listed " + describe(stack) + " for " + Money.format(price), Formatting.GREEN));
		return true;
	}

	/** Cheap = 10s, mid = 20s, then progressively longer, with up to 50% extra. */
	private static long delayTicks(long cents) {
		double dollars = cents / 100.0;
		int seconds = dollars < 10_000 ? 10 : dollars < 1_000_000 ? 20
				: dollars < 100_000_000 ? 60 : dollars < 1_000_000_000 ? 180 : 300;
		return (long) (seconds * 20 * (1 + ThreadLocalRandom.current().nextDouble() * 0.5));
	}

	/** Returns true if the purchase went through. */
	public static boolean buy(ServerPlayerEntity buyer, MinecraftServer server, MarketGenerator.Offer offer) {
		AuctionState s = state(server);
		AuctionState.PlayerListing listing = null;
		if (offer.playerId() != null) {
			listing = s.listings.stream().filter(l -> l.id().equals(offer.playerId())).findFirst().orElse(null);
			if (listing == null) return error(buyer, "That listing is gone.");
			if (listing.seller().equals(buyer.getUuid().toString())) {
				return error(buyer, "That's yours. Cancel it from Your Items.");
			}
		} else if (offer.botId() >= 0 && s.sold.contains(offer.botId())) {
			return error(buyer, "That listing is gone.");
		}
		if (!Economy.take(server, buyer.getUuid(), offer.price())) return error(buyer, "You can't afford that.");

		ItemStack item = (listing != null ? listing.stack() : offer.stack()).copy();
		if (listing != null) {
			s.listings.remove(listing);
			pay(server, listing, buyer.getName().getString());
		} else if (offer.botId() >= 0) {
			s.sold.add(offer.botId());
		}
		s.markDirty();
		G.msg(buyer, G.t("Bought " + describe(item) + " for " + Money.format(offer.price()), Formatting.GREEN));
		give(buyer, server, item);
		return true;
	}

	public static void cancel(ServerPlayerEntity player, MinecraftServer server, String listingId) {
		AuctionState s = state(server);
		for (AuctionState.PlayerListing l : s.listings) {
			if (l.id().equals(listingId) && l.seller().equals(player.getUuid().toString())) {
				s.listings.remove(l);
				s.markDirty();
				give(player, server, l.stack().copy());
				return;
			}
		}
	}

	/** Moves what fits into the main inventory; any remainder stays in the given stack. */
	public static void insert(ServerPlayerEntity player, ItemStack stack) {
		PlayerInventory inv = player.getInventory();
		for (int i = 0; i < 36 && !stack.isEmpty(); i++) {
			ItemStack slot = inv.getStack(i);
			if (!slot.isEmpty() && ItemStack.areItemsAndComponentsEqual(slot, stack)) {
				int n = Math.min(stack.getCount(), slot.getMaxCount() - slot.getCount());
				if (n > 0) {
					slot.increment(n);
					stack.decrement(n);
				}
			}
		}
		for (int i = 0; i < 36 && !stack.isEmpty(); i++) {
			if (inv.getStack(i).isEmpty()) inv.setStack(i, stack.split(stack.getMaxCount()));
		}
		inv.markDirty();
	}

	private static void give(ServerPlayerEntity player, MinecraftServer server, ItemStack stack) {
		insert(player, stack);
		if (stack.isEmpty()) return;
		AuctionState s = state(server);
		s.mail.computeIfAbsent(player.getUuid().toString(), k -> new ArrayList<>()).add(stack);
		s.markDirty();
		G.msg(player, G.t("Inventory full. The rest is in /ah mail", Formatting.YELLOW));
	}

	private static void pay(MinecraftServer server, AuctionState.PlayerListing l, String buyerName) {
		UUID seller = UUID.fromString(l.seller());
		Economy.add(server, seller, l.price());
		String text = buyerName + " bought your " + describe(l.stack()) + " for " + Money.format(l.price()) + "!";
		ServerPlayerEntity online = server.getPlayerManager().getPlayer(seller);
		if (online != null) {
			G.msg(online, G.t(text, Formatting.GREEN));
			G.success(online);
		} else {
			state(server).notices.computeIfAbsent(l.seller(), k -> new ArrayList<>()).add(text);
		}
	}

	public static void tick(MinecraftServer server) {
		if (++ticks % 20 != 0) return;
		AuctionState s = state(server);
		if (s.listings.isEmpty()) return;
		AuctionConfig cfg = AuctionConfig.get();
		long now = server.getOverworld().getTime();
		for (AuctionState.PlayerListing l : new ArrayList<>(s.listings)) {
			if (now < l.sellAt()) continue;
			int i = s.listings.indexOf(l);
			double fair = MarketGenerator.estimate(l.stack().getItem()) * l.stack().getCount() * 100;
			boolean tooDear = cfg.maxPriceMultiplier > 0 && l.price() > fair * cfg.maxPriceMultiplier;
			if (tooDear || ThreadLocalRandom.current().nextDouble() >= cfg.buyChance) {
				s.listings.set(i, new AuctionState.PlayerListing(l.id(), l.seller(), l.sellerName(),
						l.stack(), l.price(), now + delayTicks(l.price())));
			} else {
				s.listings.remove(i);
				pay(server, l, randomBuyer());
			}
			s.markDirty();
		}
	}

	private static String randomBuyer() {
		String[] names = {"PearlKing", "Mossy_Fox", "Lucid77", "notSteve", "Zyro", "Quartzy", "Orbit_"};
		return "[NPC] " + names[ThreadLocalRandom.current().nextInt(names.length)];
	}

	public static void deliverNotices(ServerPlayerEntity player, MinecraftServer server) {
		AuctionState s = state(server);
		List<String> waiting = s.notices.remove(player.getUuid().toString());
		if (waiting == null) return;
		waiting.forEach(text -> G.msg(player, G.t(text, Formatting.GREEN)));
		s.markDirty();
	}

	public static String describe(ItemStack stack) {
		return (stack.getCount() > 1 ? stack.getCount() + "x " : "") + stack.getName().getString();
	}

	private static boolean error(ServerPlayerEntity player, String text) {
		G.msg(player, G.t(text, Formatting.RED));
		G.fail(player);
		return false;
	}
}

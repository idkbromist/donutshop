package com.donutshop.auction;

import com.donutshop.economy.Economy;
import com.donutshop.economy.Money;
import com.donutshop.gui.G;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** Buy orders. Runs only on the server thread. */
public final class OrderManager {
	private OrderManager() {}

	/** NPC sellers ignore player orders paying less than this share of the estimated value. */
	private static final double MIN_PRICE_SHARE = 0.8;
	private static final long MAX_TOTAL_CENTS = 100_000_000_000_000L;
	private static final int MAX_ORDERS = 45;

	/** botId is -1 for a player's order, whose id is then in playerId. */
	public record Order(ItemStack item, int amount, int delivered, long priceEach, String buyer,
			int botId, String playerId) {}

	private static List<Order> market;
	private static long marketSeed;
	private static int ticks;

	public static void reset() {
		market = null;
	}

	private static OrderState state(MinecraftServer server) {
		return server.getOverworld().getPersistentStateManager().getOrCreate(OrderState.TYPE);
	}

	/** NPC orders, sorted so later pages are worth more. Finished ones are left out. */
	public static List<Order> npcOrders(MinecraftServer server) {
		OrderState s = state(server);
		long now = server.getOverworld().getTime();
		if (s.seed == 0 || now - s.restockedAt > AuctionConfig.get().restockMinutes * 1200L) {
			s.seed = ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
			s.restockedAt = now;
			s.progress.clear();
			s.markDirty();
		}
		if (market == null || marketSeed != s.seed) {
			market = generate(server, s.seed);
			marketSeed = s.seed;
		}
		List<Order> out = new ArrayList<>();
		for (Order o : market) {
			int done = s.progress.getOrDefault(Integer.toString(o.botId()), 0);
			if (done < o.amount()) {
				out.add(new Order(o.item(), o.amount(), done, o.priceEach(), o.buyer(), o.botId(), null));
			}
		}
		return out;
	}

	public static List<Order> ownOrders(ServerPlayerEntity player, MinecraftServer server) {
		List<Order> out = new ArrayList<>();
		for (OrderState.PlayerOrder p : state(server).orders) {
			if (p.buyer().equals(player.getUuid().toString())) {
				out.add(new Order(p.item().copy(), p.amount(), p.delivered(), p.priceEach(), "You", -1, p.id()));
			}
		}
		return out;
	}

	private static List<Order> generate(MinecraftServer server, long seed) {
		Random r = new Random(seed);
		List<Item> pool = new ArrayList<>();
		for (String key : AuctionConfig.get().prices.keySet()) {
			Identifier id = Identifier.tryParse(key);
			if (id != null) {
				Registries.ITEM.getOptionalValue(id).filter(MarketGenerator::tradable).ifPresent(pool::add);
			}
		}
		List<Order> list = new ArrayList<>();
		for (int i = 0; i < AuctionConfig.get().pages * 45 && !pool.isEmpty(); i++) {
			Item item = pool.get(r.nextInt(pool.size()));
			ItemStack stack = new ItemStack(item);
			if (Registries.ITEM.getId(item).getPath().equals("elytra")) {
				enchant(server, stack, "unbreaking", 3);
				enchant(server, stack, "mending", 1);
			}
			int amount = stack.getMaxCount() > 1 ? stack.getMaxCount() * (1 + r.nextInt(10)) : 1 + r.nextInt(3);
			double share = 0.5 + r.nextDouble() * 0.3;
			long each = Math.max(100, Math.round(MarketGenerator.estimate(item) * share) * 100);
			String buyer = "[NPC] " + MarketGenerator.randomName(r);
			list.add(new Order(stack, amount, 0, each, buyer, 0, null));
		}
		list.sort(Comparator.comparingDouble(o -> (double) o.priceEach() * o.amount()));
		List<Order> numbered = new ArrayList<>();
		for (int i = 0; i < list.size(); i++) {
			Order o = list.get(i);
			numbered.add(new Order(o.item(), o.amount(), 0, o.priceEach(), o.buyer(), i, null));
		}
		return numbered;
	}

	private static void enchant(MinecraftServer server, ItemStack stack, String name, int level) {
		Registry<Enchantment> registry = server.getRegistryManager().getOrThrow(RegistryKeys.ENCHANTMENT);
		registry.getEntry(Identifier.of("minecraft", name)).ifPresent(e -> stack.addEnchantment(e, level));
	}

	private static boolean matches(ItemStack held, ItemStack wanted) {
		if (held.isEmpty() || held.getItem() != wanted.getItem()) return false;
		var required = EnchantmentHelper.getEnchantments(wanted);
		var have = EnchantmentHelper.getEnchantments(held);
		for (var entry : required.getEnchantments()) {
			if (have.getLevel(entry) < required.getLevel(entry)) return false;
		}
		return true;
	}

	/** Sells matching inventory items into an NPC order. */
	public static void deliver(ServerPlayerEntity player, MinecraftServer server, Order order) {
		OrderState s = state(server);
		String key = Integer.toString(order.botId());
		int done = s.progress.getOrDefault(key, 0);
		// The market may have restocked while the screen was open.
		if (market == null || order.botId() < 0 || order.botId() >= market.size()
				|| market.get(order.botId()).item() != order.item()) {
			error(player, "That order is gone.");
			return;
		}
		PlayerInventory inv = player.getInventory();
		int taken = 0;
		for (int i = 0; i < 36 && done + taken < order.amount(); i++) {
			ItemStack held = inv.getStack(i);
			if (!matches(held, order.item())) continue;
			int n = Math.min(held.getCount(), order.amount() - done - taken);
			held.decrement(n);
			taken += n;
		}
		if (taken == 0) {
			error(player, "You have nothing that matches this order.");
			return;
		}
		inv.markDirty();
		s.progress.put(key, done + taken);
		s.markDirty();
		long pay = order.priceEach() * taken;
		Economy.add(server, player.getUuid(), pay);
		G.msg(player, G.t("Delivered " + taken + "x " + order.item().getName().getString() + " for "
				+ Money.format(pay), Formatting.GREEN));
		G.success(player);
	}

	public static boolean create(ServerPlayerEntity player, MinecraftServer server, String itemName,
			int amount, long priceEach) {
		List<Item> found = AuctionManager.findItems(itemName);
		if (found.size() != 1) return error(player, "Type the exact item name, e.g. netherite sword");
		if (priceEach > MAX_TOTAL_CENTS / amount) return error(player, "The total can't be over $1T.");
		if (ownOrders(player, server).size() >= MAX_ORDERS) return error(player, "You have too many orders.");
		if (!Economy.take(server, player.getUuid(), priceEach * amount)) {
			return error(player, "You need " + Money.format(priceEach * amount));
		}
		OrderState s = state(server);
		s.orders.add(new OrderState.PlayerOrder(UUID.randomUUID().toString(), player.getUuid().toString(),
				new ItemStack(found.get(0)), amount, 0, priceEach, server.getOverworld().getTime() + delay(priceEach)));
		s.markDirty();
		G.msg(player, G.t("Order placed.", Formatting.GREEN));
		if (priceEach < MarketGenerator.estimate(found.get(0)) * 100 * MIN_PRICE_SHARE) {
			G.msg(player, G.t("Price is low, so sellers may never fill it.", Formatting.YELLOW));
		}
		return true;
	}

	public static void cancel(ServerPlayerEntity player, MinecraftServer server, String id) {
		OrderState s = state(server);
		for (OrderState.PlayerOrder p : s.orders) {
			if (p.id().equals(id) && p.buyer().equals(player.getUuid().toString())) {
				s.orders.remove(p);
				s.markDirty();
				long refund = p.priceEach() * (p.amount() - p.delivered());
				Economy.add(server, player.getUuid(), refund);
				G.msg(player, G.t("Order cancelled. Refunded " + Money.format(refund), Formatting.YELLOW));
				return;
			}
		}
	}

	private static long delay(long cents) {
		double dollars = cents / 100.0;
		int seconds = dollars < 10_000 ? 10 : dollars < 1_000_000 ? 20 : dollars < 100_000_000 ? 60 : 180;
		return (long) (seconds * 20 * (1 + ThreadLocalRandom.current().nextDouble() * 0.5));
	}

	/** NPC sellers fill player orders in parts. */
	public static void tick(MinecraftServer server) {
		if (++ticks % 20 != 0) return;
		OrderState s = state(server);
		long now = server.getOverworld().getTime();
		Random r = ThreadLocalRandom.current();
		for (OrderState.PlayerOrder p : new ArrayList<>(s.orders)) {
			if (now < p.nextAt()) continue;
			int index = s.orders.indexOf(p);
			int max = p.item().getMaxCount();
			int n = 0;
			boolean fair = p.priceEach() >= MarketGenerator.estimate(p.item().getItem()) * 100 * MIN_PRICE_SHARE;
			if (fair && r.nextDouble() < AuctionConfig.get().buyChance) {
				n = Math.min(p.amount() - p.delivered(), max > 1 ? max * 2 : 1);
				send(server, p, n, r);
			}
			if (p.delivered() + n >= p.amount()) {
				s.orders.remove(index);
			} else {
				s.orders.set(index, new OrderState.PlayerOrder(p.id(), p.buyer(), p.item(), p.amount(),
						p.delivered() + n, p.priceEach(), now + delay(p.priceEach())));
			}
			s.markDirty();
		}
	}

	private static void send(MinecraftServer server, OrderState.PlayerOrder p, int count, Random r) {
		UUID buyer = UUID.fromString(p.buyer());
		ServerPlayerEntity online = server.getPlayerManager().getPlayer(buyer);
		AuctionState mail = AuctionManager.state(server);
		int left = count;
		while (left > 0) {
			ItemStack stack = p.item().copy();
			int n = Math.min(left, stack.getMaxCount());
			stack.setCount(n);
			left -= n;
			// Half arrive new, half at about 55% durability.
			if (stack.isDamageable() && r.nextBoolean()) {
				stack.setDamage((int) (stack.getMaxDamage() * 0.45));
			}
			if (online != null) AuctionManager.insert(online, stack);
			if (!stack.isEmpty()) {
				mail.mail.computeIfAbsent(p.buyer(), k -> new ArrayList<>()).add(stack);
				mail.markDirty();
			}
		}
		String text = "[NPC] " + MarketGenerator.randomName(r) + " delivered " + count + "x "
				+ p.item().getName().getString() + " to your order. Full inventory? Check /ah mail";
		if (online != null) {
			G.msg(online, G.t(text, Formatting.GREEN));
		} else {
			mail.notices.computeIfAbsent(p.buyer(), k -> new ArrayList<>()).add(text);
			mail.markDirty();
		}
	}

	private static boolean error(ServerPlayerEntity player, String text) {
		G.msg(player, G.t(text, Formatting.RED));
		G.fail(player);
		return false;
	}
}

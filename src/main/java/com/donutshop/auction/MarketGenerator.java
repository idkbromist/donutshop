package com.donutshop.auction;

import com.donutshop.config.ItemCatalog;
import com.donutshop.config.ShopConfig;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.PotionContentsComponent;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;

/** Creates the simulated (NPC) listings. Sellers are always labelled [NPC]. */
public final class MarketGenerator {
	private MarketGenerator() {}

	/** botId is the market index, or -1 for a search result. playerId is null for NPC listings. */
	public record Offer(ItemStack stack, long price, String seller, int botId, String playerId) {}

	private static final String[] NAMES = {"xVoidWalker", "PearlKing", "Mossy_Fox", "CraftyNoob", "Lucid77",
			"ObbyDealer", "FrostByte_", "notSteve", "KelpFarmer", "Zyro", "SilentAxe", "BeeMovie22", "Quartzy",
			"RedstoneRat", "Nightfall_", "tinyCreeper", "Vexmo", "AmberPvP", "DustyBoots", "Orbit_"};

	private static final Set<String> VARIANT_ITEMS =
			Set.of("potion", "splash_potion", "lingering_potion", "tipped_arrow", "enchanted_book");

	/** Everything that can be auctioned. Admin-only items and the dragon egg are excluded. */
	public static boolean tradable(Item item) {
		Identifier id = Registries.ITEM.getId(item);
		String path = id.getPath();
		if (path.equals("air") || path.equals("dragon_egg")) return false;
		return VARIANT_ITEMS.contains(path) || !ItemCatalog.isHardBlacklisted(id);
	}

	static String randomName(Random r) {
		return NAMES[r.nextInt(NAMES.length)];
	}

	public static List<Offer> market(MinecraftServer server, long seed) {
		AuctionConfig cfg = AuctionConfig.get();
		Random r = new Random(seed);
		List<Item> pool = new ArrayList<>();
		for (String key : cfg.prices.keySet()) {
			Identifier id = Identifier.tryParse(key);
			if (id == null) continue;
			Registries.ITEM.getOptionalValue(id).filter(MarketGenerator::tradable).ifPresent(pool::add);
		}
		List<Item> everything = new ArrayList<>();
		for (Item item : Registries.ITEM) {
			if (tradable(item)) everything.add(item);
		}
		Collections.shuffle(everything, r);
		record Ranked(Offer offer, double rank) {}
		List<Ranked> ranked = new ArrayList<>();
		for (int i = 0; i < cfg.pages * 45; i++) {
			Item item = i < everything.size() || pool.isEmpty()
					? everything.get(i % everything.size())
					: pool.get(r.nextInt(pool.size()));
			Offer o = offer(server, item, r, -1);
			ranked.add(new Ranked(o, o.price() * (0.3 + r.nextDouble() * 3.0)));
		}
		ranked.sort(Comparator.comparingDouble(Ranked::rank));
		List<Offer> out = new ArrayList<>();
		for (int i = 0; i < ranked.size(); i++) {
			Offer o = ranked.get(i).offer();
			out.add(new Offer(o.stack(), o.price(), o.seller(), i, null));
		}
		return out;
	}

	public static List<Offer> search(MinecraftServer server, List<Item> items) {
		Random r = new Random();
		List<Offer> out = new ArrayList<>();
		if (items.isEmpty()) return out;
		int each = Math.max(2, 90 / items.size());
		for (Item item : items) {
			for (int i = 0; i < each; i++) out.add(offer(server, item, r, -1));
		}
		out.sort(Comparator.comparingLong(Offer::price));
		return out;
	}

	/** Estimated value in dollars of one undamaged, fully enchanted item. */
	public static double estimate(Item item) {
		String key = Registries.ITEM.getId(item).toString();
		Long price = AuctionConfig.get().prices.get(key);
		if (price != null) return price;
		ShopConfig.ItemEntry e = ShopConfig.get().entry(key);
		return e != null && e.buy > 0 ? e.buy : 100;
	}

	private static Offer offer(MinecraftServer server, Item item, Random r, int botId) {
		ItemStack stack = new ItemStack(item);
		int max = stack.getMaxCount();
		if (max > 1) stack.setCount(r.nextBoolean() ? max : 1 + r.nextInt(max));
		double value = estimate(item) * stack.getCount();
		String kind = Registries.ITEM.getId(item).getPath();
		if (kind.equals("enchanted_book")) {
			Registry<Enchantment> books = server.getRegistryManager().getOrThrow(RegistryKeys.ENCHANTMENT);
			List<Identifier> ids = new ArrayList<>(books.getIds());
			var entry = books.getEntry(ids.get(r.nextInt(ids.size()))).orElseThrow();
			int level = 1 + r.nextInt(entry.value().getMaxLevel());
			stack.addEnchantment(entry, level);
			boolean mending = entry.getIdAsString().equals("minecraft:mending");
			value = 100_000.0 * level * (mending ? 50 : 1);
		} else if (VARIANT_ITEMS.contains(kind)) {
			List<Identifier> ids = new ArrayList<>(Registries.POTION.getIds());
			var potion = Registries.POTION.getEntry(ids.get(r.nextInt(ids.size()))).orElseThrow();
			stack.set(DataComponentTypes.POTION_CONTENTS,
					PotionContentsComponent.createStack(item, potion).get(DataComponentTypes.POTION_CONTENTS));
			value = 5_000.0 * stack.getCount();
		}

		String path = Registries.ITEM.getId(item).getPath();
		String[] options = enchantOptions(path, r);
		if (options.length > 0) {
			Registry<Enchantment> registry = server.getRegistryManager().getOrThrow(RegistryKeys.ENCHANTMENT);
			double quality = r.nextDouble();
			int got = 0;
			int possible = 0;
			for (String option : options) {
				String[] p = option.split(":");
				int top = Integer.parseInt(p[1]);
				possible += top;
				if (r.nextDouble() > 0.25 + quality * 0.75) continue;
				int level = Math.max(1, top - (r.nextDouble() > quality ? 1 : 0));
				Optional<? extends RegistryEntry<Enchantment>> entry =
						registry.getEntry(Identifier.of("minecraft", p[0]));
				if (entry.isPresent() && entry.get().value().isAcceptableItem(stack)) {
					stack.addEnchantment(entry.get(), level);
					got += level;
				}
			}
			value *= 0.4 + 0.6 * got / possible;
		}
		if (stack.isDamageable() && r.nextDouble() > 0.55) {
			double left = 0.35 + r.nextDouble() * 0.6;
			stack.setDamage((int) (stack.getMaxDamage() * (1 - left)));
			value *= 0.5 + 0.5 * left;
		}
		long cents = Math.max(100, Math.round(value * (0.85 + r.nextDouble() * 0.3)) * 100);
		return new Offer(stack, cents, "[NPC] " + NAMES[r.nextInt(NAMES.length)], botId, null);
	}

	private static String[] enchantOptions(String path, Random r) {
		String common = "unbreaking:3,mending:1,";
		String list = null;
		if (path.endsWith("_sword")) list = "sharpness:5,looting:3,fire_aspect:2,sweeping_edge:3";
		else if (path.endsWith("_pickaxe") || path.endsWith("_shovel") || path.endsWith("_axe")) {
			list = "efficiency:5," + (r.nextBoolean() ? "fortune:3" : "silk_touch:1");
		} else if (path.endsWith("_helmet")) list = "protection:4,respiration:3,aqua_affinity:1";
		else if (path.endsWith("_chestplate")) list = "protection:4,thorns:3";
		else if (path.endsWith("_leggings")) list = "protection:4,swift_sneak:3";
		else if (path.endsWith("_boots")) list = "protection:4,feather_falling:4,depth_strider:3,soul_speed:3";
		else if (path.equals("bow")) list = "power:5,flame:1,punch:2";
		else if (path.equals("crossbow")) list = "quick_charge:3,multishot:1";
		else if (path.equals("trident")) list = "loyalty:3,impaling:5,channeling:1";
		else if (path.equals("mace")) list = "density:5,wind_burst:3";
		else if (path.equals("fishing_rod")) list = "lure:3,luck_of_the_sea:3";
		else if (path.equals("elytra")) return (common.substring(0, common.length() - 1)).split(",");
		return list == null ? new String[0] : (common + list).split(",");
	}
}

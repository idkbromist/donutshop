package com.donutshop.auction;

import com.donutshop.DonutShopMod;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * config/donutshop_ah.json. All prices are in dollars and are ESTIMATES, not official
 * Donut SMP data. For gear, the price is for a fully enchanted, undamaged item.
 */
public final class AuctionConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static AuctionConfig instance = new AuctionConfig();

	public int pages = 100;
	/** Chance that a simulated buyer takes a listing each time its timer runs out. */
	public double buyChance = 0.75;
	/** Buyers refuse listings above estimate x this number. 0 = they pay any price. */
	public double maxPriceMultiplier = 0;
	public int restockMinutes = 20;
	/** Items that appear in the generated market. */
	public Map<String, Long> prices = defaults();

	public static AuctionConfig get() {
		return instance;
	}

	private static Map<String, Long> defaults() {
		Map<String, Long> m = new LinkedHashMap<>();
		String table = "stick:20,dirt:30,string:150,oak_sign:200,crafting_table:300,arrow:250,gunpowder:800,"
				+ "redstone:600,cactus:900,obsidian:1500,ender_pearl:2500,cooked_beef:400,iron_ingot:1200,"
				+ "gold_ingot:2500,diamond:12000,emerald:8000,experience_bottle:9000,golden_apple:25000,"
				+ "shulker_box:250000,end_crystal:60000,totem_of_undying:900000,ancient_debris:700000,"
				+ "netherite_ingot:3000000,diamond_sword:600000,diamond_pickaxe:700000,diamond_helmet:550000,"
				+ "diamond_chestplate:800000,diamond_leggings:750000,diamond_boots:500000,bow:250000,"
				+ "crossbow:300000,fishing_rod:100000,enchanted_golden_apple:8000000,netherite_sword:25000000,"
				+ "netherite_pickaxe:28000000,netherite_axe:22000000,netherite_shovel:18000000,"
				+ "netherite_helmet:30000000,netherite_chestplate:40000000,netherite_leggings:36000000,"
				+ "netherite_boots:30000000,trident:60000000,nether_star:80000000,beacon:120000000,"
				+ "mace:350000000,heavy_core:250000000,dragon_head:200000000,elytra:700000000";
		for (String pair : table.split(",")) {
			String[] p = pair.split(":");
			m.put("minecraft:" + p[0], Long.parseLong(p[1]));
		}
		return m;
	}

	public static void load() {
		Path path = FabricLoader.getInstance().getConfigDir().resolve("donutshop_ah.json");
		try {
			if (Files.exists(path)) {
				AuctionConfig c = GSON.fromJson(Files.readString(path), AuctionConfig.class);
				if (c != null && c.prices != null) instance = c;
			} else {
				instance = new AuctionConfig();
				Files.createDirectories(path.getParent());
				Files.writeString(path, GSON.toJson(instance));
			}
		} catch (Exception e) {
			DonutShopMod.LOGGER.error("Could not load donutshop_ah.json, using defaults", e);
			instance = new AuctionConfig();
		}
		instance.pages = Math.max(1, Math.min(100, instance.pages));
	}
}

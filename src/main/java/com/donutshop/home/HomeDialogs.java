package com.donutshop.home;

import com.donutshop.DonutShopMod;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import net.minecraft.dialog.type.Dialog;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.List;

/**
 * The /home menus, using Minecraft's own dialog screens (vanilla clients can show them).
 * Built in the data pack JSON format and decoded with the game's codec.
 */
public final class HomeDialogs {
	private HomeDialogs() {}

	/** "Homes": the first two homes, New Home, and Show More when there are more. */
	public static void list(ServerPlayerEntity player, MinecraftServer server, boolean all) {
		List<HomeState.Home> homes = Homes.of(player, server);
		JsonArray actions = new JsonArray();
		int visible = all ? homes.size() : Math.min(2, homes.size());
		for (HomeState.Home h : homes.subList(0, visible)) {
			actions.add(button(h.name(), "/homemenu view " + h.id()));
		}
		actions.add(button(homes.isEmpty() ? "Set New Home" : "New Home", "/homemenu new"));
		if (visible < homes.size()) actions.add(button("Show More", "/homemenu all"));
		show(player, server, dialog("Homes", actions, null, null));
	}

	public static void view(ServerPlayerEntity player, MinecraftServer server, HomeState.Home home) {
		JsonArray actions = new JsonArray();
		actions.add(button("Teleport", "/homemenu tp " + home.id()));
		actions.add(button("Rename", "/homemenu askrename " + home.id()));
		actions.add(button("Delete", "/homemenu askdelete " + home.id()));
		show(player, server, dialog(home.name(), actions, null, "/home"));
	}

	public static void askDelete(ServerPlayerEntity player, MinecraftServer server, HomeState.Home home) {
		JsonArray actions = new JsonArray();
		actions.add(button("Delete", "/homemenu delete " + home.id()));
		show(player, server, dialog("Delete " + home.name() + "?", actions, null, "/homemenu view " + home.id()));
	}

	public static void askRename(ServerPlayerEntity player, MinecraftServer server, HomeState.Home home) {
		JsonArray actions = new JsonArray();
		actions.add(submit("Save", "/homemenu rename " + home.id() + " $(name)"));
		show(player, server, dialog("Rename Home", actions, home.name(), "/homemenu view " + home.id()));
	}

	public static void askNew(ServerPlayerEntity player, MinecraftServer server) {
		JsonArray actions = new JsonArray();
		actions.add(submit("Create", "/sethome $(name)"));
		show(player, server, dialog("New Home", actions, Homes.nextName(player, server), "/home"));
	}

	/** inputValue adds a text box; back adds a Back button. */
	private static JsonObject dialog(String title, JsonArray actions, String inputValue, String back) {
		JsonObject json = new JsonObject();
		json.addProperty("type", "minecraft:multi_action");
		json.addProperty("title", title);
		json.addProperty("pause", false);
		json.addProperty("columns", Math.min(4, actions.size()));

		JsonObject bed = new JsonObject();
		bed.addProperty("id", "minecraft:white_bed");
		bed.addProperty("count", 1);
		JsonObject body = new JsonObject();
		body.addProperty("type", "minecraft:item");
		body.add("item", bed);
		body.addProperty("show_tooltip", false);
		json.add("body", body);

		if (inputValue != null) {
			JsonObject input = new JsonObject();
			input.addProperty("type", "minecraft:text");
			input.addProperty("key", "name");
			input.addProperty("label", "Name");
			input.addProperty("max_length", 16);
			input.addProperty("initial", inputValue);
			JsonArray inputs = new JsonArray();
			inputs.add(input);
			json.add("inputs", inputs);
		}
		json.add("actions", actions);
		if (back != null) json.add("exit_action", button("Back", back));
		return json;
	}

	private static JsonObject button(String label, String command) {
		JsonObject action = new JsonObject();
		action.addProperty("type", "minecraft:run_command");
		action.addProperty("command", command);
		return wrap(label, action);
	}

	private static JsonObject submit(String label, String template) {
		JsonObject action = new JsonObject();
		action.addProperty("type", "minecraft:dynamic/run_command");
		action.addProperty("template", template);
		return wrap(label, action);
	}

	private static JsonObject wrap(String label, JsonObject action) {
		JsonObject button = new JsonObject();
		button.addProperty("label", label);
		button.addProperty("width", 100);
		button.add("action", action);
		return button;
	}

	private static void show(ServerPlayerEntity player, MinecraftServer server, JsonObject json) {
		Dialog.ENTRY_CODEC.parse(server.getRegistryManager().getOps(JsonOps.INSTANCE), json)
				.resultOrPartial(error -> DonutShopMod.LOGGER.error("Bad home dialog: {}", error))
				.ifPresent(player::openDialog);
	}
}

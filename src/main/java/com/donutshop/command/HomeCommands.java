package com.donutshop.command;

import com.donutshop.gui.G;
import com.donutshop.home.HomeDialogs;
import com.donutshop.home.HomeState;
import com.donutshop.home.Homes;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

public final class HomeCommands {
	private HomeCommands() {}

	private interface HomeAction {
		void run(ServerPlayerEntity player, MinecraftServer server, HomeState.Home home);
	}

	public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
		dispatcher.register(CommandManager.literal("home")
				.executes(ctx -> {
					HomeDialogs.list(ctx.getSource().getPlayerOrThrow(), ctx.getSource().getServer(), false);
					return 1;
				})
				.then(CommandManager.argument("name", StringArgumentType.greedyString()).executes(ctx -> {
					ServerPlayerEntity player = ctx.getSource().getPlayerOrThrow();
					MinecraftServer server = ctx.getSource().getServer();
					Homes.teleport(player, server,
							Homes.byName(player, server, StringArgumentType.getString(ctx, "name")));
					return 1;
				})));

		dispatcher.register(CommandManager.literal("sethome")
				.executes(ctx -> {
					Homes.set(ctx.getSource().getPlayerOrThrow(), ctx.getSource().getServer(), "");
					return 1;
				})
				.then(CommandManager.argument("name", StringArgumentType.greedyString()).executes(ctx -> {
					Homes.set(ctx.getSource().getPlayerOrThrow(), ctx.getSource().getServer(),
							StringArgumentType.getString(ctx, "name"));
					return 1;
				})));

		dispatcher.register(CommandManager.literal("delhome")
				.then(CommandManager.argument("name", StringArgumentType.greedyString()).executes(ctx -> {
					ServerPlayerEntity player = ctx.getSource().getPlayerOrThrow();
					MinecraftServer server = ctx.getSource().getServer();
					Homes.delete(player, server,
							Homes.byName(player, server, StringArgumentType.getString(ctx, "name")));
					return 1;
				})));

		// Used by the menu buttons.
		dispatcher.register(CommandManager.literal("homemenu")
				.then(CommandManager.literal("all").executes(ctx -> {
					HomeDialogs.list(ctx.getSource().getPlayerOrThrow(), ctx.getSource().getServer(), true);
					return 1;
				}))
				.then(CommandManager.literal("new").executes(ctx -> {
					HomeDialogs.askNew(ctx.getSource().getPlayerOrThrow(), ctx.getSource().getServer());
					return 1;
				}))
				.then(byId("view", HomeDialogs::view))
				.then(byId("tp", Homes::teleport))
				.then(byId("askrename", HomeDialogs::askRename))
				.then(byId("askdelete", HomeDialogs::askDelete))
				.then(byId("delete", (player, server, home) -> {
					Homes.delete(player, server, home);
					HomeDialogs.list(player, server, false);
				}))
				.then(CommandManager.literal("rename")
						.then(CommandManager.argument("id", IntegerArgumentType.integer(1))
								.then(CommandManager.argument("name", StringArgumentType.greedyString())
										.executes(ctx -> {
											Homes.rename(ctx.getSource().getPlayerOrThrow(), ctx.getSource().getServer(),
													IntegerArgumentType.getInteger(ctx, "id"),
													StringArgumentType.getString(ctx, "name"));
											return 1;
										})))));

		dispatcher.register(CommandManager.literal("homeadmin")
				.requires(CommandManager.requirePermissionLevel(CommandManager.GAMEMASTERS_CHECK))
				.then(CommandManager.literal("limit")
						.then(CommandManager.argument("homes", IntegerArgumentType.integer(0, 100)).executes(ctx -> {
							int limit = IntegerArgumentType.getInteger(ctx, "homes");
							HomeState state = Homes.state(ctx.getSource().getServer());
							state.limit = limit;
							state.markDirty();
							ctx.getSource().sendFeedback(() -> Text.literal("Home limit is now " + limit)
									.formatted(Formatting.GREEN), true);
							return 1;
						}))));
	}

	private static LiteralArgumentBuilder<ServerCommandSource> byId(String name, HomeAction action) {
		return CommandManager.literal(name)
				.then(CommandManager.argument("id", IntegerArgumentType.integer(1))
						.executes(ctx -> run(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "id"), action)));
	}

	private static int run(ServerCommandSource source, int id, HomeAction action) throws CommandSyntaxException {
		ServerPlayerEntity player = source.getPlayerOrThrow();
		HomeState.Home home = Homes.byId(player, source.getServer(), id);
		if (home == null) {
			G.msg(player, G.t("That home no longer exists.", Formatting.RED));
			return 0;
		}
		action.run(player, source.getServer(), home);
		return 1;
	}
}

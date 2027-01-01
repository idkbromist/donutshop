package com.donutshop.home;

import com.donutshop.gui.G;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Home logic. Players can only ever touch their own homes. */
public final class Homes {
	private Homes() {}

	public static HomeState state(MinecraftServer server) {
		return server.getOverworld().getPersistentStateManager().getOrCreate(HomeState.TYPE);
	}

	public static List<HomeState.Home> of(ServerPlayerEntity player, MinecraftServer server) {
		return state(server).homes.computeIfAbsent(player.getUuid().toString(), k -> new ArrayList<>());
	}

	public static HomeState.Home byId(ServerPlayerEntity player, MinecraftServer server, int id) {
		return of(player, server).stream().filter(h -> h.id() == id).findFirst().orElse(null);
	}

	public static HomeState.Home byName(ServerPlayerEntity player, MinecraftServer server, String name) {
		String wanted = name.trim();
		return of(player, server).stream().filter(h -> h.name().equalsIgnoreCase(wanted))
				.findFirst().orElse(null);
	}

	private static String clean(String name) {
		String s = name.replaceAll("[\\p{Cntrl}§]", "").trim();
		return s.length() > 16 ? s.substring(0, 16).trim() : s;
	}

	/** Saves the current position. Using an existing name moves that home. */
	public static boolean set(ServerPlayerEntity player, MinecraftServer server, String requested) {
		List<HomeState.Home> list = of(player, server);
		String name = clean(requested);
		if (name.isEmpty()) name = nextName(player, server);
		HomeState.Home old = byName(player, server, name);
		int limit = state(server).limit;
		if (old == null && list.size() >= limit) {
			return error(player, "You can only have " + limit + " homes.");
		}
		int id = old != null ? old.id() : list.stream().mapToInt(HomeState.Home::id).max().orElse(0) + 1;
		HomeState.Home home = new HomeState.Home(id, name,
				player.getEntityWorld().getRegistryKey().getValue().toString(),
				player.getX(), player.getY(), player.getZ(), player.getYaw(), player.getPitch());
		if (old != null) list.set(list.indexOf(old), home);
		else list.add(home);
		state(server).markDirty();
		return ok(player, "Home \"" + name + "\" set.");
	}

	public static String nextName(ServerPlayerEntity player, MinecraftServer server) {
		int n = 1;
		while (byName(player, server, "Home " + n) != null) n++;
		return "Home " + n;
	}

	public static boolean rename(ServerPlayerEntity player, MinecraftServer server, int id, String requested) {
		HomeState.Home home = byId(player, server, id);
		String name = clean(requested);
		if (home == null || name.isEmpty()) return error(player, "Couldn't rename that home.");
		HomeState.Home other = byName(player, server, name);
		if (other != null && other.id() != id) return error(player, "You already have a home with that name.");
		List<HomeState.Home> list = of(player, server);
		list.set(list.indexOf(home), new HomeState.Home(id, name, home.dimension(), home.x(), home.y(),
				home.z(), home.yaw(), home.pitch()));
		state(server).markDirty();
		return ok(player, "Renamed to \"" + name + "\".");
	}

	public static boolean delete(ServerPlayerEntity player, MinecraftServer server, HomeState.Home home) {
		if (home == null || !of(player, server).remove(home)) return error(player, "No such home.");
		state(server).markDirty();
		return ok(player, "Home deleted.");
	}

	public static boolean teleport(ServerPlayerEntity player, MinecraftServer server, HomeState.Home home) {
		if (home == null) return error(player, "No such home.");
		Identifier dimension = Identifier.tryParse(home.dimension());
		ServerWorld world = dimension == null ? null
				: server.getWorld(RegistryKey.of(RegistryKeys.WORLD, dimension));
		if (world == null) return error(player, "That dimension is not available.");
		if (!safe(world, home)) {
			return error(player, "That home is unsafe (blocked, lava or no ground). Not teleporting.");
		}
		player.stopRiding();
		player.teleport(world, home.x(), home.y(), home.z(), Set.of(), home.yaw(), home.pitch(), true);
		player.setVelocity(Vec3d.ZERO);
		player.fallDistance = 0;
		return ok(player, "Teleported to " + home.name() + ".");
	}

	private static boolean safe(ServerWorld world, HomeState.Home h) {
		BlockPos feet = BlockPos.ofFloored(h.x(), h.y(), h.z());
		for (BlockPos pos : new BlockPos[]{feet, feet.up(), feet.down()}) {
			if (world.getFluidState(pos).isIn(FluidTags.LAVA)) return false;
		}
		Box body = new Box(h.x() - 0.3, h.y() + 0.01, h.z() - 0.3, h.x() + 0.3, h.y() + 1.8, h.z() + 0.3);
		Box under = new Box(h.x() - 0.3, h.y() - 0.6, h.z() - 0.3, h.x() + 0.3, h.y(), h.z() + 0.3);
		boolean ground = !world.isSpaceEmpty(under) || world.getFluidState(feet).isIn(FluidTags.WATER);
		return world.isSpaceEmpty(body) && ground;
	}

	private static boolean ok(ServerPlayerEntity player, String text) {
		G.msg(player, G.t(text, Formatting.GREEN));
		return true;
	}

	private static boolean error(ServerPlayerEntity player, String text) {
		G.msg(player, G.t(text, Formatting.RED));
		G.fail(player);
		return false;
	}
}

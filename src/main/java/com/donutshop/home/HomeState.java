package com.donutshop.home;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.world.PersistentState;
import net.minecraft.world.PersistentStateType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Saved with the world: every player's homes and the home limit. */
public class HomeState extends PersistentState {

	public record Home(int id, String name, String dimension, double x, double y, double z,
			float yaw, float pitch) {
		static final Codec<Home> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("id").forGetter(Home::id),
				Codec.STRING.fieldOf("name").forGetter(Home::name),
				Codec.STRING.fieldOf("dimension").forGetter(Home::dimension),
				Codec.DOUBLE.fieldOf("x").forGetter(Home::x),
				Codec.DOUBLE.fieldOf("y").forGetter(Home::y),
				Codec.DOUBLE.fieldOf("z").forGetter(Home::z),
				Codec.FLOAT.fieldOf("yaw").forGetter(Home::yaw),
				Codec.FLOAT.fieldOf("pitch").forGetter(Home::pitch)
		).apply(i, Home::new));
	}

	public static final Codec<HomeState> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.unboundedMap(Codec.STRING, Home.CODEC.listOf())
					.optionalFieldOf("homes", Map.of()).forGetter(s -> s.homes),
			Codec.INT.optionalFieldOf("limit", 5).forGetter(s -> s.limit)
	).apply(i, HomeState::decode));

	public static final PersistentStateType<HomeState> TYPE =
			new PersistentStateType<>("donutshop_homes", () -> new HomeState(), CODEC, null);

	public final Map<String, List<Home>> homes = new HashMap<>();
	public int limit = 5;

	public HomeState() {}

	private static HomeState decode(Map<String, List<Home>> homes, int limit) {
		HomeState s = new HomeState();
		homes.forEach((k, v) -> s.homes.put(k, new ArrayList<>(v)));
		s.limit = limit;
		return s;
	}
}

package com.donutshop.auction;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.item.ItemStack;
import net.minecraft.world.PersistentState;
import net.minecraft.world.PersistentStateType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Saved with the world: player buy orders and progress on NPC orders. */
public class OrderState extends PersistentState {

	/** item is a single-count template; money for the undelivered part is already taken. */
	public record PlayerOrder(String id, String buyer, ItemStack item, int amount, int delivered,
			long priceEach, long nextAt) {
		static final Codec<PlayerOrder> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("id").forGetter(PlayerOrder::id),
				Codec.STRING.fieldOf("buyer").forGetter(PlayerOrder::buyer),
				ItemStack.CODEC.fieldOf("item").forGetter(PlayerOrder::item),
				Codec.INT.fieldOf("amount").forGetter(PlayerOrder::amount),
				Codec.INT.fieldOf("delivered").forGetter(PlayerOrder::delivered),
				Codec.LONG.fieldOf("price_each").forGetter(PlayerOrder::priceEach),
				Codec.LONG.fieldOf("next_at").forGetter(PlayerOrder::nextAt)
		).apply(i, PlayerOrder::new));
	}

	public static final Codec<OrderState> CODEC = RecordCodecBuilder.create(i -> i.group(
			PlayerOrder.CODEC.listOf().optionalFieldOf("orders", List.of()).forGetter(s -> s.orders),
			Codec.unboundedMap(Codec.STRING, Codec.INT)
					.optionalFieldOf("progress", Map.of()).forGetter(s -> s.progress),
			Codec.LONG.optionalFieldOf("seed", 0L).forGetter(s -> s.seed),
			Codec.LONG.optionalFieldOf("restocked_at", 0L).forGetter(s -> s.restockedAt)
	).apply(i, OrderState::decode));

	public static final PersistentStateType<OrderState> TYPE =
			new PersistentStateType<>("donutshop_orders", () -> new OrderState(), CODEC, null);

	public final List<PlayerOrder> orders = new ArrayList<>();
	/** NPC order index -> amount already delivered to it. */
	public final Map<String, Integer> progress = new HashMap<>();
	public long seed;
	public long restockedAt;

	public OrderState() {}

	private static OrderState decode(List<PlayerOrder> orders, Map<String, Integer> progress,
			long seed, long restockedAt) {
		OrderState s = new OrderState();
		s.orders.addAll(orders);
		s.progress.putAll(progress);
		s.seed = seed;
		s.restockedAt = restockedAt;
		return s;
	}
}

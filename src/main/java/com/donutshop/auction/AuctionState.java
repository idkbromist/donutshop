package com.donutshop.auction;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.item.ItemStack;
import net.minecraft.world.PersistentState;
import net.minecraft.world.PersistentStateType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Saved with the world: player listings, mailboxes, offline notices and the market seed. */
public class AuctionState extends PersistentState {

	public record PlayerListing(String id, String seller, String sellerName, ItemStack stack,
			long price, long sellAt) {
		static final Codec<PlayerListing> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("id").forGetter(PlayerListing::id),
				Codec.STRING.fieldOf("seller").forGetter(PlayerListing::seller),
				Codec.STRING.fieldOf("name").forGetter(PlayerListing::sellerName),
				ItemStack.CODEC.fieldOf("item").forGetter(PlayerListing::stack),
				Codec.LONG.fieldOf("price").forGetter(PlayerListing::price),
				Codec.LONG.fieldOf("sell_at").forGetter(PlayerListing::sellAt)
		).apply(i, PlayerListing::new));
	}

	public static final Codec<AuctionState> CODEC = RecordCodecBuilder.create(i -> i.group(
			PlayerListing.CODEC.listOf().optionalFieldOf("listings", List.of()).forGetter(s -> s.listings),
			Codec.unboundedMap(Codec.STRING, ItemStack.CODEC.listOf())
					.optionalFieldOf("mail", Map.of()).forGetter(s -> s.mail),
			Codec.unboundedMap(Codec.STRING, Codec.STRING.listOf())
					.optionalFieldOf("notices", Map.of()).forGetter(s -> s.notices),
			Codec.INT.listOf().optionalFieldOf("sold", List.of()).forGetter(s -> new ArrayList<>(s.sold)),
			Codec.LONG.optionalFieldOf("seed", 0L).forGetter(s -> s.seed),
			Codec.LONG.optionalFieldOf("restocked_at", 0L).forGetter(s -> s.restockedAt)
	).apply(i, AuctionState::decode));

	public static final PersistentStateType<AuctionState> TYPE =
			new PersistentStateType<>("donutshop_auction", () -> new AuctionState(), CODEC, null);

	public final List<PlayerListing> listings = new ArrayList<>();
	public final Map<String, List<ItemStack>> mail = new HashMap<>();
	public final Map<String, List<String>> notices = new HashMap<>();
	public final Set<Integer> sold = new HashSet<>();
	public long seed;
	public long restockedAt;

	public AuctionState() {}

	private static AuctionState decode(List<PlayerListing> listings, Map<String, List<ItemStack>> mail,
			Map<String, List<String>> notices, List<Integer> sold, long seed, long restockedAt) {
		AuctionState s = new AuctionState();
		s.listings.addAll(listings);
		mail.forEach((k, v) -> s.mail.put(k, new ArrayList<>(v)));
		notices.forEach((k, v) -> s.notices.put(k, new ArrayList<>(v)));
		s.sold.addAll(sold);
		s.seed = seed;
		s.restockedAt = restockedAt;
		return s;
	}
}

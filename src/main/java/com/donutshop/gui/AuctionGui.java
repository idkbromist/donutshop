package com.donutshop.gui;

import com.donutshop.DonutShopMod;
import com.donutshop.auction.AuctionManager;
import com.donutshop.auction.MarketGenerator;
import com.donutshop.economy.Money;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** /ah - 45 listings per page; control slots match the reference screenshots. */
public final class AuctionGui extends ChestGui {
	private static final int PREV = 45, SORT = 47, MAIL = 48, REFRESH = 49, SEARCH = 50, MINE = 51, NEXT = 53;
	private static final String[] SORTS = {"Default", "Lowest price", "Highest price"};

	/** What is being browsed. searchResults is null for the market and "your items". */
	public record View(List<MarketGenerator.Offer> searchResults, boolean mine, int page, int sort) {}

	private final View view;
	private final List<MarketGenerator.Offer> shown = new ArrayList<>();
	private int page;
	private int pages;

	private AuctionGui(int syncId, PlayerInventory inv, ServerPlayerEntity player, View view) {
		super(syncId, inv, player);
		this.view = view;
		render();
	}

	public static void open(ServerPlayerEntity player) {
		open(player, new View(null, false, 0, 0));
	}

	public static void search(ServerPlayerEntity player, String query) {
		List<Item> items = AuctionManager.findItems(query);
		if (items.isEmpty()) {
			G.msg(player, G.t("Nothing found for \"" + query + "\"", Formatting.RED));
			return;
		}
		List<MarketGenerator.Offer> results = new ArrayList<>(AuctionManager.playerOffers(DonutShopMod.server()));
		results.removeIf(o -> !items.contains(o.stack().getItem()));
		results.addAll(MarketGenerator.search(DonutShopMod.server(), items));
		open(player, new View(results, false, 0, 0));
	}

	public static void open(ServerPlayerEntity player, View view) {
		List<MarketGenerator.Offer> all = offers(player, view);
		int last = Math.max(0, (all.size() - 1) / 45);
		int number = Math.min(view.page(), last) + 1;
		String title = (view.mine() ? "Your Items" : "Auction") + " (Page " + number + ")";
		ChestGui.open(player, Text.literal(title), (syncId, inv, p) -> new AuctionGui(syncId, inv, player, view));
	}

	private static List<MarketGenerator.Offer> offers(ServerPlayerEntity player, View view) {
		List<MarketGenerator.Offer> all;
		if (view.mine()) {
			all = new ArrayList<>(AuctionManager.playerOffers(DonutShopMod.server()));
			all.removeIf(o -> !o.seller().equals(player.getName().getString()));
		} else if (view.searchResults() != null) {
			all = new ArrayList<>(view.searchResults());
		} else {
			all = AuctionManager.offers(DonutShopMod.server());
		}
		if (view.sort() == 1) all.sort(Comparator.comparingLong(MarketGenerator.Offer::price));
		if (view.sort() == 2) all.sort(Comparator.comparingLong(MarketGenerator.Offer::price).reversed());
		return all;
	}

	private void render() {
		List<MarketGenerator.Offer> all = offers(player, view);
		pages = Math.max(1, (all.size() + 44) / 45);
		page = Math.min(view.page(), pages - 1);
		for (int i = page * 45; i < Math.min(all.size(), page * 45 + 45); i++) {
			shown.add(all.get(i));
			getInventory().setStack(i - page * 45, display(all.get(i), view.mine()));
		}
		if (page > 0) button(PREV, Items.ARROW, "Back", "Previous page");
		if (page < pages - 1) button(NEXT, Items.ARROW, "Next", "Next page");
		button(SORT, Items.HOPPER, "Sort", SORTS[view.sort()]);
		button(MAIL, Items.ENDER_CHEST, "Mailbox", "Collect overflow items");
		button(REFRESH, Items.ANVIL, "Refresh", "Reload listings");
		button(SEARCH, Items.SPYGLASS, "Search", "Type /ah <item name>");
		button(MINE, Items.CHEST, view.mine() ? "All Listings" : "Your Items",
				view.mine() ? "Back to the auction" : "View or cancel your listings");
	}

	private void button(int slot, Item item, String name, String hint) {
		getInventory().setStack(slot,
				G.icon(item, G.t(name, Formatting.GREEN), List.of(G.t(hint, Formatting.GRAY))));
	}

	/** A copy of the item with price and seller lines. The real item is never altered. */
	static ItemStack display(MarketGenerator.Offer offer, boolean mine) {
		ItemStack stack = offer.stack().copy();
		List<Text> lore = new ArrayList<>();
		lore.add(Text.empty());
		lore.add(G.line("$ ", Formatting.GREEN, Money.format(offer.price()).substring(1), Formatting.WHITE));
		lore.add(G.line("Seller: ", Formatting.GRAY, offer.seller(), Formatting.WHITE));
		if (stack.isDamageable()) {
			int percent = Math.round(100f * (stack.getMaxDamage() - stack.getDamage()) / stack.getMaxDamage());
			lore.add(G.line("Durability: ", Formatting.GRAY, percent + "%", Formatting.WHITE));
		}
		lore.add(Text.empty());
		lore.add(G.t(mine ? "Click to cancel" : "Click to buy", Formatting.GRAY));
		stack.set(DataComponentTypes.LORE, new LoreComponent(lore));
		return stack;
	}

	private View at(int newPage, int sort) {
		return new View(view.searchResults(), view.mine(), newPage, sort);
	}

	@Override
	protected void onTopClick(int slot, int button, SlotActionType type) {
		if (slot < shown.size()) {
			MarketGenerator.Offer offer = shown.get(slot);
			if (view.mine()) {
				AuctionManager.cancel(player, DonutShopMod.server(), offer.playerId());
				open(player, view);
			} else {
				ConfirmGui.open(player, offer, view);
			}
		} else if (slot == PREV && page > 0) {
			open(player, at(page - 1, view.sort()));
		} else if (slot == NEXT && page < pages - 1) {
			open(player, at(page + 1, view.sort()));
		} else if (slot == SORT) {
			open(player, at(0, (view.sort() + 1) % SORTS.length));
		} else if (slot == MAIL) {
			MailGui.open(player);
		} else if (slot == REFRESH) {
			open(player, at(page, view.sort()));
		} else if (slot == SEARCH) {
			player.closeHandledScreen();
			G.msg(player, G.t("Type /ah <item name>, e.g. /ah netherite sword", Formatting.YELLOW));
		} else if (slot == MINE) {
			open(player, new View(null, !view.mine(), 0, 0));
		}
	}
}

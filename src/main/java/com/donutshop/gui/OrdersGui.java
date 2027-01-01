package com.donutshop.gui;

import com.donutshop.DonutShopMod;
import com.donutshop.auction.OrderManager;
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

/** /orders - control slots follow the reference screenshot. */
public final class OrdersGui extends ChestGui {
	private static final int PREV = 45, SORT = 47, MAIL = 48, HELP = 49, SEARCH = 50, MINE = 51, NEXT = 53;

	/** item is null when not searching. */
	public record View(Item item, boolean mine, boolean highestFirst, int page) {}

	private final View view;
	private final List<OrderManager.Order> shown = new ArrayList<>();
	private int pages;
	private int page;

	private OrdersGui(int syncId, PlayerInventory inv, ServerPlayerEntity player, View view) {
		super(syncId, inv, player);
		this.view = view;
		render();
	}

	public static void open(ServerPlayerEntity player) {
		open(player, new View(null, false, false, 0));
	}

	public static void open(ServerPlayerEntity player, View view) {
		int last = Math.max(0, (orders(player, view).size() - 1) / 45);
		String title = (view.mine() ? "Your Orders" : "Orders") + " (Page " + (Math.min(view.page(), last) + 1) + ")";
		ChestGui.open(player, Text.literal(title), (syncId, inv, p) -> new OrdersGui(syncId, inv, player, view));
	}

	private static List<OrderManager.Order> orders(ServerPlayerEntity player, View view) {
		List<OrderManager.Order> all = view.mine()
				? OrderManager.ownOrders(player, DonutShopMod.server())
				: OrderManager.npcOrders(DonutShopMod.server());
		if (view.item() != null) all.removeIf(o -> o.item().getItem() != view.item());
		if (view.highestFirst()) {
			all.sort(Comparator.comparingLong(OrderManager.Order::priceEach).reversed());
		}
		return all;
	}

	private void render() {
		List<OrderManager.Order> all = orders(player, view);
		pages = Math.max(1, (all.size() + 44) / 45);
		page = Math.min(view.page(), pages - 1);
		for (int i = page * 45; i < Math.min(all.size(), page * 45 + 45); i++) {
			shown.add(all.get(i));
			getInventory().setStack(i - page * 45, display(all.get(i)));
		}
		if (page > 0) button(PREV, Items.ARROW, "Back", "Previous page");
		if (page < pages - 1) button(NEXT, Items.ARROW, "Next", "Next page");
		button(SORT, Items.HOPPER, "Sort", view.highestFirst() ? "Highest price" : "Default");
		button(MAIL, Items.AMETHYST_SHARD, "Mailbox", "Collect overflow items");
		button(HELP, Items.BOOK, "New Order", "/orders create <amount> <price each> <item>");
		button(SEARCH, Items.SPYGLASS, "Search", "Type /orders <item name>");
		button(MINE, Items.CHEST, view.mine() ? "All Orders" : "Your Orders",
				view.mine() ? "Back to all orders" : "View or cancel your orders");
	}

	private void button(int slot, Item item, String name, String hint) {
		getInventory().setStack(slot,
				G.icon(item, G.t(name, Formatting.GREEN), List.of(G.t(hint, Formatting.GRAY))));
	}

	private ItemStack display(OrderManager.Order order) {
		ItemStack stack = order.item().copy();
		List<Text> lore = new ArrayList<>();
		lore.add(Text.empty());
		lore.add(G.line("$ ", Formatting.GREEN, Money.format(order.priceEach()).substring(1), Formatting.WHITE)
				.append(G.t(" each", Formatting.GRAY)));
		lore.add(G.t(order.delivered() + "/" + order.amount() + " Delivered", Formatting.GRAY));
		lore.add(G.line("Buyer: ", Formatting.GRAY, order.buyer(), Formatting.WHITE));
		lore.add(Text.empty());
		lore.add(G.t(view.mine() ? "Click to cancel" : "Click to deliver items", Formatting.WHITE));
		stack.set(DataComponentTypes.LORE, new LoreComponent(lore));
		return stack;
	}

	private View at(int newPage, boolean highest) {
		return new View(view.item(), view.mine(), highest, newPage);
	}

	@Override
	protected void onTopClick(int slot, int button, SlotActionType type) {
		if (slot < shown.size()) {
			if (view.mine()) {
				OrderManager.cancel(player, DonutShopMod.server(), shown.get(slot).playerId());
				open(player, view);
			} else {
				DeliverGui.open(player, shown.get(slot), view);
			}
		} else if (slot == PREV && page > 0) {
			open(player, at(page - 1, view.highestFirst()));
		} else if (slot == NEXT && page < pages - 1) {
			open(player, at(page + 1, view.highestFirst()));
		} else if (slot == SORT) {
			open(player, at(0, !view.highestFirst()));
		} else if (slot == MAIL) {
			MailGui.open(player);
		} else if (slot == HELP || slot == SEARCH) {
			player.closeHandledScreen();
			G.msg(player, G.t(slot == HELP
					? "/orders create <amount> <price each> <item>, e.g. /orders create 64 2500 ender pearl"
					: "Type /orders <item name>", Formatting.YELLOW));
		} else if (slot == MINE) {
			open(player, new View(null, !view.mine(), false, 0));
		}
	}
}

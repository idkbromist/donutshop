package com.donutshop.gui;

import com.donutshop.DonutShopMod;
import com.donutshop.auction.OrderManager;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Items;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.List;

/** Confirms before items are taken from the inventory. */
public final class DeliverGui extends ChestGui {
	private final OrderManager.Order order;
	private final OrdersGui.View view;
	private boolean done;

	private DeliverGui(int syncId, PlayerInventory inv, ServerPlayerEntity player,
			OrderManager.Order order, OrdersGui.View view) {
		super(syncId, inv, player, 3);
		this.order = order;
		this.view = view;
		getInventory().setStack(11, G.icon(Items.RED_STAINED_GLASS_PANE, G.t("Cancel", Formatting.RED), List.of()));
		getInventory().setStack(13, order.item().copy());
		getInventory().setStack(15, G.icon(Items.LIME_STAINED_GLASS_PANE, G.t("Deliver", Formatting.GREEN),
				List.of(G.t("Takes every matching item you carry,", Formatting.GRAY),
						G.t("up to the amount still needed.", Formatting.GRAY))));
	}

	public static void open(ServerPlayerEntity player, OrderManager.Order order, OrdersGui.View view) {
		ChestGui.open(player, Text.literal("Deliver Items"),
				(syncId, inv, p) -> new DeliverGui(syncId, inv, player, order, view));
	}

	@Override
	protected void onTopClick(int slot, int button, SlotActionType type) {
		if (done || (slot != 11 && slot != 15)) return;
		done = true;
		if (slot == 15) OrderManager.deliver(player, DonutShopMod.server(), order);
		OrdersGui.open(player, view);
	}
}

package com.donutshop.gui;

import com.donutshop.DonutShopMod;
import com.donutshop.auction.AuctionManager;
import com.donutshop.auction.MarketGenerator;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Items;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.List;

/** Purchase confirmation. Layout is provisional until there is a reference screenshot. */
public final class ConfirmGui extends ChestGui {
	private final MarketGenerator.Offer offer;
	private final AuctionGui.View view;
	private boolean done;

	private ConfirmGui(int syncId, PlayerInventory inv, ServerPlayerEntity player,
			MarketGenerator.Offer offer, AuctionGui.View view) {
		super(syncId, inv, player, 3);
		this.offer = offer;
		this.view = view;
		getInventory().setStack(11, G.icon(Items.RED_STAINED_GLASS_PANE, G.t("Cancel", Formatting.RED), List.of()));
		getInventory().setStack(13, AuctionGui.display(offer, false));
		getInventory().setStack(15, G.icon(Items.LIME_STAINED_GLASS_PANE, G.t("Confirm", Formatting.GREEN), List.of()));
	}

	public static void open(ServerPlayerEntity player, MarketGenerator.Offer offer, AuctionGui.View view) {
		ChestGui.open(player, Text.literal("Confirm Purchase"),
				(syncId, inv, p) -> new ConfirmGui(syncId, inv, player, offer, view));
	}

	@Override
	protected void onTopClick(int slot, int button, SlotActionType type) {
		if (done || (slot != 11 && slot != 15)) return;
		done = true;
		if (slot == 15 && AuctionManager.buy(player, DonutShopMod.server(), offer)) {
			G.success(player);
			if (view.searchResults() != null) view.searchResults().remove(offer);
		}
		AuctionGui.open(player, view);
	}
}

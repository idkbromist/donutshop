package com.donutshop.gui;

import com.donutshop.DonutShopMod;
import com.donutshop.auction.AuctionManager;
import com.donutshop.auction.AuctionState;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;

import java.util.List;

/** /ah mail - items that did not fit in the inventory. Click one to collect it. */
public final class MailGui extends ChestGui {
	private MailGui(int syncId, PlayerInventory inv, ServerPlayerEntity player) {
		super(syncId, inv, player);
		render();
	}

	public static void open(ServerPlayerEntity player) {
		ChestGui.open(player, Text.literal("Mailbox"), (syncId, inv, p) -> new MailGui(syncId, inv, player));
	}

	private List<ItemStack> mail() {
		AuctionState s = AuctionManager.state(DonutShopMod.server());
		return s.mail.get(player.getUuid().toString());
	}

	private void render() {
		List<ItemStack> mail = mail();
		for (int i = 0; i < 54; i++) {
			getInventory().setStack(i, mail != null && i < mail.size() ? mail.get(i).copy() : ItemStack.EMPTY);
		}
	}

	@Override
	protected void onTopClick(int slot, int button, SlotActionType type) {
		List<ItemStack> mail = mail();
		if (mail == null || slot >= mail.size()) return;
		ItemStack stack = mail.get(slot).copy();
		AuctionManager.insert(player, stack);
		if (stack.isEmpty()) mail.remove(slot);
		else mail.set(slot, stack);
		AuctionManager.state(DonutShopMod.server()).markDirty();
		render();
	}
}

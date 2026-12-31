package com.donutshop.gui;

import com.donutshop.DonutShopMod;
import com.donutshop.config.Category;
import com.donutshop.config.ShopConfig;
import com.donutshop.economy.Economy;
import com.donutshop.economy.Money;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.List;

/** /shop - the category picker. */
public final class ShopMainGui extends ChestGui {
	private static final int BALANCE_SLOT = 4;
	private static final int SELL_SLOT = 49;
	private static final int CLOSE_SLOT = 53;

	private ShopMainGui(int syncId, PlayerInventory inv, ServerPlayerEntity player) {
		super(syncId, inv, player);
		render();
	}

	public static void open(ServerPlayerEntity player) {
		ChestGui.open(player, G.bold("Shop", Formatting.GOLD),
				(syncId, inv, p) -> new ShopMainGui(syncId, inv, player));
	}

	private void render() {
		Inventory in = getInventory();
		G.fill(in);
		ShopConfig cfg = ShopConfig.get();

		long bal = Economy.balance(DonutShopMod.server(), player.getUuid());
		in.setStack(BALANCE_SLOT, G.icon(Items.GOLD_INGOT, G.bold("Your Balance", Formatting.GOLD),
				List.of(G.t(Money.format(bal), Formatting.GREEN), G.t(Money.exact(bal), Formatting.DARK_GRAY))));

		for (Category c : Category.values()) {
			int count = cfg.listing(c).size();
			in.setStack(c.slot, G.icon(c.icon, G.bold(c.display, c.color),
					List.of(G.t(count + " items for sale", Formatting.GRAY),
							Text.empty(),
							G.t("Click to browse", Formatting.YELLOW))));
		}

		in.setStack(SELL_SLOT, G.icon(Items.HOPPER, G.bold("Sell Items", Formatting.RED),
				List.of(G.t("Open the sell menu", Formatting.GRAY), G.t("(same as /sell)", Formatting.DARK_GRAY))));
		in.setStack(CLOSE_SLOT, G.icon(Items.BARRIER, G.bold("Close", Formatting.RED), List.of()));
	}

	@Override
	protected void onTopClick(int slot, int button, SlotActionType type) {
		for (Category c : Category.values()) {
			if (c.slot == slot) {
				ShopCategoryGui.open(player, c, 0);
				return;
			}
		}
		if (slot == SELL_SLOT) {
			SellGui.open(player);
		} else if (slot == CLOSE_SLOT) {
			player.closeHandledScreen();
		}
	}
}

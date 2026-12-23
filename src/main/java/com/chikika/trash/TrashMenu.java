package com.chikika.trash;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * 6-row public trash menu supporting both taking and placing items.
 * Slots 0-53 belong to the trash, slots 54-89 are the player inventory.
 */
public final class TrashMenu extends AbstractContainerMenu {
	public static final int TRASH_SLOTS = TrashData.SLOTS_PER_PAGE;
	private static final int INVENTORY_START = TRASH_SLOTS;

	private final TrashContainer container;

	public TrashMenu(int containerId, Inventory inventory, TrashContainer container) {
		super(MenuType.GENERIC_9x6, containerId);
		this.container = container;

		checkContainerSize(container, TRASH_SLOTS);
		for (int row = 0; row < TrashData.ROWS_PER_PAGE; row++) {
			for (int col = 0; col < 9; col++) {
				int slot = col + row * 9;
				this.addSlot(new Slot(container, slot, 8 + col * 18, 18 + row * 18, Slot.Section.CONTAINER));
			}
		}

		int inventoryTop = 18 + TrashData.ROWS_PER_PAGE * 18 + 13;
		this.addStandardInventorySlots(inventory, 8, inventoryTop);
	}

	@Override
	public boolean stillValid(Player player) {
		return true;
	}

	@Override
	public ItemStack quickMoveStack(Player player, int slotIndex) {
		if (slotIndex < 0 || slotIndex >= this.slots.size()) {
			return ItemStack.EMPTY;
		}

		Slot slot = this.slots.get(slotIndex);
		if (!slot.hasItem()) {
			return ItemStack.EMPTY;
		}

		ItemStack stack = slot.getItem();
		ItemStack clicked = stack.copy();
		boolean moved;
		if (slotIndex < TRASH_SLOTS) {
			moved = this.moveItemStackTo(stack, INVENTORY_START, this.slots.size(), true);
		} else {
			moved = this.moveItemStackTo(stack, 0, TRASH_SLOTS, false);
		}
		if (!moved) {
			return ItemStack.EMPTY;
		}

		if (stack.isEmpty()) {
			slot.setByPlayer(ItemStack.EMPTY);
		} else {
			slot.setChanged();
		}
		container.markChanged();
		return clicked;
	}

	@Override
	public void clicked(int slotIndex, int buttonNum, ContainerInput containerInput, Player player) {
		// Batch changes from a single click into one synchronous save.
		container.beginChangeBatch();
		try {
			super.clicked(slotIndex, buttonNum, containerInput, player);
		} finally {
			container.endChangeBatch();
		}
	}
}

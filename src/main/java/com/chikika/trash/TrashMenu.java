package com.chikika.trash;

import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * 6-row public trash menu with take-only click enforcement.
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
				this.addSlot(new TrashSlot(container, slot, 8 + col * 18, 18 + row * 18));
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

		// Never move items from the player inventory into the trash.
		if (slotIndex >= TRASH_SLOTS) {
			return ItemStack.EMPTY;
		}

		Slot slot = this.slots.get(slotIndex);
		if (!slot.hasItem()) {
			return ItemStack.EMPTY;
		}

		ItemStack stack = slot.getItem();
		ItemStack clicked = stack.copy();
		if (!this.moveItemStackTo(stack, INVENTORY_START, this.slots.size(), true)) {
			return ItemStack.EMPTY;
		}

		if (stack.isEmpty()) {
			slot.setByPlayer(ItemStack.EMPTY);
		}
		container.markChanged();
		return clicked;
	}

	@Override
	public void clicked(int slotIndex, int buttonNum, ContainerInput containerInput, Player player) {
		boolean outside = slotIndex == SLOT_CLICKED_OUTSIDE;
		boolean validSlot = slotIndex >= 0 && slotIndex < this.slots.size();
		boolean trashSlot = slotIndex >= 0 && slotIndex < TRASH_SLOTS;

		switch (containerInput) {
			case PICKUP -> {
				if (outside) {
					break;
				}
				if (!validSlot) {
					return;
				}
				if (trashSlot && !this.getCarried().isEmpty()) {
					return;
				}
			}
			case QUICK_MOVE -> {
				if (!validSlot) {
					return;
				}
				if (!trashSlot) {
					return;
				}
			}
			case SWAP, CLONE, THROW -> {
				if (!validSlot) {
					return;
				}
				if (trashSlot) {
					return;
				}
			}
			case QUICK_CRAFT -> {
				int header = getQuickcraftHeader(buttonNum);
				if (header == QUICKCRAFT_HEADER_CONTINUE) {
					if (!validSlot) {
						return;
					}
					if (trashSlot) {
						return;
					}
				} else if (trashSlot) {
					return;
				}
			}
			case PICKUP_ALL -> {
				return;
			}
			default -> {
				return;
			}
		}

		super.clicked(slotIndex, buttonNum, containerInput, player);
	}

	@Override
	public boolean canDragTo(Slot slot) {
		return slot.index >= TRASH_SLOTS && super.canDragTo(slot);
	}

	@Override
	public boolean canTakeItemForPickAll(ItemStack carried, Slot target) {
		return target.index >= TRASH_SLOTS && super.canTakeItemForPickAll(carried, target);
	}

	private static final class TrashSlot extends Slot {
		TrashSlot(Container container, int slot, int x, int y) {
			super(container, slot, x, y, Slot.Section.CONTAINER);
		}

		@Override
		public boolean mayPlace(ItemStack stack) {
			return false;
		}
	}
}

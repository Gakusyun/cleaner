package com.chikika.trash;

import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * A page-sized view of {@link TrashData} used by the trash menu.
 * Insertion is never supported; only removal from the underlying data is allowed.
 */
public final class TrashContainer implements Container {
	private final TrashData data;
	private final int pageIndex;
	private final Runnable onChanged;

	public TrashContainer(TrashData data, int pageIndex, Runnable onChanged) {
		this.data = data;
		this.pageIndex = pageIndex;
		this.onChanged = onChanged;
	}

	private int globalIndex(int slot) {
		return pageIndex * TrashData.SLOTS_PER_PAGE + slot;
	}

	@Override
	public int getContainerSize() {
		return TrashData.SLOTS_PER_PAGE;
	}

	@Override
	public boolean isEmpty() {
		for (int i = 0; i < TrashData.SLOTS_PER_PAGE; i++) {
			if (!getItem(i).isEmpty()) {
				return false;
			}
		}
		return true;
	}

	@Override
	public ItemStack getItem(int slot) {
		if (slot < 0 || slot >= TrashData.SLOTS_PER_PAGE) {
			return ItemStack.EMPTY;
		}
		return data.getStack(globalIndex(slot));
	}

	@Override
	public ItemStack removeItem(int slot, int amount) {
		if (slot < 0 || slot >= TrashData.SLOTS_PER_PAGE || amount <= 0) {
			return ItemStack.EMPTY;
		}

		ItemStack removed = data.removeFromSlot(globalIndex(slot), amount);
		if (!removed.isEmpty()) {
			markChanged();
		}
		return removed;
	}

	@Override
	public ItemStack removeItemNoUpdate(int slot) {
		if (slot < 0 || slot >= TrashData.SLOTS_PER_PAGE) {
			return ItemStack.EMPTY;
		}

		ItemStack removed = data.removeFromSlot(globalIndex(slot), Integer.MAX_VALUE);
		if (!removed.isEmpty()) {
			markChanged();
		}
		return removed;
	}

	@Override
	public void setItem(int slot, ItemStack stack) {
		if (slot < 0 || slot >= TrashData.SLOTS_PER_PAGE) {
			return;
		}

		if (stack.isEmpty()) {
			int globalIndex = globalIndex(slot);
			ItemStack current = data.getStack(globalIndex);
			data.setStack(globalIndex, ItemStack.EMPTY);
			if (!current.isEmpty()) {
				markChanged();
			}
		}
		// Non-empty stacks are intentionally ignored: the public trash is take-only.
	}

	@Override
	public void setChanged() {
		// Mutations notify explicitly so no-change clicks do not trigger saves.
	}

	@Override
	public boolean stillValid(Player player) {
		return true;
	}

	@Override
	public boolean canPlaceItem(int slot, ItemStack stack) {
		return false;
	}

	@Override
	public void clearContent() {
		for (int i = 0; i < TrashData.SLOTS_PER_PAGE; i++) {
			if (!getItem(i).isEmpty()) {
				data.setStack(globalIndex(i), ItemStack.EMPTY);
			}
		}
		markChanged();
	}

	public void markChanged() {
		data.setDirty();
		onChanged.run();
	}
}

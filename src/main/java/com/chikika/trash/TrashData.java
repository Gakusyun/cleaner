package com.chikika.trash;

import com.chikika.Cleaner;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * World-persisted contents of the shared public trash.
 */
public final class TrashData extends SavedData {
	public static final int SLOTS_PER_PAGE = 54;
	public static final int ROWS_PER_PAGE = 6;

	private static final Codec<SavedSlot> SAVED_SLOT_CODEC = RecordCodecBuilder.create(instance -> instance.group(
		Codec.INT.fieldOf("slot").forGetter(SavedSlot::slot),
		ItemStack.CODEC.fieldOf("item").forGetter(SavedSlot::stack)
	).apply(instance, SavedSlot::new));

	private static final Codec<SavedState> SAVED_STATE_CODEC = RecordCodecBuilder.create(instance -> instance.group(
		Codec.INT.optionalFieldOf("page_count", 1).forGetter(SavedState::pageCount),
		SAVED_SLOT_CODEC.listOf().optionalFieldOf("items", Collections.emptyList()).forGetter(SavedState::items)
	).apply(instance, SavedState::new));

	public static final Codec<TrashData> CODEC = SAVED_STATE_CODEC.xmap(TrashData::fromState, TrashData::toState);

	public static final SavedDataType<TrashData> TYPE = new SavedDataType<>(
		Cleaner.id("trash"),
		TrashData::new,
		CODEC,
		DataFixTypes.SAVED_DATA_WANDERING_TRADER
	);

	private int pageCount = 1;
	private final List<ItemStack> slots = new ArrayList<>();

	private TrashData() {
		resetSlots(1);
	}

	public int getPageCount() {
		return pageCount;
	}

	public int getSlotCount() {
		return slots.size();
	}

	public ItemStack getStack(int index) {
		if (index < 0 || index >= slots.size()) {
			return ItemStack.EMPTY;
		}
		return slots.get(index);
	}

	public boolean isEmpty() {
		for (ItemStack stack : slots) {
			if (!stack.isEmpty()) {
				return false;
			}
		}
		return true;
	}

	public void clear() {
		resetSlots(1);
		setDirty();
	}

	public void replaceWith(List<ItemStack> stacks) {
		int pages = Math.max(1, (stacks.size() + SLOTS_PER_PAGE - 1) / SLOTS_PER_PAGE);
		resetSlots(pages);

		for (int i = 0; i < stacks.size(); i++) {
			ItemStack stack = stacks.get(i);
			if (!stack.isEmpty()) {
				slots.set(i, stack.copy());
			}
		}

		setDirty();
	}

	public void setStack(int index, ItemStack stack) {
		if (index < 0 || index >= slots.size()) {
			return;
		}

		ItemStack newStack = stack.isEmpty() ? ItemStack.EMPTY : stack;
		ItemStack oldStack = slots.get(index);

		if (newStack.isEmpty()) {
			if (oldStack != ItemStack.EMPTY) {
				slots.set(index, ItemStack.EMPTY);
			}
			if (!oldStack.isEmpty()) {
				setDirty();
			}
			return;
		}

		slots.set(index, newStack);
		setDirty();
	}

	public ItemStack removeFromSlot(int index, int amount) {
		if (index < 0 || index >= slots.size() || amount <= 0) {
			return ItemStack.EMPTY;
		}

		ItemStack current = slots.get(index);
		if (current.isEmpty()) {
			return ItemStack.EMPTY;
		}

		int taken = Math.min(amount, current.getCount());
		ItemStack removed = current.split(taken);
		if (current.isEmpty()) {
			slots.set(index, ItemStack.EMPTY);
		}
		setDirty();
		return removed;
	}

	private void resetSlots(int pages) {
		pageCount = Math.max(1, pages);
		slots.clear();
		for (int i = 0; i < pageCount * SLOTS_PER_PAGE; i++) {
			slots.add(ItemStack.EMPTY);
		}
	}

	private SavedState toState() {
		List<SavedSlot> items = new ArrayList<>();
		for (int i = 0; i < slots.size(); i++) {
			ItemStack stack = slots.get(i);
			if (!stack.isEmpty()) {
				items.add(new SavedSlot(i, stack));
			}
		}
		return new SavedState(pageCount, items);
	}

	private static TrashData fromState(SavedState state) {
		TrashData data = new TrashData();
		int pages = Math.max(1, state.pageCount());

		for (SavedSlot savedSlot : state.items()) {
			if (savedSlot.slot() >= 0) {
				pages = Math.max(pages, savedSlot.slot() / SLOTS_PER_PAGE + 1);
			}
		}

		data.resetSlots(pages);
		for (SavedSlot savedSlot : state.items()) {
			int index = savedSlot.slot();
			ItemStack stack = savedSlot.stack();
			if (index >= 0 && index < data.slots.size() && !stack.isEmpty()) {
				data.slots.set(index, stack.copy());
			}
		}
		return data;
	}

	private record SavedSlot(int slot, ItemStack stack) {
	}

	private record SavedState(int pageCount, List<SavedSlot> items) {
	}
}

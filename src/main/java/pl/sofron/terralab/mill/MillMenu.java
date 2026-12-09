package pl.sofron.terralab.mill;

import net.minecraft.world.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;

public final class MillMenu extends AbstractContainerMenu {
    private final Container mill;
    public MillMenu(int id, Inventory inventory) { this(id, inventory, new SimpleContainer(2)); }
    MillMenu(int id, Inventory inventory, Container mill) {
        super(MillContent.MENU, id);
        this.mill = mill;
        addSlot(new Slot(mill, 0, 56, 20, Slot.Section.INPUT) {
            @Override public boolean mayPlace(ItemStack stack) { return stack.is(Items.WHEAT); }
        });
        addSlot(new Slot(mill, 1, 104, 20, Slot.Section.RESULT) {
            @Override public boolean mayPlace(ItemStack stack) { return false; }
        });
        addStandardInventorySlots(inventory, 8, 51);
    }
    @Override public boolean stillValid(Player player) { return mill.stillValid(player); }
    @Override public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        ItemStack stack = slot.getItem(), original = stack.copy();
        if (stack.isEmpty()) return ItemStack.EMPTY;
        boolean moved = index < 2 ? moveItemStackTo(stack, 2, slots.size(), true)
                : stack.is(Items.WHEAT) && moveItemStackTo(stack, 0, 1, false);
        if (!moved) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player, stack);
        return original;
    }
}

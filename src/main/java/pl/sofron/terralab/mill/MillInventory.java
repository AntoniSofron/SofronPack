package pl.sofron.terralab.mill;

import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.*;

public final class MillInventory extends BaseContainerBlockEntity {
    private NonNullList<ItemStack> items = NonNullList.withSize(2, ItemStack.EMPTY);
    int progress;

    public MillInventory(BlockPos pos, BlockState state) {
        super(MillContent.INVENTORY, pos, state);
        // Pre-inventory saves kept the two counts in the block palette.
        items.set(0, new ItemStack(Items.WHEAT, state.getValue(MillBlock.INPUT)));
        items.set(1, new ItemStack(MillContent.FLOUR, state.getValue(MillBlock.OUTPUT)));
    }
    @Override protected NonNullList<ItemStack> getItems() { return items; }
    @Override protected void setItems(NonNullList<ItemStack> value) { items = value; }
    @Override public int getContainerSize() { return 2; }
    @Override protected Component getDefaultName() { return Component.translatable("block.sofronpack.mill"); }
    @Override protected AbstractContainerMenu createMenu(int id, Inventory player) { return new MillMenu(id, player, this); }
    @Override public boolean canPlaceItem(int slot, ItemStack stack) { return slot == 0 && stack.is(Items.WHEAT); }

    void grind(ServerLevel level, BlockPos pos) {
        var wheat = getItem(0);
        var flour = getItem(1);
        if (!wheat.is(Items.WHEAT) || wheat.isEmpty()) {
            if (progress != 0) { progress = 0; setChanged(); }
            return;
        }
        if ((!flour.isEmpty() && !flour.is(MillContent.FLOUR)) || flour.getCount() >= MillLogic.CAPACITY) return;
        if (!MillBlock.powered(level, pos)) return;
        if (++progress >= MillLogic.GRIND_TICKS) {
            wheat.shrink(1);
            if (flour.isEmpty()) setItem(1, new ItemStack(MillContent.FLOUR));
            else flour.grow(1);
            progress = 0;
        }
        setChanged();
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        ContainerHelper.saveAllItems(out, items);
        out.putInt("MillProgress", progress);
    }
    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        items = NonNullList.withSize(2, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(in, items);
        progress = Math.clamp(in.getIntOr("MillProgress", 0), 0, MillLogic.GRIND_TICKS - 1);
    }
}

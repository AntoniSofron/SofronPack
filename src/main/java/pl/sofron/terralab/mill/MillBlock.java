package pl.sofron.terralab.mill;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

public final class MillBlock extends Block implements net.minecraft.world.level.block.EntityBlock {
    public static final IntegerProperty INPUT = IntegerProperty.create("input", 0, 8);
    public static final IntegerProperty OUTPUT = IntegerProperty.create("output", 0, 8);

    public MillBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(INPUT, 0).setValue(OUTPUT, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(INPUT, OUTPUT);
    }

    static boolean powered(ServerLevel level, BlockPos pos) {
        return MillLogic.powered(distance -> {
            BlockPos above = pos.above(distance);
            if (above.getY() < level.getMinY() || above.getY() >= level.getMinY() + level.getHeight())
                return MillLogic.Part.OTHER;
            BlockState state = level.getBlockState(above);
            if (state.is(MillContent.SHAFT)) return MillLogic.Part.SHAFT;
            if (state.is(MillContent.SAILS)) return MillLogic.Part.SAILS;
            return MillLogic.Part.OTHER;
        });
    }

    @Override
    public MillInventory newBlockEntity(BlockPos pos, BlockState state) {
        return new MillInventory(pos, state);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                Player player, BlockHitResult hit) {
        if (level.getBlockEntity(pos) instanceof MillInventory mill && !level.isClientSide()) player.openMenu(mill);
        return InteractionResult.SUCCESS;
    }

    @Override
    public <T extends net.minecraft.world.level.block.entity.BlockEntity>
            net.minecraft.world.level.block.entity.BlockEntityTicker<T> getTicker(Level level, BlockState state,
                    net.minecraft.world.level.block.entity.BlockEntityType<T> type) {
        return !level.isClientSide() && type == MillContent.INVENTORY
                ? (world, pos, block, entity) -> ((MillInventory)entity).grind((ServerLevel)world, pos) : null;
    }
}

package pl.sofron.terralab.trees;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Server-side axe cuts. No world scans, saved markers or client packets. */
public final class TreeFelling {
    private TreeFelling() {}
    private record Species(Block log, Block wood, Block leaves, boolean fungus) {
        boolean trunk(BlockState s) { return s.is(log) || s.is(wood); }
        boolean crown(BlockState s) {
            if (s.getValueOrElse(BlockStateProperties.PERSISTENT, false)) return false;
            if (s.is(leaves)) return true;
            if (log == Blocks.POPLAR_LOG) return s.is(Blocks.RED_POPLAR_LEAVES) || s.is(Blocks.ORANGE_POPLAR_LEAVES);
            return log == Blocks.OAK_LOG && (s.is(Blocks.AZALEA_LEAVES) || s.is(Blocks.FLOWERING_AZALEA_LEAVES));
        }
    }
    private static final Map<Block, Species> TYPES = new IdentityHashMap<>();
    private static final Direction[] SIDES = Direction.values();
    private static final int MAX_LOGS = 512, MAX_LEAVES = 2048;
    private static final ThreadLocal<Boolean> CUTTING = ThreadLocal.withInitial(() -> false);
    private record Decay(ServerLevel level, long due, ArrayDeque<BlockPos> leaves) {}
    private static final ArrayDeque<Decay> DECAY = new ArrayDeque<>();

    public static void register() {
        for (String name : "oak birch spruce jungle acacia dark_oak cherry mangrove pale_oak".split(" "))
            addTree("minecraft", name);
        for (String name : "apple chestnut pine fir redwood palm cypress".split(" "))
            addTree("sofronpack", name);
        add(new Species(Blocks.POPLAR_LOG, Blocks.POPLAR_WOOD, Blocks.YELLOW_POPLAR_LEAVES, false));
        add(new Species(Blocks.CRIMSON_STEM, Blocks.CRIMSON_HYPHAE, Blocks.NETHER_WART_BLOCK, true));
        add(new Species(Blocks.WARPED_STEM, Blocks.WARPED_HYPHAE, Blocks.WARPED_WART_BLOCK, true));
        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, entity) -> {
            if (!(world instanceof ServerLevel level) || !(player instanceof ServerPlayer serverPlayer)
                    || player.isShiftKeyDown() || !player.getMainHandItem().is(ItemTags.AXES)) return;
            Species type = TYPES.get(state.getBlock());
            if (type == null || CUTTING.get() || type.trunk(level.getBlockState(pos))) return;
            CUTTING.set(true);
            try {
                cut(level, serverPlayer, pos.immutable(), type);
            } finally {
                CUTTING.remove();
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> decay());
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> DECAY.clear());
    }

    private static void addTree(String namespace, String name) {
        var blocks = BuiltInRegistries.BLOCK;
        add(new Species(blocks.getValue(Identifier.fromNamespaceAndPath(namespace, name + "_log")),
                blocks.getValue(Identifier.fromNamespaceAndPath(namespace, name + "_wood")),
                blocks.getValue(Identifier.fromNamespaceAndPath(namespace, name + "_leaves")), false));
    }

    private static void add(Species type) {
        if (type.log == Blocks.AIR || type.leaves == Blocks.AIR) throw new IllegalStateException("Missing tree blocks: " + type);
        TYPES.put(type.log, type);
        if (type.wood != Blocks.AIR) TYPES.put(type.wood, type);
    }

    private static void cut(ServerLevel level, ServerPlayer player, BlockPos root, Species type) {
        var axe = player.getMainHandItem();
        var logs = new ArrayList<BlockPos>();
        var seen = new HashSet<BlockPos>();
        var crown = new HashSet<BlockPos>();
        logs.add(root);
        seen.add(root);
        for (int i = 0; i < logs.size(); i++) {
            BlockPos p = logs.get(i);
            for (int dy = 0; dy <= 1; dy++)
                for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                    BlockPos q = p.offset(dx, dy, dz);
                    if (!seen.add(q) || !level.hasChunkAt(q)) continue;
                    BlockState state = level.getBlockState(q);
                    if (type.crown(state)) crown.add(q);
                    if (!type.trunk(state)) continue;
                    int radius = Math.max(Math.abs(q.getX() - root.getX()), Math.abs(q.getZ() - root.getZ()));
                    if (radius > 12 || q.getY() - root.getY() > 96 || logs.size() >= MAX_LOGS) return;
                    // Do not walk across a branch into another independently supported trunk.
                    if (radius > 1 && supportedColumn(level, q, root.getY(), type)) continue;
                    logs.add(q);
                }
        }
        if (crown.isEmpty()) return;
        for (int i = 1; i < logs.size(); i++) {
            BlockPos p = logs.get(i);
            if (player.getMainHandItem() != axe || axe.isEmpty() || player.isShiftKeyDown()
                    || !level.hasChunkAt(p) || !type.trunk(level.getBlockState(p))
                    || !player.mayInteract(level, p) || !player.gameMode.destroyBlock(p)) return;
        }
        collectCrown(level, player, type, crown, root.getY());
    }

    private static boolean supportedColumn(ServerLevel level, BlockPos pos, int floor, Species type) {
        while (pos.getY() > floor) {
            pos = pos.below();
            if (!type.trunk(level.getBlockState(pos))) return false;
        }
        BlockState below = level.getBlockState(pos.below());
        return type.trunk(below) || below.isSolidRender();
    }

    private static void collectCrown(ServerLevel level, ServerPlayer player, Species type,
                                     Set<BlockPos> seeds, int floor) {
        var queue = new ArrayList<>(seeds);
        var visited = new HashSet<>(seeds);
        int start = 0;
        for (int step = 1; step < (type.fungus ? 4 : 7) && start < queue.size(); step++) {
            int end = queue.size();
            for (; start < end; start++) for (Direction side : SIDES) {
                BlockPos q = queue.get(start).relative(side);
                if (q.getY() < floor || !visited.add(q) || !level.hasChunkAt(q)) continue;
                if (type.crown(level.getBlockState(q))) queue.add(q);
                if (queue.size() >= MAX_LEAVES) return;
            }
        }
        if (!type.fungus) {
            // Wait for vanilla leaf-distance updates. Supported and player-placed leaves survive.
            if (DECAY.size() < 64) DECAY.add(new Decay(level, level.getGameTime() + 16, new ArrayDeque<>(queue)));
            return;
        }
        // Wart caps never decay. Use ordinary player breaks, including protection hooks.
        var axe = player.getMainHandItem();
        for (BlockPos p : queue) {
            if (axe.isEmpty() || player.getMainHandItem() != axe || player.isShiftKeyDown()) break;
            if (type.crown(level.getBlockState(p)) && player.mayInteract(level, p))
                player.gameMode.destroyBlock(p);
        }
    }

    private static void decay() {
        for (int budget = 64; budget > 0 && !DECAY.isEmpty(); budget--) {
            Decay job = DECAY.peek();
            if (job.level.getGameTime() < job.due) break;
            BlockPos pos = job.leaves.remove();
            if (job.leaves.isEmpty()) DECAY.remove();
            if (!job.level.hasChunkAt(pos)) continue;
            BlockState s = job.level.getBlockState(pos);
            if (s.getBlock() instanceof net.minecraft.world.level.block.LeavesBlock
                    && !s.getValue(BlockStateProperties.PERSISTENT)
                    && s.getValue(BlockStateProperties.DISTANCE) == 7)
                s.randomTick(job.level, pos, job.level.getRandom());
        }
    }
}

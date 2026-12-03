package pl.sofron.terralab.soil;

import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

// For each exposed horizontal face, classify the surrounding columns at that elevation.
// Reversing the vertical direction applies the same terrace rule to an underside.
final class TerrainFaces {
    private static final int SIZE = 48;
    private static final int[] AXES = {1, -1, SIZE, -SIZE};
    private static final byte FLAT = 1, HIGH = 2, HALF = 3, OTHER = 4;
    private final WorldGenLevel level;
    private final ChunkAccess chunk;
    private final ChunkAccess[] neighbors = new ChunkAccess[9];
    private final Map<Block,Block> slabs;
    private final Set<Block> transitions;
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    private final int startX, startZ;
    private final int[] stamps = new int[SIZE*SIZE];
    private final byte[] cells = new byte[SIZE*SIZE];
    private final boolean[] planned = new boolean[256];
    private int y, outward, stamp;

    TerrainFaces(WorldGenLevel level, ChunkAccess chunk, Map<Block,Block> slabs, Set<Block> transitions) {
        this.level = level;
        this.chunk = chunk;
        neighbors[4] = chunk;
        this.slabs = slabs;
        this.transitions = transitions;
        startX = chunk.getPos().getMinBlockX();
        startZ = chunk.getPos().getMinBlockZ();
    }

    private BlockState read(int i, int dy) {
        int x = i % SIZE, z = i / SIZE;
        int slot = (z >> 4) * 3 + (x >> 4);
        var source = neighbors[slot];
        cursor.set(startX+x-16, y+dy, startZ+z-16);
        if (source == null) neighbors[slot] = source = level.getChunk(cursor.getX() >> 4, cursor.getZ() >> 4);
        return source.getBlockState(cursor);
    }

    private boolean thinSnow(BlockState state) {
        return outward == 1 && state.is(Blocks.SNOW) && state.getValue(SnowLayerBlock.LAYERS) <= 3;
    }

    private static boolean sourceWater(BlockState state) {
        return state.is(Blocks.WATER) && state.getFluidState().isSource();
    }

    private static boolean groundCover(BlockState state) {
        return (state.getBlock() instanceof VegetationBlock || state.is(Blocks.SUGAR_CANE)
                || state.is(Blocks.CACTUS) || state.is(Blocks.BAMBOO) || state.is(Blocks.CACTUS_FLOWER))
                && state.getFluidState().isEmpty() && !state.hasBlockEntity();
    }

    private boolean liftCover(BlockPos base, BlockState cover, BlockState shape) {
        BlockPos top = base.above();
        while (top.getY() <= level.getMaxY() && groundCover(level.getBlockState(top))) top = top.above();
        if (top.getY() > level.getMaxY() || !level.isEmptyBlock(top)) return false;
        int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        if (!level.setBlock(base, shape, flags)) return false;
        if (!cover.canSurvive(level, base.above())) {
            level.setBlock(base, cover, flags);
            return false;
        }
        for (BlockPos dest = top; dest.getY() > base.getY()+1; dest = dest.below())
            level.setBlock(dest, level.getBlockState(dest.below()), flags);
        level.setBlock(base.above(), cover, flags);
        return true;
    }

    private boolean open(BlockState state) {
        return state.isAir() || sourceWater(state) || thinSnow(state) || outward == 1 && groundCover(state);
    }

    private byte cell(int i) {
        if (stamps[i] == stamp) return cells[i];
        var at = read(i, 0);
        byte kind = OTHER;
        if (slabs.containsKey(at.getBlock())) {
            if (open(read(i, outward))) kind = HIGH;
        } else if (slabs.containsKey(read(i, -outward).getBlock())) {
            if (open(at)) kind = FLAT;
            else if (at.is(Blocks.SNOW) && outward == 1 && at.getValue(SnowLayerBlock.LAYERS) == 5) kind = HALF;
            else if (transitions.contains(at.getBlock())) {
                if (at.getBlock() instanceof SlabBlock && at.getValue(SlabBlock.TYPE) == (outward == 1 ? SlabType.BOTTOM : SlabType.TOP)
                        || at.getBlock() instanceof StairBlock && at.getValue(StairBlock.HALF) == (outward == 1 ? Half.BOTTOM : Half.TOP))
                    kind = HALF;
            }
        }
        stamps[i] = stamp;
        cells[i] = kind;
        return kind;
    }

    private boolean flat(int i) { byte k = cell(i); return k == FLAT || k == HALF; }
    private boolean edge(int i, int d) {
        return flat(i) && flat(i-d) && cell(i+d) == HIGH && cell(i+2*d) == HIGH;
    }

    private boolean band(int i) {
        for (int d : AXES) {
            int side = Math.abs(d) == 1 ? SIZE : 1;
            for (int n = 0; n < 4; n++) {
                int rim = i+n*d;
                if (!flat(rim)) break;
                if (cell(rim+d) != HIGH) continue;
                if (!edge(rim,d) || !(edge(rim+side,d) || edge(rim-side,d))) break;
                int depth = 2 << n;
                boolean deep = true;
                for (int k = 2; k < depth; k++)
                    if (!flat(rim-k*d)) { deep = false; break; }
                if (deep) return true;
                break;
            }
        }
        return false;
    }

    private boolean enclosed(int i) {
        boolean half = false;
        for (int d : AXES) {
            byte neighbor = cell(i+d);
            if (neighbor == HIGH) continue;
            if (neighbor == OTHER) {
                var wall = read(i+d, 0);
                if (wall.isCollisionShapeFullBlock(level, cursor)) continue;
            }
            if (neighbor == HALF || neighbor == FLAT && band(i+d)) half = true;
            else return false;
        }
        return half;
    }

    boolean place() {
        boolean changed = false;
        var sections = chunk.getSections();
        var protectedPieces = new java.util.ArrayList<BoundingBox>();
        if (!chunk.getAllReferences().isEmpty()) {
            var manager = level.getLevel().structureManager();
            if (level instanceof WorldGenRegion region) manager = manager.forWorldGenRegion(region);
            for (var start : manager.startsForStructure(startX >> 4, startZ >> 4, structure -> true))
                for (var piece : start.getPieces()) protectedPieces.add(piece.getBoundingBox());
        }
        for (int s = 0; s < sections.length; s++) {
            var section = sections[s];
            if (!section.maybeHas(state -> state.isAir() || state.is(Blocks.SNOW) || sourceWater(state) || groundCover(state))) continue;
            for (int h = 0; h < 16; h++) {
                if (section.hasOnlyAir() && h != 0 && h != 15) continue;
                y = level.getMinY()+16*s+h;
                if (y <= level.getMinY() || y >= level.getMaxY()) continue;
                for (outward = 1; outward >= -1; outward -= 2) {
                    if (section.hasOnlyAir()) {
                        int adjacent = s-outward;
                        if (h != (outward == 1 ? 0 : 15) || adjacent < 0 || adjacent >= sections.length
                                || sections[adjacent].hasOnlyAir()) continue;
                    }
                    stamp++;
                    boolean any = false;
                    for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                        int local = z*16+x;
                        planned[local] = false;
                        if (!open(section.getBlockState(x,h,z))) continue;
                        int sy = h-outward;
                        if (sy >= 0 && sy < 16 && !slabs.containsKey(section.getBlockState(x,sy,z).getBlock())) continue;
                        int i = (z+16)*SIZE+x+16;
                        if (cell(i) == FLAT && (band(i) || enclosed(i))) {
                            planned[local] = true;
                            any = true;
                        }
                    }
                    if (!any) continue;
                    for (int n = 0; n < 256; n++) {
                        if (!planned[n]) continue;
                        int i = ((n>>4)+16)*SIZE+(n&15)+16;
                        cursor.set(startX+(n&15),y,startZ+(n>>4));
                        if (!protectedPieces.isEmpty() && protectedPieces.stream().anyMatch(box -> box.isInside(cursor))) continue;
                        var support = read(i,-outward);
                        var cover = read(i,0);
                        BlockState shape;
                        if (!sourceWater(cover) && outward == 1 && (thinSnow(cover) || support.is(Blocks.SNOW_BLOCK)))
                            shape = Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS,5);
                        else if (support.is(Blocks.SNOW_BLOCK)) continue;
                        else shape = slabs.get(support.getBlock()).defaultBlockState()
                                .setValue(SlabBlock.TYPE, outward == 1 ? SlabType.BOTTOM : SlabType.TOP)
                                .setValue(SlabBlock.WATERLOGGED, sourceWater(cover));
                        if (groundCover(cover) ? liftCover(cursor.immutable(), cover, shape)
                                : level.setBlock(cursor,shape,Block.UPDATE_CLIENTS)) {
                            changed = true;
                            if (outward == 1 && CoveredSoil.organic(support))
                                level.setBlock(cursor.below(),Blocks.DIRT.defaultBlockState(),Block.UPDATE_CLIENTS);
                        }
                    }
                }
            }
        }
        return changed;
    }
}

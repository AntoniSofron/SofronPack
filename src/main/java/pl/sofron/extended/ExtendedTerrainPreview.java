package pl.sofron.extended;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

/** Transient horizon while decorated chunk generation catches up. Never enters the saved voxel cache. */
public final class ExtendedTerrainPreview {
    public static final String[] MATERIALS = {"minecraft:air", "minecraft:grass_block",
            "minecraft:sand", "minecraft:snow_block", "minecraft:water"};
    private static final int RADIUS = ExtendedLodLevels.FAR / ExtendedVoxelMesher.TILE_CHUNKS + 1;
    private static final long[] ORDER = ExtendedWorldPrefetch.spiralOffsets(RADIUS);
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor(job -> {
        Thread thread = new Thread(job, "SofronPack-Horizon");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });
    private static volatile Session active;
    private ExtendedTerrainPreview() {}

    private record Sample(int ground, int material, int grass, int water) {}
    public static final class Tile {
        private final Sample[] samples;
        public final int minimum, sea;
        private final int spacing, width;
        Tile(Sample[] samples, int spacing, int minimum, int sea) {
            this.samples = samples;
            this.spacing = spacing;
            this.width = 64 / spacing + 1;
            this.minimum = minimum;
            this.sea = sea;
        }

        public int ground(int x, int z) {
            int i = z / spacing * width + x / spacing;
            int dx = x % spacing, dz = z % spacing;
            int north = samples[i].ground * (spacing - dx) + samples[i + 1].ground * dx;
            int south = samples[i + width].ground * (spacing - dx) + samples[i + width + 1].ground * dx;
            int area = spacing * spacing;
            return Math.floorDiv(north * (spacing - dz) + south * dz + area / 2, area);
        }

        private Sample nearest(int x, int z) {
            return samples[(z + spacing / 2) / spacing * width + (x + spacing / 2) / spacing];
        }
        int material(int x, int z, int ground) { return ground < sea ? 4 : nearest(x, z).material; }
        int grass(int x, int z) { return nearest(x, z).grass; }
        int water(int x, int z) { return nearest(x, z).water; }
    }

    private static final class Session {
        final ServerLevel level;
        final ChunkGenerator generator;
        final RandomState random;
        final LevelHeightAccessor heights;
        // Long.hashCode on packed coordinates maps whole diagonals to one bin.
        private record TileKey(int x, int z) {
            @Override public int hashCode() { return x * 0x9e3779b9 + z; }
        }
        final ConcurrentHashMap<TileKey, Tile> tiles = new ConcurrentHashMap<>();
        final ConcurrentLinkedQueue<Long> changes = new ConcurrentLinkedQueue<>();
        final Long2ObjectLinkedOpenHashMap<Sample> samples = new Long2ObjectLinkedOpenHashMap<>(2048);
        NoiseBiomeResolver biomes;
        // A fog expansion must interrupt fine sampling even at a stationary camera.
        private record Request(long center, int radius) {}
        volatile Request requested, completed;
        volatile boolean running, failed;
        Session(ServerLevel level) {
            this.level = level;
            generator = level.getChunkSource().getGenerator();
            random = level.getChunkSource().randomState();
            heights = LevelHeightAccessor.create(level.getMinY(), level.getHeight());
        }

        Sample sample(int x, int z) {
            long key = ExtendedVoxelStore.pack(x, z);
            Sample result = samples.getAndMoveToLast(key);
            if (result != null) return result;
            int h = generator.getFirstFreeHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, heights, random);
            var biome = biomes.getNoiseBiome(x >> 2, h >> 2, z >> 2).value();
            float temp = biome.getBaseTemperature();
            int material = temp < .15f ? 3 : temp >= 1.5f || Math.abs(h - generator.getSeaLevel()) <= 1 ? 2 : 1;
            result = new Sample(h, material, biome.getGrassColor(x, z), biome.getWaterColor());
            samples.put(key, result);
            if (samples.size() > 24000) samples.removeFirst();
            return result;
        }

        void refine(Request target, int cx, int cz, int spacing, int radius) {
            for (long offset : ORDER) {
                if (active != this || target != requested) return;
                int dx = (int)(offset >> 32), dz = (int)offset;
                if (Math.max(Math.abs(dx), Math.abs(dz)) > radius) return;
                // Spend the densest height probes inside the first 48 chunks.
                if (spacing == 8 && Math.max(Math.abs(dx), Math.abs(dz)) > 12) return;
                int tx = cx + dx, tz = cz + dz;
                TileKey key = new TileKey(tx, tz);
                Tile previous = tiles.get(key);
                if (previous != null && previous.spacing <= spacing) continue;
                // No predictions are consumed for fully captured chunks, even in the first pass.
                if (fullyCaptured(tx, tz)) continue;
                int width = 64 / spacing + 1;
                var nodes = new Sample[width * width];
                // Coarse samples are exact grid points, even after the LRU rolls over.
                int stride = previous == null ? 0 : previous.spacing / spacing;
                for (int z = 0; z < width; z++) {
                    if (active != this || target != requested) return;
                    for (int x = 0; x < width; x++)
                        nodes[z * width + x] = stride > 0 && z % stride == 0 && x % stride == 0
                                ? previous.samples[(z / stride) * previous.width + x / stride]
                                : sample(tx * 64 + spacing * x, tz * 64 + spacing * z);
                }
                tiles.put(key, new Tile(nodes, spacing, heights.getMinY(), generator.getSeaLevel()));
                changes.add(ExtendedVoxelStore.pack(tx, tz));
            }
        }

        private boolean fullyCaptured(int tx, int tz) {
            for (int z = 0; z < 4; z++) for (int x = 0; x < 4; x++)
                if (!ExtendedVoxelStore.has(tx * 4 + x, tz * 4 + z)) return false;
            return true;
        }

        void generate() {
            try {
                if (biomes == null) biomes = generator.getBiomeSource().createCachingResolver(random);
                Request target;
                do {
                    target = requested;
                    int cx = (int)(target.center >> 32), cz = (int)target.center;
                    tiles.keySet().removeIf(k -> Math.abs(k.x - cx) > RADIUS + 2
                            || Math.abs(k.z - cz) > RADIUS + 2);
                    int radius = target.radius;
                    for (int spacing = 32; spacing >= 8 && active == this && target == requested; spacing /= 2)
                        refine(target, cx, cz, spacing, radius);
                    if (target == requested) completed = target;
                } while (active == this && target != requested);
            } catch (RuntimeException error) {
                failed = true;
                System.err.println("[SofronPack] Background horizon sampling: " + error.getMessage());
            } finally { running = false; }
        }
    }

    public static void move(ServerLevel level, int cx, int cz) {
        if (level.dimension() != Level.OVERWORLD ||
                !(level.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator)) {
            clear(); return;
        }
        Session s = active;
        if (s == null || s.level != level) active = s = new Session(level);
        long center = ExtendedVoxelStore.pack(Math.floorDiv(cx, 4), Math.floorDiv(cz, 4));
        if (s.failed) return;
        int radius = VisibilityRange.preparationChunks() / 4 + 1;
        var previous = s.requested;
        if (previous == null || previous.center != center || previous.radius != radius)
            s.requested = new Session.Request(center, radius);
        if (!s.running && s.completed != s.requested) {
            s.running = true;
            WORK.execute(s::generate);
        }
    }

    /** Allow the renderer to start on a fresh world before any voxel capture. */
    public static boolean hasTiles() {
        Session s = active;
        return s != null && !s.tiles.isEmpty();
    }

    public static Tile get(int chunkX, int chunkZ) {
        Session s = active;
        return s == null ? null : s.tiles.get(new Session.TileKey(Math.floorDiv(chunkX, 4), Math.floorDiv(chunkZ, 4)));
    }
    public static Long pollChanged() { Session s = active; return s == null ? null : s.changes.poll(); }
    public static void clear() { active = null; }
}

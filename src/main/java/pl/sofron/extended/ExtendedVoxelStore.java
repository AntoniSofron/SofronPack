package pl.sofron.extended;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.block.RenderShape;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.*;

/**
 * Block-material voxel data for the 64-chunk LOD. The data format is independent
 * of worldgen, resource packs and GPU backends, so existing world saves are safe.
 * A sampled block is an axis-aligned cube, never a triangulated height field.
 */
public final class ExtendedVoxelStore {
    public static final int CELL = 1;
    public static final int GRID = 16 / CELL;
    private static final int MAGIC = 0x53465634; // SFV4
    private static final int VERSION = 7;
    private static final int LEGACY_VERSION = 4;
    private static final int MAX_RECORD = 1_048_576;
    private static volatile Session current;
    private static volatile long generation;

    private ExtendedVoxelStore() {}

    /** A compressed immutable 16 x full-height x 16 material-palette grid. */
    public record VoxelChunk(int chunkX, int chunkZ, int minY, int yCount,
                             int grassTint, int foliageTint, int waterTint,
                             String[] palette, byte[] deflated) {
        public VoxelChunk {
            if (yCount < 1 || yCount > 1024 || palette.length == 0
                    || palette.length > 32767 || deflated.length > MAX_RECORD) {
                throw new IllegalArgumentException("Invalid voxel snapshot dimensions");
            }
            // SofronPack immutable value pooling: large numbers
            // of snapshots reuse the same block-state identifiers. Only the
            // String references are shared, never mutable palette arrays.
            palette = palette.clone();
            for (int i = 0; i < palette.length; i++)
                palette[i] = pl.sofron.optimization.memory.SofronVoxelPalettePool.canonicalize(palette[i]);
            deflated = deflated.clone();
        }

        public short[] unpack() {
            return ExtendedVoxelCodec.decode(deflated, GRID * GRID * yCount, palette.length);
        }

        public boolean same(VoxelChunk other) {
            return other != null && minY == other.minY && yCount == other.yCount
                    && grassTint == other.grassTint && foliageTint == other.foliageTint
                    && waterTint == other.waterTint && Arrays.equals(palette, other.palette)
                    && Arrays.equals(deflated, other.deflated);
        }
    }

    // All voxel archive I/O runs off the integrated server and render threads.
    // The single writer preserves append order and prevents concurrent compaction.
    private static final ExecutorService WRITE_IO = Executors.newSingleThreadExecutor(job -> {
        Thread thread = new Thread(job, "SofronPack-LOD-Archive");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });

    // Long.hashCode(pack(x,z)) collapses whole diagonals to x ^ z.
    // Keep the original packed coordinates for notifications and storage.
    private record ChunkKey(int x, int z) {
        @Override public int hashCode() {
            return x * 0x9e3779b9 + z;
        }
    }

    private static final class Session {
        final Path file;
        final Path meshDirectory;
        final ConcurrentHashMap<ChunkKey, VoxelChunk> chunks = new ConcurrentHashMap<>();
        final ConcurrentLinkedQueue<Long> changed = new ConcurrentLinkedQueue<>();
        DataOutputStream output;
        int unflushed;
        // These counters are based on actual serialized record lengths.
        // No storage cap and no eviction of unique snapshots.
        final Long2IntOpenHashMap latestRecordSizes = new Long2IntOpenHashMap();
        long archiveBytes = 8L, liveBytes = 8L;
        boolean legacyArchive, repackV4;
        final ConcurrentHashMap<Long, VoxelChunk> queuedUpdates = new ConcurrentHashMap<>();
        final ConcurrentLinkedQueue<Long> writeOrder = new ConcurrentLinkedQueue<>();
        final java.util.concurrent.atomic.AtomicBoolean writerScheduled =
                new java.util.concurrent.atomic.AtomicBoolean();
        Session(Path file) {
            this.file = file;
            String name = file.getFileName().toString().replace(".voxel.v4.bin", "");
            meshDirectory = file.getParent().resolve(name).resolve("lod-mesh-v1");
        }

        void queue(VoxelChunk voxel) {
            long key = pack(voxel.chunkX(), voxel.chunkZ());
            // Multiple updates of the same chunk share one pending write.
            if (queuedUpdates.put(key, voxel) == null) writeOrder.add(key);
            schedule();
        }

        private void schedule() {
            if (writerScheduled.compareAndSet(false, true)) WRITE_IO.execute(this::drain);
        }

        private void drain() {
            try {
                Long key;
                while ((key = writeOrder.poll()) != null) {
                    VoxelChunk voxel = queuedUpdates.remove(key);
                    if (voxel == null) continue;
                    try {
                        add(voxel);
                    } catch (IOException problem) {
                        System.err.println("[SofronPack] Background voxel write: "
                                + problem.getMessage());
                    }
                }
            } finally {
                writerScheduled.set(false);
                if (!writeOrder.isEmpty()) schedule();
            }
        }

        void load() throws IOException {
            Files.createDirectories(file.getParent());
            if (!Files.exists(file)) {
                try (DataOutputStream header = new DataOutputStream(Files.newOutputStream(file,
                        StandardOpenOption.CREATE_NEW))) {
                    header.writeInt(MAGIC);
                    header.writeInt(VERSION);
                }
            }
            CRC32 checksum=new CRC32();
            boolean upgradeHeader;
            long lastGood = 8L;
            try (DataInputStream in = new DataInputStream(new BufferedInputStream(
                    Files.newInputStream(file), 65536))) {
                int magic = in.readInt(), version = in.readInt();
                if (magic != MAGIC || (version < LEGACY_VERSION || version > VERSION)) {
                    throw new IOException("Unsupported voxel cache: " + file);
                }
                upgradeHeader = version < VERSION;
                legacyArchive = version < 6;
                repackV4 = version == LEGACY_VERSION;
                byte[] payload=new byte[8192];
                while (true) {
                    int size;
                    try { size = in.readInt(); }
                    catch (EOFException eof) { break; }
                    if (size < 20 || size > MAX_RECORD) break;
                    int crc;
                    try { crc = in.readInt(); }
                    catch (EOFException eof) { break; }
                    if (payload.length<size) payload=new byte[size];
                    if (in.readNBytes(payload,0,size)!=size) break;
                    checksum.reset();
                    checksum.update(payload,0,size);
                    if ((int)checksum.getValue() != crc) break;
                    VoxelChunk chunk;
                    try { chunk = readPayload(payload,size); }
                    catch (IOException | IllegalArgumentException ex) { break; }
                    long key = pack(chunk.chunkX(), chunk.chunkZ());
                    chunks.put(new ChunkKey(chunk.chunkX(), chunk.chunkZ()), chunk);
                    rememberSize(key, size + 8);
                    lastGood += 8L + size;
                }
            }
            if (Files.size(file) != lastGood) {
                try (var channel = java.nio.channels.FileChannel.open(file, StandardOpenOption.WRITE)) {
                    channel.truncate(lastGood); // interrupted last write, never lose earlier records
                }
            }
            archiveBytes = lastGood;
            // The v7 reader accepts both old and new payloads. Upgrade only
            // the header before appending; the old data are never discarded.
            if (upgradeHeader) {
                try (RandomAccessFile header = new RandomAccessFile(file.toFile(), "rw")) {
                    header.seek(4);
                    header.writeInt(VERSION);
                    header.getFD().sync();
                }
            }
            openAppend();
        }

        private void openAppend() throws IOException {
            output = new DataOutputStream(new BufferedOutputStream(
                    Files.newOutputStream(file, StandardOpenOption.APPEND), 65536));
        }

        private void rememberSize(long key, int size) {
            liveBytes += size - latestRecordSizes.put(key, size);
        }

        private static void writeRecord(DataOutputStream stream, byte[] data) throws IOException {
            CRC32 checksum = new CRC32();
            checksum.update(data);
            stream.writeInt(data.length);
            stream.writeInt((int)checksum.getValue());
            stream.write(data);
        }

        void add(VoxelChunk chunk) throws IOException {
            byte[] data = payload(chunk);
            if (output == null) openAppend();
            writeRecord(output, data);
            archiveBytes += data.length + 8L;
            rememberSize(pack(chunk.chunkX(), chunk.chunkZ()), data.length + 8);
            if (++unflushed >= 256) flush();
        }

        void flush() throws IOException {
            if (output != null) output.flush();
            unflushed = 0;
        }

        void close() {
            // World shutdown is a durability barrier: all queued records and
            // compaction must finish before opening the next world archive.
            try {
                WRITE_IO.submit(() -> {
                    drain();
                    closeFile();
                }).get();
            } catch (InterruptedException interruption) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted closing voxel archive", interruption);
            } catch (java.util.concurrent.ExecutionException error) {
                throw new IllegalStateException("Voxel archive writer failed", error.getCause());
            }
        }

        private void closeFile() {
            try {
                if (output != null) output.close();
                output = null;
                // Replace only superseded records. Every unique chunk
                // survives, irrespective of total archive size. A legacy
                // archive is also re-encoded losslessly on the archive worker.
                if (Files.isRegularFile(file) && (legacyArchive || archiveBytes - liveBytes > Math.min(8L << 20, liveBytes / 4))) {
                    Path compact = file.resolveSibling(file.getFileName() + ".compact");
                    long written = 8L;
                    try {
                        try (DataOutputStream stream = new DataOutputStream(new BufferedOutputStream(
                                Files.newOutputStream(compact, StandardOpenOption.CREATE,
                                        StandardOpenOption.TRUNCATE_EXISTING), 65536))) {
                            stream.writeInt(MAGIC);
                            stream.writeInt(VERSION);
                            for (VoxelChunk chunk : chunks.values()) {
                                VoxelChunk stored = chunk;
                                if (repackV4 && ExtendedVoxelCodec.legacy(chunk.deflated())) {
                                    try {
                                        byte[] compressed = ExtendedVoxelCodec.encode(chunk.unpack(), chunk.palette().length);
                                        if (compressed.length < chunk.deflated().length)
                                            stored = new VoxelChunk(chunk.chunkX(), chunk.chunkZ(), chunk.minY(),
                                                    chunk.yCount(), chunk.grassTint(), chunk.foliageTint(),
                                                    chunk.waterTint(), chunk.palette(), compressed);
                                    } catch (IllegalArgumentException badRecord) {
                                        // Preserve even an unreadable old payload; do not silently delete data.
                                        System.err.println("[SofronPack] Could not repack legacy voxel: " + badRecord.getMessage());
                                    }
                                }
                                byte[] data = payload(stored);
                                writeRecord(stream, data);
                                written += data.length + 8L;
                            }
                        }
                        try {
                            Files.move(compact, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                        } catch (AtomicMoveNotSupportedException unsupported) {
                            Files.move(compact, file, StandardCopyOption.REPLACE_EXISTING);
                        }
                        System.out.println("[SofronPack] Voxel archive repacked: " + archiveBytes
                                + " -> " + written + " bytes; " + chunks.size() + " unique chunks retained");
                    } finally {
                        Files.deleteIfExists(compact);
                    }
                }
            } catch (IOException ex) {
                System.err.println("[SofronPack] Voxel cache close: " + ex.getMessage());
            }
        }
    }

    public static synchronized void open(Path save, String dimension) {
        String name = dimension.replaceAll("[^a-zA-Z0-9_.-]", "_");
        Path path = save.resolve("sofronpack-extended-world")
                .resolve(name + ".voxel.v4.bin").toAbsolutePath().normalize();
        Session old = current;
        if (old != null && old.file.equals(path)) return;
        close();
        Session next = new Session(path);
        try {
            next.load();
            current = next;
            generation++;
            System.out.println("[SofronPack] Voxel LOD: restored " + next.chunks.size() + " chunks");
        } catch (IOException exception) {
            // load opens the append stream only after a successful recovery.
            System.err.println("[SofronPack] Voxel LOD cache: " + exception.getMessage());
        }
    }

    public static synchronized void close() {
        Session old = current;
        current = null;
        if (old != null) old.close();
        generation++;
    }

    public static synchronized void flush() {
        Session session = current;
        if (session != null) WRITE_IO.execute(() -> {
            try { session.flush(); }
            catch (IOException ex) {
                System.err.println("[SofronPack] Background voxel flush: " + ex.getMessage());
            }
        });
    }

    /** World-specific directory for persistent packed render meshes. */
    public static Path meshCacheDirectory() {
        Session s = current;
        return s == null ? null : s.meshDirectory;
    }

    public static long generation() { return generation; }
    public static int count() { Session s = current; return s == null ? 0 : s.chunks.size(); }
    public static boolean has(int x, int z) {
        Session s = current;
        return s != null && s.chunks.containsKey(new ChunkKey(x, z));
    }
    public static VoxelChunk get(int x, int z) {
        Session s = current;
        return s == null ? null : s.chunks.get(new ChunkKey(x, z));
    }
    public static Long pollChanged() {
        Session s = current;
        return s == null ? null : s.changed.poll();
    }
    public static synchronized boolean put(VoxelChunk voxel) {
        Session s = current;
        if (s == null) return false;
        ChunkKey id = new ChunkKey(voxel.chunkX(), voxel.chunkZ());
        VoxelChunk old = s.chunks.get(id);
        if (voxel.same(old)) return false;
        s.chunks.put(id, voxel);
        s.changed.add(pack(id.x(), id.z()));
        s.queue(voxel);
        return true;
    }

    /**
     * Immutable-by-ownership capture of a live chunk. Block states and biome
     * tints are read ONLY on the server thread; pure zlib compression of the
     * copied primitive volume can safely run on a bounded worker pool.
     */
    public record CapturedVoxel(int chunkX, int chunkZ, int minY, int yCount,
                                int grassTint, int foliageTint, int waterTint,
                                String[] palette, short[] cells) {
        public VoxelChunk encode() {
            return ExtendedVoxelStore.encode(chunkX, chunkZ, minY, yCount,
                    grassTint, foliageTint, waterTint, palette, cells);
        }
    }

    public static VoxelChunk sample(ServerLevel level, LevelChunk chunk) {
        return captureSections(level, chunk).get();
    }

    /** Copy compact section palettes on the server thread. The encoder owns every copy. */
    public static java.util.function.Supplier<VoxelChunk> captureSections(net.minecraft.world.level.Level level, ChunkAccess chunk) {
        long start = System.nanoTime();
        try {
            return snapshotSections(level, chunk);
        } finally {
            pl.sofron.optimization.SofronFrameTiming.reportIfSlow(
                    "chunk section snapshot", start, 8_000_000L);
        }
    }

    private static java.util.function.Supplier<VoxelChunk> snapshotSections(
            net.minecraft.world.level.Level level, ChunkAccess chunk) {
        int chunkX = chunk.getPos().x(), chunkZ = chunk.getPos().z(), minY = level.getMinY();
        var live = chunk.getSections();
        // Tints are sampled once below. Avoid copying biome storage per section.
        @SuppressWarnings("unchecked")
        var sections = (PalettedContainer<BlockState>[]) new PalettedContainer<?>[live.length];
        for (int i = 0; i < live.length; i++)
            if (!live[i].hasOnlyAir()) sections[i] = live[i].getStates().copy();
        int x = chunkX * 16 + 8, z = chunkZ * 16 + 8;
        int y = chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, 8, 8);
        var holder = chunk.getBiome(x, y, z);
        var biome = holder.value();
        int grass = biome.getGrassColor(x, z), foliage = biome.getFoliageColor(), water = biome.getWaterColor();
        var palette = holder.unwrapKey().map(key -> pl.sofron.terralab.BiomePalette.get(key.identifier().toString())).orElse(null);
        int packedFoliage = (foliage & 0xffffff) | (palette == null ? 0 : palette.id() << 24);
        return () -> encodeSections(chunkX, chunkZ, minY, grass, packedFoliage, water, sections);
    }

    // Block states are immutable registry singletons. Bound each encoder's table
    // so modded states cannot cause unbounded retention.
    private static final ThreadLocal<IdentityHashMap<BlockState,String>> STATE_IDS=
            ThreadLocal.withInitial(IdentityHashMap::new);

    // Arrays never escape the synchronous codec. Every section overwrites
    // all 4096 cells, including all-air and invisible uniform sections.
    private static final ThreadLocal<short[]> RAW = new ThreadLocal<>();
    static short[] scratchCells(int count) {
        if (count > 256 * 1024) return new short[count];
        short[] cells = RAW.get();
        if (cells == null || cells.length != count) RAW.set(cells = new short[count]);
        return cells;
    }

    private static VoxelChunk encodeSections(int chunkX, int chunkZ, int minimum,
            int grass, int foliage, int water, PalettedContainer<BlockState>[] sections) {
        int count = sections.length * 16;
        short[] cells = scratchCells(GRID * GRID * count);
        IdentityHashMap<BlockState, Short> mapping = new IdentityHashMap<>();
        List<String> palette = new ArrayList<>();
        palette.add("minecraft:air");
        int index = 0;
        for (var section : sections) {
            int sectionEnd = index + 16 * GRID * GRID;
            if (section == null) {
                Arrays.fill(cells, index, sectionEnd, (short)0);
                index = sectionEnd;
                continue;
            }
            BlockState first = section.get(0, 0, 0);
            short material = materialIndex(first, mapping, palette);
            if (!section.maybeHas(state -> state != first)) {
                Arrays.fill(cells, index, sectionEnd, material);
                index = sectionEnd;
                continue;
            }
            BlockState previous = first;
            for (int y = 0; y < 16; y++) for (int z = 0; z < GRID; z++) {
                for (int x = 0; x < GRID; x++) {
                    BlockState state = section.get(x, y, z);
                    if (state != previous) {
                        material = materialIndex(state, mapping, palette);
                        previous = state;
                    }
                    cells[index++] = material;
                }
            }
        }
        return encode(chunkX, chunkZ, minimum, count, grass, foliage, water,
                palette.toArray(String[]::new), cells);
    }

    private static short materialIndex(BlockState state, IdentityHashMap<BlockState, Short> mapping,
                                       List<String> palette) {
        Short known = mapping.get(state);
        if (known != null) return known;
        short material = 0;
        if (!state.isAir() && (state.getRenderShape() != RenderShape.INVISIBLE || !state.getFluidState().isEmpty())) {
            material = (short) palette.size();
            var ids=STATE_IDS.get();
            if (ids.size()>=4096) ids.clear();
            palette.add(ids.computeIfAbsent(state,ExtendedVoxelStore::serializeState));
        }
        mapping.put(state, material);
        return material;
    }

    /**
     * The block registry name alone loses log axis, slabs, snow, foliage
     * persistence and all other block-state variants. Preserve serialized
     * properties so the distant texture lookup selects the correct baked
     * model instead of rendering every block with its default texture.
     */
    static String serializeState(BlockState state) {
        StringBuilder key = new StringBuilder(
                BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
        // Minecraft 26.3 exposes properties as a Stream<Property.Value<?>>.
        // valueName() uses the game's canonical encoding, including modded
        // enum values, so these survive reloads correctly.
        var values = state.getValues().toList();
        if (!values.isEmpty()) {
            key.append('[');
            for (int i = 0; i < values.size(); i++) {
                var value = values.get(i);
                if (i != 0) key.append(',');
                key.append(value.property().getName()).append('=')
                        .append(value.valueName());
            }
            key.append(']');
        }
        return key.toString();
    }

    public static VoxelChunk encode(int x, int z, int minY, int yCount,
                                    String[] palette, short[] raw) {
        return encode(x, z, minY, yCount, 0x7aaf57, 0x6ea951, 0x3f76e4,
                palette, raw);
    }

    public static VoxelChunk encode(int x, int z, int minY, int yCount,
                                    int grassTint, int foliageTint, int waterTint,
                                    String[] palette, short[] raw) {
        if (raw.length != GRID * GRID * yCount) throw new IllegalArgumentException("Voxel volume");
        byte[] compressed = ExtendedVoxelCodec.encode(raw, palette.length);
        return new VoxelChunk(x, z, minY, yCount, grassTint, foliageTint, waterTint, palette, compressed);
    }

    static byte[] payload(VoxelChunk chunk) throws IOException {
        int estimate = 32 + chunk.deflated().length + 24 * chunk.palette().length;
        try (ByteArrayOutputStream bytes = new ByteArrayOutputStream(estimate);
             DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeInt(chunk.chunkX());
            out.writeInt(chunk.chunkZ());
            out.writeInt(chunk.minY());
            out.writeShort(chunk.yCount());
            out.writeInt(chunk.grassTint());
            out.writeInt(chunk.foliageTint());
            out.writeInt(chunk.waterTint());
            // Adjacent block states often share the namespace, block name and properties.
            out.writeShort(0x8000 | chunk.palette().length);
            String previous = "minecraft:";
            for (String identifier : chunk.palette()) {
                int limit = Math.min(255, Math.min(previous.length(), identifier.length()));
                int prefix = 0;
                while (prefix < limit && previous.charAt(prefix) == identifier.charAt(prefix)) prefix++;
                out.writeByte(prefix);
                out.writeUTF(identifier.substring(prefix));
                previous = identifier;
            }
            out.writeInt(chunk.deflated().length);
            out.write(chunk.deflated());
            out.flush();
            if (bytes.size() > MAX_RECORD) throw new IOException("Oversized voxel record");
            return bytes.toByteArray();
        }
    }

    static VoxelChunk readPayload(byte[] payload) throws IOException {
        return readPayload(payload,payload.length);
    }

    private static VoxelChunk readPayload(byte[] payload,int size) throws IOException {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(payload,0,size))) {
            int x = in.readInt(), z = in.readInt(), y = in.readInt();
            int count = in.readUnsignedShort();
            int grassTint = in.readInt(), foliageTint = in.readInt(), waterTint = in.readInt();
            int flags = in.readUnsignedShort();
            boolean sharedPrefixes = (flags & 0x8000) != 0;
            int paletteSize = flags & 0x7fff;
            if (count < 1 || count > 1024 || paletteSize < 1 || paletteSize > 32767)
                throw new IOException("Invalid cache record");
            String[] palette = new String[paletteSize];
            String previous = "minecraft:";
            for (int i = 0; i < paletteSize; i++) {
                int prefix = sharedPrefixes ? in.readUnsignedByte() : 0;
                if (prefix > previous.length()) throw new IOException("Invalid palette prefix");
                String suffix = in.readUTF();
                palette[i] = prefix == 0 ? suffix : previous.substring(0, prefix) + suffix;
                previous = palette[i];
            }
            int bytes = in.readInt();
            if (bytes < 0 || bytes > MAX_RECORD || bytes > in.available()) throw new IOException("Invalid compressed length");
            return new VoxelChunk(x, z, y, count, grassTint, foliageTint, waterTint, palette, in.readNBytes(bytes));
        }
    }
    public static long pack(int x, int z) { return ((long)x << 32) | (z & 0xffffffffL); }
}

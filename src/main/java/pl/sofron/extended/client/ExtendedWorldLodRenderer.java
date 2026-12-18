package pl.sofron.extended.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import pl.sofron.extended.ExtendedLodMeshCache;
import pl.sofron.extended.ExtendedLodMeshFingerprint;
import pl.sofron.extended.ExtendedLodHandoff;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.Iterator;

import java.util.PriorityQueue;
import java.util.Comparator;
import org.joml.FrustumIntersection;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import pl.sofron.extended.ExtendedSurfaceMesh;
import pl.sofron.extended.ExtendedVolumeMesh;
import pl.sofron.extended.ExtendedTerrainPreview;
import net.caffeinemc.mods.sodium.client.render.chunk.ChunkRenderMatrices;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.DefaultTerrainRenderPasses;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.TerrainRenderPass;
import net.caffeinemc.mods.sodium.client.render.viewport.CameraTransform;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import pl.sofron.extended.ExtendedWorldConfig;
import pl.sofron.extended.ExtendedLodLevels;
import net.minecraft.world.level.ChunkPos;
import pl.sofron.extended.ExtendedVoxelMesher;
import pl.sofron.extended.ExtendedPackedQuads;
import pl.sofron.extended.ExtendedVoxelStore;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.FilterMode;

/**
 * Native RenderPearl (OpenGL + Vulkan) renderer of compact distant surface
 * tiles. The renderer is a client component of SofronPack itself: it does not
 * discover or load a separate long-range renderer.
 *
 * Four-by-four-chunk tiles share paginated GPU buffers, storing one packed
 * 48-byte instance for each quad. Source changes and camera-distance band
 * crossings invalidate geometry; native render distance stays unchanged.
 * Meshing/uploads still use small time budgets, never a visibility cap.
 */
public final class ExtendedWorldLodRenderer {
    private static final int TILE = ExtendedVoxelMesher.TILE_CHUNKS;
    private static final int FAR = ExtendedWorldConfig.DISTANT_RADIUS_CHUNKS;
    // Cached meshes only require disk decoding + GPU upload. Submit more of
    // them on re-entry without allocating all 128 chunks in a single frame.
    private static final int JOBS_PER_FRAME = 12;
    private static final int MAX_PENDING = 16;
    private static final int GPU_UPLOADS_PER_FRAME = 4;
    // Prevent first-frame GPU spikes when restoring many large forest meshes.
    private static final int GPU_BYTES_PER_FRAME = 1024 * 1024;
    private static final long GPU_UPLOAD_TIME_BUDGET_NS = 2_000_000L;
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(job -> {
        Thread thread = new Thread(job, "SofronPack-LOD-Mesh");
        thread.setDaemon(true);
        thread.setPriority(Thread.NORM_PRIORITY - 1);
        return thread;
    });
    private static ExtendedSurfaceMesh surfaces = new ExtendedSurfaceMesh(true);
    private static ExtendedVolumeMesh volumes = new ExtendedVolumeMesh(true);
    private static pl.sofron.extended.LodRgbLighting.Builder lightBuilder = new pl.sofron.extended.LodRgbLighting.Builder(volumes);
    private record Pending(long detail, CompletableFuture<ExtendedLodMeshCache.Packed> result, boolean firstSurface) {}
    // Only one replacement region is staged at a time. Its old tile stays drawable.
    private static ExtendedGpuGeometryArena.Region stagedRegion;
    private static long stagedKey;
    private static int stagedBytes;
    private static final Long2ObjectOpenHashMap<Pending> pending = new Long2ObjectOpenHashMap<>();
    private static final long FRAME_MESH_BUDGET_NS = 1_500_000L;
    // No artificial 20-chunk normal view cap or 128/256 MiB GPU quotas:
    // dense geometry is halved and pooled, not hidden when a cap is hit.
    private static final ExtendedVoxelAtlas ATLAS = new ExtendedVoxelAtlas();
    private static final int MAX_QUADS = ExtendedVoxelMesher.MAX_QUADS;
    private static final Long2ObjectOpenHashMap<GpuTile> MESHES = new Long2ObjectOpenHashMap<>();
    private static final LongOpenHashSet DIRTY = new LongOpenHashSet();
    // Transient terrain predictions do not have a persistent world fingerprint.
    // If a newer preview arrives, rebuild it rather than replaying an older
    // preview mesh that had the same captured voxel neighbours.
    private static final LongOpenHashSet REFRESHED_PREVIEWS = new LongOpenHashSet();

    private record Candidate(long key, int priority, long distance, boolean cached) {}
    // On re-entry show *already rendered* areas before building new terrain.
    // With cache misses, preserve the original distance/stage ordering.
    private static final PriorityQueue<Candidate> candidates = new PriorityQueue<>(
            Comparator.comparingInt((Candidate c) -> c.priority() & 1) // fill gaps before refinement
                    .thenComparing(c -> !c.cached())
                    .thenComparingInt(Candidate::priority).thenComparingLong(Candidate::distance));
    // Cached meshes need to shrink as the player travels AWAY from them, even
    // when those chunks are behind the camera and are no longer in the view cone.
    private static final PriorityQueue<Candidate> reductions = new PriorityQueue<>(
            Comparator.comparing((Candidate c) -> !c.cached())
                    .thenComparingLong(Candidate::distance).thenComparingInt(Candidate::priority));
    private static boolean scheduleReductionNext;
    private static final LongOpenHashSet queued = new LongOpenHashSet();
    private static float queueLookX, queueLookZ;
    private static int queueX = Integer.MIN_VALUE, queueZ;
    // Opaque depth writes allow a coarse near-to-far order. Only rebuild the
    // visible set when a culling input or the underlying mesh collection changes.
    private static final class Visible {
        GpuTile tile;
        int vertexOffset;
        Visible next;
    }
    private static final Visible[] bands=new Visible[FAR/TILE+2];
    private static final java.util.ArrayList<Visible> pool=new java.util.ArrayList<>();
    private static int used;
    private static final Matrix4f lastClip=new Matrix4f();
    private static double lastX,lastY,lastZ;
    private static float lastHorizon,lastStart;
    private static boolean visibilityValid;
    private static VulkanLodBatch indirect;
    private static boolean loggedBatch;
    private static int lastDrawCalls;
    public static int drawCalls() { return lastDrawCalls; }
    public static int visibleTiles() { return used; }

    private static final Matrix4f clipFromWorld = new Matrix4f();
    private static final Matrix4f farProjection = new Matrix4f();
    private static final Matrix4f identityTexture = new Matrix4f();
    private static final FrustumIntersection frustum = new FrustumIntersection();

    private static GpuDevice device;
    private static ExtendedGpuGeometryArena geometryArena;
    private static GpuBuffer quadIndices;
    private static GpuBuffer longProjection;
    private static int projectionAlignment;
    private static boolean projectionReady;
    private static final ByteBuffer PROJECTION_STAGING = ByteBuffer.allocateDirect(64).order(ByteOrder.nativeOrder());
    private static long worldGeneration = Long.MIN_VALUE;
    private static long lastMeshIndexGeneration = Long.MIN_VALUE;
    private static int centerX = Integer.MIN_VALUE, centerZ = Integer.MIN_VALUE;
    private static int lastRenderDistance;
    private static int meshRadius = FAR;

    // Never traverse all 4,000+ distant tiles in a single render frame.
    // A full horizon scan is spread over many frames. New camera positions
    // request another pass without aborting an already-progressing scan.
    private static final int HORIZON_TILES_PER_FRAME = 128;
    // Scan from the player outward, so cached nearby terrain appears first,
    // rather than waiting for half of a row-major 128-chunk horizon pass.
    private static final long[] HORIZON_ORDER =
            pl.sofron.extended.ExtendedWorldPrefetch.spiralOffsets(FAR / TILE + 1);
    private static final long HORIZON_SCAN_TIME_NS = 700_000L;
    private static final LodFlightWindow flight = new LodFlightWindow();
    private static final pl.sofron.extended.LodTravel travel = new pl.sofron.extended.LodTravel();
    private static boolean flying;
    private static boolean horizonScanning, horizonForce;
    private static int horizonCursor, horizonLimit, horizonAnchorTX, horizonAnchorTZ;
    private static final LongArrayList expiredMeshes = new LongArrayList();
    private static final LongArrayList expiredDirty = new LongArrayList();
    private static final LongArrayList reprioritize = new LongArrayList();
    private static int reprioritizeCursor;
    private static float handoffStart, handoffEnd;
    private static boolean failed;
    private static boolean loggedFirstUpload;
    private static boolean loggedFirstDraw;
    private static boolean loggedFirstDiskRestore;
    private static boolean loggedFirstDiskSave;

    private record GpuTile(ExtendedGpuGeometryArena.Region region, GpuBufferSlice vertices, int quads, long detail,
                           ExtendedLodMeshCache.VerticalBounds bounds)
            implements AutoCloseable {
        @Override public void close() { if (region != null) region.close(); }
    }

    private static final LodVisibilityIndex<GpuTile> spatial = new LodVisibilityIndex<>();

    private static GpuTile removeTile(long key) {
        GpuTile old=MESHES.remove(key);
        if (old!=null) {
            spatial.set(key,null,0,0);
            visibilityValid=false;
        }
        return old;
    }

    private static void publishTile(long key, GpuTile tile) {
        MESHES.put(key,tile);
        spatial.set(key,tile,tile.bounds.low(),tile.bounds.high());
        visibilityValid=false;
    }

    private ExtendedWorldLodRenderer() {}

    /**
     * Called before Minecraft opens any RenderPass. GPU uploads and buffer
     * retirement must never happen inside a live Vulkan render pass.
     */
    public static void prepareFrame(double cameraX, double cameraZ) {
        long start = System.nanoTime();
        try {
            prepareFrameInternal(cameraX, cameraZ);
        } finally {
            pl.sofron.optimization.SofronFrameTiming.reportIfSlow(
                    "LOD GPU preparation", start, 25_000_000L);
        }
    }

    private static pl.sofron.extended.LodRgbLighting.Settings lightingSettings;
    private static pl.sofron.extended.LodRgbLighting.Settings currentLighting(){
        var cfg=pl.sofron.light.SofronPackLightClient.CONFIG;
        boolean enabled = cfg!=null && cfg.dynamicLighting && cfg.coloredLighting && cfg.stationaryBlockLighting;
        float radius = cfg==null ? 10f : (float)cfg.dynamicLightRadius;
        var rules = pl.sofron.light.engine.BlockLightRules.snapshot();
        if (lightingSettings != null && lightingSettings.rules()==rules
                && lightingSettings.enabled()==enabled && lightingSettings.radius()==radius) return lightingSettings;
        return new pl.sofron.extended.LodRgbLighting.Settings(enabled,radius,rules);
    }

    private static boolean pressure;
    private static long workDeadline;

    // Each queue still advances at least one step. Avoid stacking the full
    // budgets of horizon discovery, retirement, uploads and new meshes.
    private static boolean exhausted() { return System.nanoTime() >= workDeadline; }

    private static void prepareFrameInternal(double cameraX, double cameraZ) {
        Minecraft mc = Minecraft.getInstance();
        if (!ExtendedWorldConfig.get().enabled || mc.level == null
                || !RemoteLodCache.canRender(mc, mc.level) || mc.player == null) {
            if (device != null) close();
            return;
        }
        if (failed) {
            if (device != null) close();
            return;
        }
        GpuDevice now = RenderSystem.getDevice();
        if (device != now || worldGeneration != ExtendedVoxelStore.generation()) {
            close();
            device = now;
            var info=now.getDeviceInfo();
            if ("Vulkan".equalsIgnoreCase(info.backendName()))
                projectionAlignment=Math.max(16,info.limits().minUniformOffsetAlignment());
            int limit = VulkanLodBatch.limit(now.getDeviceInfo());
            if (limit >= 2) indirect = new VulkanLodBatch(limit);
            worldGeneration = ExtendedVoxelStore.generation();
        }
        Path meshCache = ExtendedVoxelStore.meshCacheDirectory();
        long indexRevision = ExtendedLodMeshCache.indexGeneration(meshCache);
        boolean indexReady = indexRevision != Long.MIN_VALUE
                && indexRevision != lastMeshIndexGeneration;
        if (indexReady) lastMeshIndexGeneration = indexRevision;
        if (!ExtendedTerrainPreview.hasTiles() && ExtendedVoxelStore.count() == 0
                && !ExtendedLodMeshCache.exists(meshCache)) return;
        var rgb=currentLighting();
        boolean changedLighting=!rgb.equals(lightingSettings);
        lightingSettings=rgb;
        if (ATLAS.refreshModels() || changedLighting) {
            clearMeshes();
            centerX = centerZ = Integer.MIN_VALUE;
        }

        int cx = ((int)Math.floor(cameraX)) >> 4;
        int cz = ((int)Math.floor(cameraZ)) >> 4;
        int distance = Math.max(2, mc.options.getEffectiveRenderDistance());
        int radius = pl.sofron.extended.VisibilityRange.preparationChunks();
        boolean resized = meshRadius != radius;
        meshRadius = radius;
        int minTX = Math.floorDiv(cx - radius, TILE), maxTX = Math.floorDiv(cx + radius, TILE);
        int minTZ = Math.floorDiv(cz - radius, TILE), maxTZ = Math.floorDiv(cz + radius, TILE);
        float partialTick = mc.gameRenderer.mainCamera().getCameraEntityPartialTicks(mc.getDeltaTracker());
        double playerY = mc.player.getPosition(partialTick).y;
        float start = ExtendedLodHandoff.nearStartChunks(distance, playerY);
        boolean newBand = (int)start != (int)handoffStart;
        handoffStart = start;
        handoffEnd = start + ExtendedLodHandoff.overlap(distance);
        boolean moved = centerX != cx || centerZ != cz;
        boolean changedDistance = lastRenderDistance != distance;
        long workStart = System.nanoTime();
        pressure = pl.sofron.extended.LodFramePacing.beginFrame(workStart);
        flying = travel.moving(cameraX, cameraZ, workStart);
        workDeadline = workStart + (pressure ? 850_000L : flying ? 1_500_000L : 2_500_000L);
        if (moved || resized || changedDistance || newBand || indexReady) {
            boolean force = centerX == Integer.MIN_VALUE || changedDistance;
            boolean incremental = moved && flight.size() < 4096 && !force && !resized && !newBand && !indexReady
                    && Math.abs((long)cx-centerX) <= TILE && Math.abs((long)cz-centerZ) <= TILE;
            if (incremental) {
                flight.move(centerX, centerZ, cx, cz, radius, Math.max(0, (int)start - TILE));
            } else {
                // Initial load, teleport, changed range or a newly available disk index.
                flight.clear();
                beginHorizonScan(cx, cz, force || (horizonScanning && horizonForce));
                expiredMeshes.clear();
                expiredDirty.clear();
                expiredMeshes.addAll(MESHES.keySet());
                expiredDirty.addAll(DIRTY);
            }
            centerX = cx; centerZ = cz; lastRenderDistance = distance;
        }
        scanFlight(meshCache, minTX, maxTX, minTZ, maxTZ, cx, cz);
        scanHorizon(meshCache, minTX, maxTX, minTZ, maxTZ, cx, cz);
        retireOutOfRange(minTX, maxTX, minTZ, maxTZ);

        // Publish surface changes to the GPU gradually; do not iterate every
        // saved chunk or upload the whole LOD mesh when one surface changes.
        // Leave bursts queued for the next frame. Both sources always make progress.
        long changesStart = System.nanoTime();
        int halo = lightingSettings.halo();
        for (int i = 0; i < 2048; i++) {
            if (i > 0 && (i & 31) == 0 && (exhausted() || System.nanoTime() - changesStart >= 600_000L)) break;
            Long changed = ExtendedVoxelStore.pollChanged();
            if (changed == null) break;
            int x = (int)(changed >> 32), z = (int)(long)changed;
            for (int nz = Math.floorDiv(z - halo, TILE); nz <= Math.floorDiv(z + halo, TILE); nz++)
                for (int nx = Math.floorDiv(x - halo, TILE); nx <= Math.floorDiv(x + halo, TILE); nx++)
                    if (nx >= minTX && nx <= maxTX && nz >= minTZ && nz <= maxTZ && !outsideHorizon(nx,nz,cx,cz))
                        markDirty(ExtendedVoxelStore.pack(nx, nz));
        }
        for (int i = 0; i < 256; i++) {
            if (i > 0 && (i & 15) == 0 && (exhausted() || System.nanoTime() - changesStart >= 800_000L)) break;
            Long key = ExtendedTerrainPreview.pollChanged();
            if (key == null) break;
            int x = (int)(key >> 32), z = (int)(long)key;
            if (x >= minTX && x <= maxTX && z >= minTZ && z <= maxTZ && !outsideHorizon(x,z,cx,cz)) {
                REFRESHED_PREVIEWS.add(key.longValue());
                markDirty(key);
            }
        }
        try {
            try {
                finishMeshes(minTX, maxTX, minTZ, maxTZ, cx, cz);
            } finally {
                if (geometryArena != null) geometryArena.submitUploads();
            }
            ensureIndices();
            // Pick the nearest visible dirty tile. Random HashSet iteration
            // caused important close LOD chunks to appear after far-off ones.
            var view = mc.gameRenderer.mainCamera().forwardVector();
            // Do not re-sort thousands of dirty tiles for every one-chunk
            // movement or tiny mouse turn. Rebuild in bounded slices.
            boolean reorient = queueX == Integer.MIN_VALUE
                    || Math.abs(queueX - cx) >= 4 || Math.abs(queueZ - cz) >= 4
                    || Math.abs(queueLookX - view.x()) > .30f
                    || Math.abs(queueLookZ - view.z()) > .30f;
            if (reorient && reprioritizeCursor >= reprioritize.size()) {
                queueX = cx; queueZ = cz;
                queueLookX = view.x(); queueLookZ = view.z();
                queued.clear();
                candidates.clear();
                reductions.clear();
                reprioritize.clear();
                reprioritize.addAll(DIRTY);
                reprioritizeCursor = 0;
            }
            long priorityStart = System.nanoTime();
            for (int scanned = 0;
                    reprioritizeCursor < reprioritize.size() && scanned < 128;
                    scanned++) {
                if (scanned > 0 && (exhausted() || System.nanoTime() - priorityStart >= 600_000L))
                    break;
                enqueue(reprioritize.getLong(reprioritizeCursor++));
            }
            if (reprioritizeCursor >= reprioritize.size()) {
                reprioritize.clear();
                reprioritizeCursor = 0;
            }
            long meshDeadline = System.nanoTime() + FRAME_MESH_BUDGET_NS;
            int freshJobs = 0;
            for (int rebuilt = 0; rebuilt < JOBS_PER_FRAME && pending.size() < MAX_PENDING; ) {
                // Stale candidates after a camera move also consume the budget.
                if ((rebuilt > 0 && exhausted()) || System.nanoTime() >= meshDeadline) break;
                var candidate = pollCandidate();
                if (candidate == null) break;
                long key = candidate.key();
                queued.remove(key);
                if (!DIRTY.contains(key) || pending.containsKey(key)) continue;
                int tx = (int)(key >> 32), tz = (int)key;
                if (outsideHorizon(tx, tz, cx, cz) || insideHandoff(tx, tz, cx, cz)) continue;
                // Preserve the old two-new-mesh-per-frame budget while allowing
                // up to twelve already-saved LOD tiles to be restored promptly.
                boolean cached = candidate.cached();
                if (!cached && freshJobs >= 2) {
                    enqueue(key);
                    break;
                }
                if (!scheduleTile(tx, tz, cx, cz, meshDeadline)) {
                    enqueue(key);
                    break;
                }
                DIRTY.remove(key);
                rebuilt++;
                if (!cached) freshJobs++;
            }
        } catch (RuntimeException | LinkageError problem) {
            System.err.println("[SofronPack] Extended World GPU preparation failed: "
                    + problem.getMessage());
            close();
            failed = true;
        }
    }

    private static void beginHorizonScan(int cx, int cz, boolean force) {
        horizonScanning = true;
        horizonForce = force;
        horizonCursor = 0;
        // Each spiral ring completes a square. Keep the extra border ring
        // for cameras between tile centres, and freeze this scan's extent.
        int side = 2 * (meshRadius / TILE + 1) + 1;
        horizonLimit = Math.min(HORIZON_ORDER.length, side * side);
        horizonAnchorTX = Math.floorDiv(cx, TILE);
        horizonAnchorTZ = Math.floorDiv(cz, TILE);
    }

    private static void scanHorizon(Path meshCache, int minTX, int maxTX,
                                    int minTZ, int maxTZ, int cx, int cz) {
        if (!horizonScanning) return;
        long start = System.nanoTime();
        for (int scanned = 0; horizonCursor < horizonLimit
                && scanned < HORIZON_TILES_PER_FRAME; scanned++) {
            if (scanned > 0 && (exhausted() || System.nanoTime() - start >= HORIZON_SCAN_TIME_NS))
                break;
            long offset = HORIZON_ORDER[horizonCursor++];
            int tx = horizonAnchorTX + (int)(offset >> 32);
            int tz = horizonAnchorTZ + (int)offset;
            if (tx < minTX || tx > maxTX || tz < minTZ || tz > maxTZ
                    || outsideHorizon(tx, tz, cx, cz)
                    || insideHandoff(tx, tz, cx, cz)) continue;
            long key = ExtendedVoxelStore.pack(tx, tz);
            inspectTile(meshCache, tx, tz, key, cx, cz, horizonForce);
        }
        if (horizonCursor >= horizonLimit) horizonScanning = false;
    }

    private static void scanFlight(Path meshCache, int minX, int maxX, int minZ, int maxZ, int cx, int cz) {
        if (flight.size() == 0) return;
        long start = System.nanoTime();
        for (int i=0; i<HORIZON_TILES_PER_FRAME && flight.size()>0; i++) {
            if (i>0 && (exhausted() || System.nanoTime()-start >= HORIZON_SCAN_TIME_NS)) break;
            long key = flight.poll();
            int tx = (int)(key >> 32), tz = (int)key;
            // Evaluate against the latest camera, including a mid-queue reversal.
            if (tx < minX || tx > maxX || tz < minZ || tz > maxZ || outsideHorizon(tx,tz,cx,cz)) {
                GpuTile tile = removeTile(key);
                if (tile != null) { visibilityValid = false; tile.close(); }
                DIRTY.remove(key);
                REFRESHED_PREVIEWS.remove(key);
            } else if (!insideHandoff(tx,tz,cx,cz)) {
                inspectTile(meshCache, tx, tz, key, cx, cz, false);
            }
        }
    }

    private static void inspectTile(Path meshCache, int tx, int tz, long key, int cx, int cz, boolean force) {
        GpuTile current = MESHES.get(key);
        long detail = detailAt(tx, tz, cx, cz);
        // Movement scans are not content edits. A pending result already checks
        // the current detail on completion. Actual edits still call markDirty.
        if (!pending.isEmpty() && pending.containsKey(key)) return;
        if ((current == null || force || current.detail() != detail || DIRTY.contains(key))
                && (hasChunkData(tx, tz)
                    || ExtendedLodMeshCache.hasSaved(meshCache, tx, tz, detail))) {
            markDirty(key);
        }
    }

    private static void retireOutOfRange(int minTX, int maxTX, int minTZ, int maxTZ) {
        long start = System.nanoTime();
        for (int retired = 0; retired < 128; retired++) {
            if (retired > 0 && (exhausted() || System.nanoTime() - start >= 600_000L)) break;
            if (!expiredMeshes.isEmpty()) {
                long key = expiredMeshes.removeLong(expiredMeshes.size() - 1);
                int tx = (int)(key >> 32), tz = (int)key;
                if (tx < minTX || tx > maxTX || tz < minTZ || tz > maxTZ || outsideHorizon(tx,tz,centerX,centerZ)) {
                    GpuTile tile = removeTile(key);
                    if (tile != null) { visibilityValid=false; tile.close(); }
                }
            } else if (!expiredDirty.isEmpty()) {
                long key = expiredDirty.removeLong(expiredDirty.size() - 1);
                int tx = (int)(key >> 32), tz = (int)key;
                if (tx < minTX || tx > maxTX || tz < minTZ || tz > maxTZ || outsideHorizon(tx,tz,centerX,centerZ)) {
                    DIRTY.remove(key);
                    REFRESHED_PREVIEWS.remove(key);
                }
            } else {
                break;
            }
        }
    }

    private static void collectVisible(CameraTransform camera,float horizon,int anchorX,int anchorZ) {
        visibilityValid=false;
        lastClip.set(clipFromWorld);
        lastX=camera.x; lastY=camera.y; lastZ=camera.z;
        lastHorizon=horizon; lastStart=handoffStart;
        java.util.Arrays.fill(bands,null);
        int previous=used;
        used=0;
        frustum.set(clipFromWorld,false);
        for (int i=0; i<spatial.size(); i++) {
            var cell=spatial.cell(i);
            int mask=cell.candidates(frustum,camera.x,camera.y,camera.z);
            for (; mask!=0; mask &= mask-1) {
                int slot=Integer.numberOfTrailingZeros(mask);
                int tx=cell.x+(slot&3), tz=cell.z+(slot>>2);
                float x = (float)((long)tx * TILE * 16 - camera.x), z = (float)((long)tz * TILE * 16 - camera.z);
                GpuTile tile = cell.tile(slot);
                float low = (float)(tile.bounds.low() - camera.y) - 0.03125f;
                float high = (float)(tile.bounds.high() - camera.y) + 0.03125f;
                if (!frustum.testAab(x, low, z, x + TILE * 16, high, z + TILE * 16)) continue;
                float nearestX = Math.max(0f, Math.max(x, -x - TILE * 16));
                float nearestZ = Math.max(0f, Math.max(z, -z - TILE * 16));
                if (nearestX * nearestX + nearestZ * nearestZ >= horizon * horizon) continue;
                float farthestX = Math.max(Math.abs(x), Math.abs(x + TILE * 16));
                float farthestZ = Math.max(Math.abs(z), Math.abs(z + TILE * 16));
                if (farthestX * farthestX + farthestZ * farthestZ <= handoffStart * handoffStart * 256f) continue;
                if (tile.quads == 0) continue;
                int band=Math.min(bands.length-1,(int)(Math.max(nearestX,nearestZ)/(TILE*16)));
                if (used==pool.size()) pool.add(new Visible());
                Visible node=pool.get(used++);
                node.tile=tile;
                node.vertexOffset = LodTileOffset.encode(tx, tz, anchorX, anchorZ);
                node.next=bands[band];
                bands[band]=node;
            }
        }
        for (int i=used;i<previous;i++) pool.get(i).tile=null;
        if (indirect != null) {
            indirect.reset(used);
            for (int i=0;i<bands.length;i++) {
                if ((i & 7) == 0) indirect.nextBand();
                for (Visible node=bands[i]; node!=null; node=node.next)
                    indirect.add(node.tile.vertices,node.tile.quads,node.vertexOffset);
            }
            indirect.finish();
        }
        visibilityValid=true;
    }

    /**
     * No mesh builds, command submissions or persistent GPU allocations here.
     * Indirect parameters are written to the current submission's transient storage.
     */
    public static void render(RenderPass pass, ChunkRenderMatrices matrices,
                              TerrainRenderPass terrainPass, CameraTransform camera, GpuSampler terrainSampler) {
        if (terrainPass != DefaultTerrainRenderPasses.CUTOUT || pass == null
                || failed || MESHES.isEmpty() || quadIndices == null || !projectionReady) return;
        try {
            pass.setPipeline(RenderSystem.getCompiledPipeline(ExtendedVoxelPipeline.TERRAIN, pass.activeSubpass()));
            RenderSystem.bindDefaultUniforms(pass);
            if (projectionAlignment!=0) {
                // Vulkan staging slices are valid for one submission only.
                var memory=device.createCommandEncoder().transientMemory();
                try (var mapped=memory.allocateStaging(64,projectionAlignment,GpuBuffer.USAGE_UNIFORM)) {
                    mapped.data().put(0,PROJECTION_STAGING,0,64);
                    pass.setUniform("Projection",mapped.slice());
                }
            } else {
                pass.setUniform("Projection",longProjection.slice());
            }
            pass.setUniform("Sampler0", terrainPass.getAtlas(), terrainSampler);
            pass.setUniform("Sampler2", Minecraft.getInstance().gameRenderer.lightmap(),
                    RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.setIndexBuffer(quadIndices, IndexType.INT);
            float horizon = WorldVisibility.blocks();
            Vector4f fade=new Vector4f(handoffStart*16f,handoffEnd*16f,1f,1f);
            farProjection.mul(matrices.modelView(), clipFromWorld);
            // Cancel large world coordinates in double precision before converting
            // to float. All visible tiles share one transform and one binding.
            int anchorX = LodTileOffset.anchor(camera.x);
            int anchorZ = LodTileOffset.anchor(camera.z);
            if (!visibilityValid || camera.x!=lastX || camera.y!=lastY || camera.z!=lastZ
                    || horizon!=lastHorizon || handoffStart!=lastStart || !clipFromWorld.equals(lastClip))
                collectVisible(camera,horizon,anchorX,anchorZ);
            lastDrawCalls=0;
            if (used == 0) return;
            var offset = new Vector3f((float)(anchorX * 64.0 - camera.x), (float)-camera.y,
                    (float)(anchorZ * 64.0 - camera.z));
            var transform = RenderSystem.getDynamicUniforms().writeTransform(
                    new Matrix4f(matrices.modelView()), fade, offset, identityTexture);
            pass.setUniform("DynamicTransforms", transform);
            GpuBufferSlice commands = null;
            if (indirect != null && indirect.worthwhile()) {
                try {
                    commands = indirect.upload(device.createCommandEncoder().transientMemory());
                } catch (RuntimeException | LinkageError unavailable) {
                    indirect = null;
                    System.err.println("[SofronPack] Using direct LOD draws: " + unavailable);
                }
            }
            if (commands != null) {
                try {
                    indirect.draw(pass,commands);
                    lastDrawCalls=indirect.calls();
                    if (!loggedBatch) {
                        loggedBatch=true;
                        System.out.println("[SofronPack] Vulkan LOD multi-draw active");
                    }
                } catch (RuntimeException | LinkageError unavailable) {
                    // The pass may already contain part of this batch. Rebind
                    // each original slice for the fallback, including this frame.
                    indirect=null;
                    commands=null;
                    System.err.println("[SofronPack] Direct LOD fallback: " + unavailable);
                }
            }
            if (commands == null) {
                for (Visible head:bands) for (Visible node=head;node!=null;node=node.next) {
                    GpuTile tile=node.tile;
                    pass.setVertexBuffer(0, tile.vertices);
                    pass.drawIndexed(6, tile.quads, 0, node.vertexOffset, 0);
                }
                lastDrawCalls=used;
            }
            if (!loggedFirstDraw) {
                loggedFirstDraw = true;
                System.out.println("[SofronPack] Textured Extended World GPU draw issued: "
                        + used + " tiles");
            }
        } catch (RuntimeException | LinkageError problem) {
            // Defer freeing GPU buffers until the beginning of the next frame.
            failed = true;
            System.err.println("[SofronPack] Extended World draw disabled: "
                    + problem.getMessage());
        }
    }

    /**
     * Vanilla projection clips terrain at the ordinary view radius. A separate
     * 128-chunk LOD projection extends that far plane without altering near
     * terrain, camera FOV, chunk simulation or game options.
     */
    public static void updateProjection(Matrix4f terrainProjection) {
        if (device == null || MESHES.isEmpty() || failed || !ExtendedWorldConfig.get().enabled) return;
        Matrix4f projection = clipFromWorld.set(terrainProjection);
        // Leave the overlapping native geometry in front in the shared depth buffer.
        float near = 0.025f, far = FAR * 16f + 512f;
        boolean reversed = DepthStencilState.DEFAULT.depthTest()
                .equals(CompareOp.GREATER_THAN_OR_EQUAL);
        if (reversed) {
            float tmp = near; near = far; far = tmp;
        }
        boolean zeroToOne = device.getDeviceInfo().isZZeroToOne();
        // Keep the X, Y and W clip coordinates from the actual terrain pass, including
        // view bobbing, camera tilt and portal effects. Only replace the depth row.
        float scale = (zeroToOne ? far : far + near) / (far - near);
        float offset = (zeroToOne ? far : far + far) * near / (near - far);
        projection.m02(scale * projection.m03()).m12(scale * projection.m13())
                .m22(scale * projection.m23()).m32(scale * projection.m33() + offset);
        if (projectionReady && projection.equals(farProjection)) return;
        farProjection.set(projection);
        PROJECTION_STAGING.clear();
        projection.get(0, PROJECTION_STAGING);
        PROJECTION_STAGING.position(0);
        PROJECTION_STAGING.limit(64);
        projectionReady=true;
        if (projectionAlignment!=0) return;
        if (longProjection == null) {
            longProjection = device.createBuffer(() -> "SofronPack LOD projection",
                    GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, 64);
        }
        var encoder = device.createCommandEncoder();
        encoder.writeToBuffer(longProjection.slice(), PROJECTION_STAGING);
        encoder.submit();
    }

    // Conservative tile bounds for any camera position inside its current chunk.
    // Prefetch one extra ring so a change of height never waits for a new X/Z.
    private static boolean insideHandoff(int tx, int tz, int cx, int cz) {
        int left = tx * TILE - cx, top = tz * TILE - cz;
        int maxX = Math.max(Math.abs(left - 1), Math.abs(left + TILE));
        int maxZ = Math.max(Math.abs(top - 1), Math.abs(top + TILE));
        int start = Math.max(0, (int)handoffStart - TILE);
        return maxX * maxX + maxZ * maxZ < start * start;
    }

    private static void markDirty(long key) {
        DIRTY.add(key);
        enqueue(key);
    }

    private static void enqueue(long key) {
        if (queueX == Integer.MIN_VALUE || queued.contains(key) || pending.containsKey(key)) return;
        int tx = (int)(key >> 32), tz = (int)key;
        if (outsideHorizon(tx, tz, centerX, centerZ)) return;
        GpuTile current = MESHES.get(key);
        long detail = detailAt(tx, tz, centerX, centerZ);
        boolean reduction = current != null && ExtendedLodLevels.requiresCoarsening(
                current.detail(), detail);
        // New geometry and upgrades are view-prioritised. Downgrades must
        // also run behind the player or old 1x1 GPU meshes never get reduced.
        if (!reduction && !isInView(tx, tz, queueX * 16d + 8,
                queueZ * 16d + 8, queueLookX, queueLookZ)) return;
        int dx = tx * TILE + TILE / 2 - queueX, dz = tz * TILE + TILE / 2 - queueZ;
        int band = pl.sofron.extended.ExtendedLodStages.indexForRadius(Math.max(Math.abs(dx), Math.abs(dz)));
        int pass = band * 2 + (current != null ? 1 : 0);
        boolean cached = ExtendedLodMeshCache.hasSaved(
                ExtendedVoxelStore.meshCacheDirectory(), tx, tz, detail);
        queued.add(key);
        Candidate candidate = new Candidate(key, pass, (long)dx * dx + (long)dz * dz, cached);
        if (reduction) reductions.add(candidate);
        else candidates.add(candidate);
    }

    private static Candidate pollCandidate() {
        // Reserve every other submitted mesh job for distance reductions.
        // This is independent of which direction the player looks, so a
        // continuous flow of newly generated tiles cannot starve downgrades.
        Candidate next = !reductions.isEmpty() && (candidates.isEmpty() || scheduleReductionNext)
                ? reductions.poll() : candidates.poll();
        if (next == null) next = reductions.poll();
        if (next != null) scheduleReductionNext = !scheduleReductionNext;
        return next;
    }

    private static long detailAt(int tx, int tz, int cx, int cz) {
        int x0 = tx * TILE - cx, z0 = tz * TILE - cz;
        int x1 = x0 + TILE - 1, z1 = z0 + TILE - 1;
        int nearest = Math.max(0, Math.max(Math.max(x0, -x1), Math.max(z0, -z1)));
        int farthest = Math.max(Math.max(-x0, x1), Math.max(-z0, z1));
        int ringAtEdge = ExtendedLodLevels.ringFor(farthest);
        if (ringAtEdge == ExtendedLodLevels.ringFor(nearest))
            return 0x55555555L * ringAtEdge; // Sixteen identical two-bit levels.
        long levels = 0;
        for (int z = 0; z < TILE; z++) for (int x = 0; x < TILE; x++) {
            int ring = ExtendedLodLevels.ringForChunk(
                    tx * TILE + x, tz * TILE + z, cx, cz);
            levels |= (long)ring << (2 * (z * TILE + x));
        }
        return levels;
    }

    /**
     * Two bits per chunk already cover all four LOD rings (0..3).
     * Keep incomplete previews >=4x4 nearby, and >=8x8 in the farthest
     * ring, without changing persistent generated chunk resolution.
     */
    private static long previewDetailAt(int tx, int tz, int cx, int cz) {
        long result = 0;
        for (int z = 0; z < TILE; z++) for (int x = 0; x < TILE; x++) {
            int level = ExtendedLodLevels.ringForChunk(
                    tx * TILE + x, tz * TILE + z, cx, cz);
            result |= (long)Math.max(2, level) << (2 * (z * TILE + x));
        }
        return result;
    }

    // Render thread only. Workers receive their own predictions array.
    private static final ExtendedTerrainPreview.Tile[] previewScratch=new ExtendedTerrainPreview.Tile[9];

    private static boolean scheduleTile(int tx, int tz, int cx, int cz, long deadline) {
        long key = ExtendedVoxelStore.pack(tx, tz);
        long detail = detailAt(tx, tz, cx, cz);
        boolean preview = !MESHES.containsKey(key);
        // On first re-entry, display the saved preview immediately. After it
        // reaches the GPU, refresh it using any newly sampled live preview.
        // Existing on-screen tiles still update directly as before.
        boolean refreshedPreview = REFRESHED_PREVIEWS.contains(key) && !preview;

        Path meshCache = ExtendedVoxelStore.meshCacheDirectory();

        var chunks = new ExtendedVoxelStore.VoxelChunk[(TILE + 2) * (TILE + 2)];
        // The old code left this array at all zeros, so fully generated
        // chunks ALWAYS rendered at 1x1 independent of camera distance.
        // Populate every source chunk (including 1-chunk borders), so
        // mixed-resolution seams can query the true neighbour resolution.
        int[] levels = new int[chunks.length];
        var predictions = new ExtendedTerrainPreview.Tile[chunks.length];
        int previewMask=0;
        int real = 0;
        int i = 0;
        for (int z = -1; z <= TILE; z++) for (int x = -1; x <= TILE; x++) {
            int chunkX = tx * TILE + x, chunkZ = tz * TILE + z;
            levels[i] = ExtendedLodLevels.ringForChunk(chunkX, chunkZ, cx, cz);
            chunks[i] = ExtendedVoxelStore.get(chunkX, chunkZ);
            if (chunks[i] == null) {
                // All 16 chunks of a preview share a tile. Cache misses too.
                int column=x<0 ? 0 : x<TILE ? 1 : 2;
                int row=z<0 ? 0 : z<TILE ? 1 : 2;
                int bit=1<<(row*3+column);
                if ((previewMask & bit)==0) {
                    previewMask|=bit;
                    previewScratch[row*3+column]=ExtendedTerrainPreview.get(chunkX,chunkZ);
                }
                predictions[i]=previewScratch[row*3+column];
            }
            else if (x >= 0 && z >= 0 && x < TILE && z < TILE) real++;
            i++;
        }
        java.util.Arrays.fill(previewScratch,null);
        var settings=lightingSettings;
        int halo=settings.halo();
        var lightingChunks = halo==1?chunks:new ExtendedVoxelStore.VoxelChunk[(TILE+2*halo)*(TILE+2*halo)];
        if(halo!=1){
            int at=0;
            for(int zz=-halo;zz<TILE+halo;zz++)for(int xx=-halo;xx<TILE+halo;xx++)
                lightingChunks[at++]=xx>=-1 && xx<=TILE && zz>=-1 && zz<=TILE
                        ? chunks[(zz+1)*(TILE+2)+xx+1]
                        : ExtendedVoxelStore.get(tx*TILE+xx,tz*TILE+zz);
        }
        var materials = ATLAS.snapshot(lightingChunks, Math.min(deadline, workDeadline));
        if (materials == null) return false;
        if (refreshedPreview) REFRESHED_PREVIEWS.remove(key);
        var surface = surfaces;
        var volume = volumes;
        var lights = lightBuilder;
        boolean firstSurface = preview && real > 0;
        // Look up the final detail first, even if the fallback is a coarse surface.
        // The first terrain preview is intentionally 4x4 near the camera,
        // but 8x8 beyond 96 chunks: even a transient preview must respect
        // the very coarse farthest display ring.
        long resolution = firstSurface || real == 0 ? previewDetailAt(tx, tz, cx, cz) : detail;
        int captured = real;
        long savedDetail = detail;
        var task = CompletableFuture.supplyAsync(() -> {
            // Intermediate tiles change as each of their 16 chunks is captured.
            // Keep these meshes on the GPU; persist only fully captured tiles.
            boolean cacheable = meshCache != null && captured == TILE * TILE;
            // A fully captured tile uses no transient samples. Its fingerprint
            // already covers real edits, so a preview refresh need not rewrite it.
            // A first surface is never saved. Do not hash the entire halo on a known miss.
            boolean restore = (cacheable && ExtendedLodMeshCache.indexGeneration(meshCache) == Long.MIN_VALUE)
                    || ((cacheable || !refreshedPreview)
                        && ExtendedLodMeshCache.hasSaved(meshCache, tx, tz, savedDetail));
            byte[] fingerprint = (cacheable && !firstSurface) || restore ? ExtendedLodMeshFingerprint.of(lightingChunks, materials,settings) : null;
            if (restore) {
                var restored = ExtendedLodMeshCache.load(meshCache, tx, tz, savedDetail, fingerprint);
                if (restored != null) {
                    if (!loggedFirstDiskRestore) {
                        loggedFirstDiskRestore = true;
                        System.out.println("[SofronPack] Persistent LOD: restored packed mesh from world save");
                    }
                    return restored;
                }
            }
            ExtendedVoxelMesher.Mesh result;
            ByteBuffer extra=null;
            if (firstSurface || captured == 0) {
                result = surface.build(resolution, chunks, materials, tx, tz, predictions);
            } else {
                // Any finished chunk can refine independently of the other 15 in its tile.
                result = volume.build(chunks, levels, materials);
                if (captured < TILE * TILE) {
                    var remaining=surface.buildMissing(resolution,chunks,materials,tx,tz,predictions);
                    if (remaining.quads()!=0) extra=remaining.vertices();
                }
            }
            // Save *the display geometry* as well as its 1x1 source snapshot:
            // all four LOD bands (including mixed-resolution boundaries) can
            // be replayed directly at the next launch without re-meshing.
            var lighting=lights.build(lightingChunks,materials,settings,tx,tz);
            ByteBuffer packed = extra==null ? ExtendedPackedQuads.pack(result.vertices(),lighting)
                    : ExtendedPackedQuads.packParts(result.vertices(),extra,lighting);
            var ready = new ExtendedLodMeshCache.Packed(packed, packed.remaining()/ExtendedPackedQuads.QUAD_BYTES);
            // Render the finished tile immediately; compress and write its
            // persistent cache on a separate bounded low-priority I/O worker.
            if (cacheable && !firstSurface) ExtendedLodMeshCache.saveDeferred(meshCache, tx, tz, savedDetail, fingerprint, ready);
            if (cacheable && !firstSurface && !loggedFirstDiskSave) {
                loggedFirstDiskSave = true;
                System.out.println("[SofronPack] Persistent LOD: queued compressed mesh save");
            }
            return ready;
        }, WORKER);
        // Keep the actual per-chunk detail map even for completely generated
        // tiles. The previous -2 sentinel permanently locked them at 1x1.
        pending.put(key, new Pending(detail, task, firstSurface));
        return true;
    }

    private static void finishMeshes(int minX, int maxX, int minZ, int maxZ, int cx, int cz) {
        if (pending.isEmpty()) return;
        var jobs = pending.long2ObjectEntrySet().fastIterator();
        int uploaded = 0, transferredBytes = 0;
        int uploadLimit = pressure ? 256 * 1024 : flying ? 512 * 1024 : GPU_BYTES_PER_FRAME;
        long startUpload = System.nanoTime();
        while (jobs.hasNext() && uploaded < GPU_UPLOADS_PER_FRAME) {
            if (uploaded > 0 && (exhausted() || System.nanoTime() - startUpload >= GPU_UPLOAD_TIME_BUDGET_NS))
                break; // GPU work is amortized over frames, never discarded.
            var entry = jobs.next();
            var job = entry.getValue();
            long key = entry.getLongKey();
            int tx = (int)(key >> 32), tz = (int)key;
            if (tx < minX || tx > maxX || tz < minZ || tz > maxZ || outsideHorizon(tx,tz,cx,cz)) {
                job.result.cancel(false);
                jobs.remove();
                if (stagedRegion != null && stagedKey == key) discardStagedUpload();
                continue;
            }
            // A partial upload must finish even if the frame budget increases.
            if (stagedRegion != null && stagedKey != key) continue;
            if (!job.result.isDone()) continue;
            var mesh = job.result.join();
            int bytes = mesh.vertices().remaining();
            ExtendedGpuGeometryArena.Region completed = null;
            if (bytes > uploadLimit || (stagedRegion != null && stagedKey == key)) {
                int budget = uploadLimit - transferredBytes;
                if (budget == 0) break;
                if (stagedRegion == null) {
                    if (geometryArena == null) geometryArena = new ExtendedGpuGeometryArena(device);
                    stagedRegion = geometryArena.allocate(bytes);
                    stagedKey = key;
                    stagedBytes = 0;
                }
                int count = Math.min(budget, bytes - stagedBytes);
                var part = mesh.vertices().slice(mesh.vertices().position() + stagedBytes, count);
                stagedRegion.upload(stagedBytes, part);
                transferredBytes += count;
                stagedBytes += count;
                if (stagedBytes < bytes) break;
                completed = stagedRegion;
                stagedRegion = null;
            } else {
                if (bytes > uploadLimit - transferredBytes) continue;
                transferredBytes += bytes;
            }
            jobs.remove();
            if (DIRTY.contains(key)) enqueue(key);
            uploaded++;
            if (mesh.quads() == 0) {
                visibilityValid=false;
                GpuTile previous = removeTile(key);
                if (previous != null) previous.close();
                if (!DIRTY.contains(key)) REFRESHED_PREVIEWS.remove(key);
                continue;
            }
            // Already packed on the worker, or loaded from the world folder.
            // No 3D meshing or compression on the render/GPU upload thread.
            ByteBuffer packed = mesh.vertices();
            if (geometryArena == null) geometryArena = new ExtendedGpuGeometryArena(device);
            visibilityValid=false;
            GpuTile previous = MESHES.get(key);
            ExtendedGpuGeometryArena.Region region;
            if (completed != null) {
                if (previous != null) previous.close();
                region = completed;
            } else if (previous != null && previous.region != null && previous.region.size() >= packed.remaining()
                    && previous.region.size() <= (long)packed.remaining() * 5 / 4) {
                // Reuse similarly sized regions to avoid needless GPU churn.
                region = previous.region;
            } else {
                // Also retire OVERSIZED regions when moving to a coarser mip:
                // otherwise the geometry shrinks visually but stays at 1x1
                // allocation size forever. Release BEFORE allocating again
                // to prevent a temporary double-VRAM spike.
                if (previous != null) {
                    removeTile(key);
                    previous.close();
                }
                region = geometryArena.allocate(packed.remaining());
            }
            // Keep the original buffer view stable until deferred cache I/O
            // finishes, even if the GPU backend consumes the upload view.
            if (completed == null) region.upload(0, packed.duplicate());
            publishTile(key, new GpuTile(region, region.slice(packed.remaining()), mesh.quads(), job.detail, mesh.bounds()));
            if (mesh.fromDisk()) {
                // Restore the previously visible terrain first; then, if a
                // transient terrain preview has changed, reconcile it without
                // leaving a gap during the startup frame.
                if (REFRESHED_PREVIEWS.contains(key)) markDirty(key);
            } else if (!DIRTY.contains(key)) {
                REFRESHED_PREVIEWS.remove(key);
            }
            if (job.detail != detailAt(tx, tz, cx, cz)) markDirty(key);
            // Equal sampling resolution does not mean the surface includes caves and overhangs.
            else if (job.firstSurface && !mesh.fromDisk()) markDirty(key);
            if (!loggedFirstUpload) {
                loggedFirstUpload = true;
                System.out.println("[SofronPack] Textured Extended World LOD GPU tile uploaded: "
                        + mesh.quads() + " square block faces");
            }
        }
    }

    private static void ensureIndices() {
        if (quadIndices != null) return;
        ByteBuffer buffer = ByteBuffer.allocateDirect(6 * Integer.BYTES)
                .order(ByteOrder.nativeOrder());
        buffer.putInt(0).putInt(1).putInt(2)
                .putInt(2).putInt(3).putInt(0);
        buffer.flip();
        quadIndices = device.createBuffer(() -> "SofronPack distant-world quad indices",
                GpuBuffer.USAGE_INDEX | GpuBuffer.USAGE_COPY_DST, buffer);
    }

    private static boolean outsideHorizon(int tx, int tz, int cx, int cz) {
        int dx = Math.max(0, Math.abs(tx * TILE + TILE / 2 - cx) - TILE / 2 - 1);
        int dz = Math.max(0, Math.abs(tz * TILE + TILE / 2 - cz) - TILE / 2 - 1);
        return (long)dx * dx + (long)dz * dz > meshRadius * meshRadius;
    }

    private static boolean hasChunkData(int tx, int tz) {
        if (ExtendedTerrainPreview.get(tx * TILE, tz * TILE) != null) return true;
        for (int dz = 0; dz < TILE; dz++) {
            for (int dx = 0; dx < TILE; dx++) {
                if (ExtendedVoxelStore.has(tx * TILE + dx, tz * TILE + dz)) return true;
            }
        }
        return false;
    }

    private static boolean isInView(int tx, int tz, double px, double pz,
                                    float lookX, float lookZ) {
        double dx = (long) tx * TILE * 16 + TILE * 8 - px;
        double dz = (long) tz * TILE * 16 + TILE * 8 - pz;
        double length = Math.sqrt(dx * dx + dz * dz);
        // Keep tiles behind the player at very close range and a generous
        // horizontal field of view to avoid corner pop-in on ultrawide screens.
        return length < 128 || (dx * lookX + dz * lookZ) >= -length * .2;
    }

    private static void discardStagedUpload() {
        if (stagedRegion != null) {
            stagedRegion.close();
            stagedRegion = null;
        }
    }

    private static void clearMeshes() {
        discardStagedUpload();
        for (Pending job : pending.values()) job.result.cancel(false);
        pending.clear();
        surfaces = new ExtendedSurfaceMesh(true);
        volumes = new ExtendedVolumeMesh(true);
        lightBuilder = new pl.sofron.extended.LodRgbLighting.Builder(volumes);
        for (GpuTile tile : MESHES.values()) tile.close();
        MESHES.clear();
        spatial.clear();
        visibilityValid=false;
        pool.clear(); used=0;
        lastDrawCalls=0;
        if (indirect!=null) indirect.reset(0);
        java.util.Arrays.fill(bands,null);
        if (geometryArena != null) geometryArena.close();
        geometryArena = null;
        DIRTY.clear();
        REFRESHED_PREVIEWS.clear();
        candidates.clear();
        reductions.clear();
        scheduleReductionNext = false;
        queued.clear();
        reprioritize.clear();
        reprioritizeCursor = 0;
        expiredMeshes.clear();
        expiredDirty.clear();
        flight.clear();
        travel.reset();
        horizonScanning = horizonForce = false;
        horizonCursor = 0;
        queueX = Integer.MIN_VALUE;
    }

    /** Release all device resources from the render thread. */
    public static void close() {
        clearMeshes();
        indirect=null;
        loggedBatch=false;
        ATLAS.clear();
        ExtendedVoxelMesher.clearCachedChunks();
        if (quadIndices != null) quadIndices.close();
        if (longProjection != null) longProjection.close();
        quadIndices = null;
        longProjection = null;
        projectionAlignment=0;
        projectionReady=false;
        device = null;
        lastMeshIndexGeneration = Long.MIN_VALUE;
        worldGeneration = Long.MIN_VALUE;
        centerX = centerZ = Integer.MIN_VALUE;
        lastRenderDistance = 0;
        loggedFirstUpload = loggedFirstDraw = loggedFirstDiskRestore = loggedFirstDiskSave = false;
    }
}

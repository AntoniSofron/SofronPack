package pl.sofron.light.runtime;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import pl.sofron.light.config.LightConfig;
import pl.sofron.light.engine.BlockLightRules;
import pl.sofron.light.engine.LightSource;
import pl.sofron.light.render.gpu.SodiumRenderPassCoordinator;

public final class LightDiagnostics {
    private final Path report;
    private int ticks;
    private static final java.util.concurrent.ExecutorService WRITER =
            java.util.concurrent.Executors.newSingleThreadExecutor(job -> {
                Thread thread = new Thread(job, "SofronPack-Diagnostics");
                thread.setDaemon(true);
                thread.setPriority(Thread.MIN_PRIORITY);
                return thread;
            });
    private volatile boolean writing;
    private static final FrameWindow frames = new FrameWindow();

    public static void frame(long start, long lightsDone, long end) {
        frames.record(start, lightsDone, end);
    }
    public LightDiagnostics(Path report) { this.report=report; }
    public void tick(Minecraft client, LightTracker tracker, LightConfig cfg) {
        if (client.player == null || client.level == null) {
            frames.reset();
            ticks = 0;
            return;
        }
        if (++ticks % 200 != 0 || writing) return;
        ChunkLightIndex index = tracker.chunkIndex();
        StringBuilder b = new StringBuilder();
        b.append("SofronPack Light RGB diagnostics\n")
         .append("Updated every 200 client ticks (approximately 10 seconds).\n")
         .append("This is CPU-side state + atlas submission counters; NOT a GPU pixel readback.\n\n")
         .append("coloredLighting=").append(cfg.coloredLighting).append('\n')
         .append("dynamicLighting=").append(cfg.dynamicLighting).append('\n')
         .append("stationaryBlockLighting=").append(cfg.stationaryBlockLighting).append('\n')
         .append("activeBlockRules=").append(BlockLightRules.ruleCount()).append('\n')
         .append("ruleRevision=").append(BlockLightRules.revision()).append('\n')
         .append("indexedChunks=").append(index.indexedChunks()).append('\n')
         .append("indexedColoredSources=").append(index.indexedLights()).append('\n')
         .append("atlasChunkCells=").append(SodiumRenderPassCoordinator.diagnosticAtlasCells()).append('\n')
         .append("atlasLightReferences=").append(SodiumRenderPassCoordinator.diagnosticAtlasReferences()).append('\n')
         .append("atlasOverflowFrames=").append(SodiumRenderPassCoordinator.diagnosticAtlasFailures()).append('\n')
         .append("renderDrawBindings=").append(SodiumRenderPassCoordinator.diagnosticDrawSubmissions()).append('\n')
         .append("movingSourcesInUniform=").append(tracker.movingCount()).append('\n')
         .append("renderDistanceChunks=").append(client.options.renderDistance().get()).append('\n');
        b.append("lodVisibleTiles=").append(pl.sofron.extended.client.ExtendedWorldLodRenderer.visibleTiles()).append('\n')
         .append("lodDrawCalls=").append(pl.sofron.extended.client.ExtendedWorldLodRenderer.drawCalls()).append('\n');
        frames.appendAndRestart(b);
        var sources = index.sampleLights(12);
        writing = true;
        WRITER.execute(() -> {
            try { write(b, sources); }
            finally { writing = false; }
        });
    }

    private void write(StringBuilder b, java.util.List<LightSource> sources) {
        int samples = 0;
        b.append("\nFirst indexed sources (location, RGB, intensity, radius):\n");
        for (LightSource source : sources) {
            if (samples++ >= 12) break;
            b.append(String.format(java.util.Locale.ROOT,
                "  %.1f %.1f %.1f  rgb=(%.3f, %.3f, %.3f) power=%.2f radius=%.1f\n",
                source.x(),source.y(),source.z(),source.color().red(),source.color().green(),
                source.color().blue(),source.power(),source.radius()));
        }
        try {
            Files.createDirectories(report.getParent());
            Files.writeString(report,b,StandardCharsets.UTF_8);
        } catch (IOException ex) {
            System.err.println("[Sofron Light] Diagnostic report write failed: " + ex.getMessage());
        }
    }
}

package pl.sofron.extended.client;

import java.lang.ref.WeakReference;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;
import pl.sofron.extended.VisibilityRange;

/** One sample per fog extraction, shared by native terrain and distant meshes. */
public final class WorldVisibility {
    private static WeakReference<ClientLevel> world = new WeakReference<>(null);
    private static VisibilityRange range;
    private static long last;
    private static volatile float blocks = 2048f;
    private WorldVisibility() {}

    public static float update(ClientLevel level, BlockPos pos, double cameraY, float partialTick) {
        long now = System.nanoTime();
        if (world.get() != level) {
            world = new WeakReference<>(level);
            range = new VisibilityRange();
            last = now;
        }
        float rain = level.getRainLevel(partialTick);
        boolean snow = rain > 0 && level.getPrecipitationAt(pos) == Biome.Precipitation.SNOW;
        float target = VisibilityRange.target(level.getOverworldClockTime(), rain,
                level.getThunderLevel(partialTick), snow);
        float destination = VisibilityRange.atHeight(target, cameraY);
        float chunks = range.advance(destination, Math.clamp((now - last) * 1e-9, 0d, .25d));
        last = now;
        // Prepare ahead of a widening horizon and retain the visible band while it shrinks.
        VisibilityRange.publish(chunks, destination);
        blocks = chunks * 16;
        return blocks;
    }

    public static float blocks() { return blocks; }
}

package pl.sofron.extended.mixin;

import com.mojang.blaze3d.platform.Window;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import net.minecraft.client.gui.components.debug.DebugScreenDisplayer;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.client.gui.components.debug.DebugScreenEntry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.gui.components.debug.DebugCustomRenderer;
import net.minecraft.client.gui.components.debug.DebugFact;
import net.minecraft.client.gui.components.debug.DebugGroup;
import java.util.function.Consumer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.sofron.extended.SofronDebugHudSelection;

/**
 * Replace the entire F3 drawing operation, not the player's saved debug profile:
 * everyone gets precisely the vanilla FPS line, Creative and Spectator additionally get the
 * selected vanilla version/position/hardware information on the right.
 *
 * No TPS, debug help, charts, RAM, renderer diagnostics or additional entries.
 * Vanilla DebugScreenEntries still supply live values and the original
 * extractLines method preserves their text/background style.
 */
@Mixin(DebugScreenOverlay.class)
public abstract class SofronMinimalDebugOverlayMixin {
    @Unique private List<String> sofron$system;
    @Unique private long sofron$systemTime;
    @Unique private List<String> sofron$fps;
    @Unique private long sofron$fpsTime;

    @Unique
    private static void extractLines(GuiGraphicsExtractor graphics, List<String> lines,
                              boolean alignLeft, int scaledScreenWidth) {
        var font = Minecraft.getInstance().font;
        int y = 2;
        for (String line : lines) {
            if (!line.isEmpty()) {
                int width = font.width(line);
                int x = alignLeft ? 2 : scaledScreenWidth - width - 2;
                graphics.fill(x - 1, y - 1, x + width + 1, y + font.lineHeight - 1, 0x90505050);
                graphics.text(font, line, x, y, 0xffe0e0e0, false);
            }
            y += font.lineHeight;
        }
    }

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true, require = 1)
    private void sofron$minimalDebugOverlay(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        ci.cancel(); // Never allow the full vanilla F3 list or debug graphs to draw.

        Minecraft mc = Minecraft.getInstance();
        if (!mc.isGameLoadFinished() || !mc.debugEntries.isOverlayVisible()
                || (mc.gui.hud.isHidden() && mc.gui.screen() == null)) {
            return;
        }

        long now = System.nanoTime();
        if (sofron$fps == null || now - sofron$fpsTime >= 100_000_000L) {
            sofron$fps = List.of(sofron$fpsLine(mc));
            sofron$fpsTime = now;
        }
        List<String> left = sofron$fps;
        List<String> right = new ArrayList<>();
        if (mc.player != null && SofronDebugHudSelection.showDetails(
                mc.player.isSpectator(), mc.player.isCreative())) {
            right.addAll(sofron$readEntry(mc, DebugScreenEntries.GAME_VERSION));
            right.add("");
            right.addAll(SofronDebugHudSelection.positionOnly(
                    sofron$readEntry(mc, DebugScreenEntries.PLAYER_POSITION)));
            right.add("");
            if (sofron$system == null || now - sofron$systemTime >= 1_000_000_000L) {
                sofron$system = sofron$readEntry(mc, DebugScreenEntries.SYSTEM_SPECS);
                sofron$systemTime = now;
            }
            right.addAll(sofron$system);
        }

        graphics.nextStratum();
        Window window = mc.getWindow();
        int ordinaryScale = window.getGuiScale();
        int debugScale = mc.options.debugGuiScale().get();
        if (debugScale == -1) {
            debugScale = ordinaryScale;
        } else if (debugScale == 0) {
            debugScale = window.calculateScale(0, mc.isEnforceUnicode()) / 2;
        } else {
            debugScale = window.calculateScale(debugScale, mc.isEnforceUnicode());
        }

        graphics.pose().pushMatrix();
        try {
            int width = graphics.guiWidth(), height = graphics.guiHeight();
            if (debugScale > 0 && debugScale < ordinaryScale) {
                graphics.pose().scale((float) debugScale / ordinaryScale,
                        (float) debugScale / ordinaryScale);
                width = window.getWidth() / debugScale;
                height = window.getHeight() / debugScale;
            }
            extractLines(graphics, left, true, width);
            int rightWidth=0;
            for (String line:right) rightWidth=Math.max(rightWidth,mc.font.width(line)+6);
            float rightScale=rightWidth==0 ? 1f : Math.min(1f,width*.5f/rightWidth);
            pl.sofron.cycles.CycleHud.draw(graphics,mc,width-(int)Math.ceil(rightScale*rightWidth),height);
            if (rightScale != 1f) graphics.pose().scale(rightScale,rightScale);
            if (!right.isEmpty()) extractLines(graphics,right,false,(int)(width/rightScale));
        } finally {
            graphics.pose().popMatrix();
        }
    }

    // Sodium 0.9.4 casts the FPS entry's displayer to its extension of vanilla's
    // DebugScreenOverlay$1 when percentiles are available. Our text collector
    // isn't that displayer. Read the same live values without invoking the entry.
    @Unique
    private static String sofron$fpsLine(Minecraft mc) {
        int limit = mc.getFramerateLimitTracker().getFramerateLimit();
        var videoMode = mc.getWindow().getActiveVideoMode();
        String present = mc.windowSurface().currentConfiguration()
                .map(config -> " (" + config.presentMode().name()
                        .toLowerCase(java.util.Locale.ROOT).replace('_', ' ') + ")").orElse("");
        return mc.getFps() + " fps T: " + (limit == 260 ? "inf" : Integer.toString(limit))
                + present + " @" + (videoMode == null ? "0" : videoMode.refreshRateLabel()) + "Hz";
    }

    @Unique
    private static List<String> sofron$readEntry(Minecraft mc, ResourceKey<DebugScreenEntry> id) {
        List<String> lines = new ArrayList<>();
        DebugScreenEntry entry = BuiltInClientRegistries.DEBUG_SCREEN_ENTRY.getValue(id);
        if (entry == null) return lines;

        DebugScreenDisplayer output = new DebugScreenDisplayer() {
            @Override public void addPriorityLine(String line) {
                lines.add(line);
            }

            @Override public void addFactToGroup(DebugGroup group, String label, Consumer<DebugFact> writer) {
                DebugFact fact = new DebugFact();
                writer.accept(fact);
                lines.add(label + ": " + fact.result().getString());
            }

            @Override public void addToGroup(DebugGroup group, DebugCustomRenderer renderer) {
                // The selected text entries do not contain custom graphics.
            }

            @Override public void addToGroup(DebugGroup group, Collection<String> values) {
                lines.addAll(values);
            }

            @Override public void addToGroup(DebugGroup group, String line) {
                lines.add(line);
            }
        };
        // These three entries do not use chunk data, so no chunk loads are needed.
        entry.display(output, mc.level, null, null);
        return lines;
    }
}

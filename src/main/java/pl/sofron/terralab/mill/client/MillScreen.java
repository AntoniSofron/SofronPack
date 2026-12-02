package pl.sofron.terralab.mill.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import pl.sofron.terralab.mill.MillMenu;

public final class MillScreen extends AbstractContainerScreen<MillMenu> {
    private static final Identifier PANEL = Identifier.withDefaultNamespace("textures/gui/container/hopper.png");
    public MillScreen(MillMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 176, 133);
        inventoryLabelY = imageHeight - 94;
    }
    @Override public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        super.extractBackground(graphics, mouseX, mouseY, delta);
        int x = leftPos, y = topPos;
        graphics.blit(RenderPipelines.GUI_TEXTURED, PANEL, x, y, 0, 0, imageWidth, imageHeight, 256, 256);
        graphics.fill(x+42, y+18, x+135, y+38, 0xffc6c6c6);
        for (int offset : new int[]{55,103})
            graphics.blit(RenderPipelines.GUI_TEXTURED, PANEL, x+offset, y+19, 43, 19, 18, 18, 256, 256);
        graphics.text(font, "→", x+84, y+24, 0xff404040, false);
    }
}

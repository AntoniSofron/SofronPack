package pl.sofron.terralab.trees;

import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.BoatRenderer;

public final class TreeBoatRenderers {
    private static <T extends Entity> void register(EntityType<? extends T> type, EntityRendererProvider<T> renderer) {
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER, BuiltInRegistries.ENTITY_TYPE.getKey(type), renderer);
    }

    public static void register() {
        register(TreeBoats.PINE.boat(), ctx -> new BoatRenderer(ctx, ModelLayers.SPRUCE_BOAT));
        register(TreeBoats.PINE.chestBoat(), ctx -> new BoatRenderer(ctx, ModelLayers.SPRUCE_CHEST_BOAT));
        register(TreeBoats.APPLE.boat(), ctx -> new BoatRenderer(ctx, ModelLayers.OAK_BOAT));
        register(TreeBoats.APPLE.chestBoat(), ctx -> new BoatRenderer(ctx, ModelLayers.OAK_CHEST_BOAT));
        register(TreeBoats.FIR.boat(), ctx -> new BoatRenderer(ctx, ModelLayers.SPRUCE_BOAT));
        register(TreeBoats.FIR.chestBoat(), ctx -> new BoatRenderer(ctx, ModelLayers.SPRUCE_CHEST_BOAT));
        register(TreeBoats.CHESTNUT.boat(), ctx -> new BoatRenderer(ctx, ModelLayers.OAK_BOAT));
        register(TreeBoats.CHESTNUT.chestBoat(), ctx -> new BoatRenderer(ctx, ModelLayers.OAK_CHEST_BOAT));
        register(TreeBoats.PALM.boat(), ctx -> new BoatRenderer(ctx, ModelLayers.JUNGLE_BOAT));
        register(TreeBoats.PALM.chestBoat(), ctx -> new BoatRenderer(ctx, ModelLayers.JUNGLE_CHEST_BOAT));
        register(TreeBoats.CYPRESS.boat(), ctx -> new BoatRenderer(ctx, ModelLayers.SPRUCE_BOAT));
        register(TreeBoats.REDWOOD.boat(), ctx -> new BoatRenderer(ctx, ModelLayers.SPRUCE_BOAT));
        register(TreeBoats.CYPRESS.chestBoat(), ctx -> new BoatRenderer(ctx, ModelLayers.SPRUCE_CHEST_BOAT));
        register(TreeBoats.REDWOOD.chestBoat(), ctx -> new BoatRenderer(ctx, ModelLayers.SPRUCE_CHEST_BOAT));
    }
}

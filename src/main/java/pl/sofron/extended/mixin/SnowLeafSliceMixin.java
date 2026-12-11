package pl.sofron.extended.mixin;

import net.caffeinemc.mods.sodium.client.world.LevelSlice;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import pl.sofron.terralab.trees.SnowPlantTint;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.Level;
import net.minecraft.core.SectionPos;
import net.caffeinemc.mods.sodium.client.world.cloned.ClonedChunkSectionCache;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Copy enough vertical context for an eight-block tint lookup without reading live world data. */
@Mixin(value = LevelSlice.class, remap = false)
public abstract class SnowLeafSliceMixin {
    @ModifyArg(method = "prepare", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/structure/BoundingBox;<init>(IIIIII)V"),
            index = 4, require = 0)
    private static int sofronpack$extendLeafContext(int maximumY) {
        return maximumY + 6;
    }

    // Sodium already clones the surrounding sections. Only unpack the wider
    // horizontal margin for sections that actually contain foliage.
    @ModifyVariable(method = "prepare", at = @At("STORE"), ordinal = 0, require = 1)
    private static BoundingBox sofron$grassMargin(BoundingBox box, Level level, SectionPos pos,
                                                  ClonedChunkSectionCache cache) {
        var section = level.getChunk(pos.getX(), pos.getZ()).getSections()[level.getSectionIndexFromSectionY(pos.getY())];
        if (!section.maybeHas(SnowPlantTint::foliage)) return box;
        return new BoundingBox(pos.minBlockX() - SnowPlantTint.RADIUS, box.minY(), pos.minBlockZ() - SnowPlantTint.RADIUS,
                pos.maxBlockX() + SnowPlantTint.RADIUS, box.maxY(), pos.maxBlockZ() + SnowPlantTint.RADIUS);
    }
}

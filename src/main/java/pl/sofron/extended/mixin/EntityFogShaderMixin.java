package pl.sofron.extended.mixin;

import com.mojang.renderpearl.api.pipeline.ShaderType;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Extend the entity pipeline at shader load, preserving vanilla material and OIT variants. */
@Mixin(targets = "net.minecraft.client.renderer.ShaderManager$Configs")
abstract class EntityFogShaderMixin {
    @org.spongepowered.asm.mixin.Unique private static final java.util.concurrent.atomic.AtomicBoolean sofron$loggedFog = new java.util.concurrent.atomic.AtomicBoolean();
    @Inject(method = "getShader", at = @At("RETURN"), cancellable = true, require = 1)
    private void sofron$entityFog(Identifier id, ShaderType type, CallbackInfoReturnable<String> result) {
        if (!id.toString().equals("minecraft:core/entity")) return;
        String source = result.getReturnValue();
        if (source == null) return;
        // Position is the same camera-relative input vanilla uses for both fog distances.
        String vertex = "sphericalVertexDistance = fog_spherical_distance(Position);";
        String fragment = "color = apply_fog(";
        String entry = "void main() {";
        String calculate = "vec4 calculateFinalColor(vec4 color) {";
        if (source.contains(vertex) && source.contains(entry)) {
            result.setReturnValue(source.replace(entry, "layout(location = 8) out vec3 sofronRelative;\n" + entry)
                    .replace(vertex, "sofronRelative = Position;\n    " + vertex));
        } else if (source.contains(fragment) && source.contains(calculate) && source.contains(entry)) {
            if (sofron$loggedFog.compareAndSet(false, true))
                System.out.println("[SofronPack] Entity fog shader linked to terrain profile");
            result.setReturnValue(source.replace(calculate, """
                    #include <sofronpack:extended_fog.glsl>
                    layout(location = 8) in vec3 sofronRelative;
                    """ + calculate)
                    .replace(fragment, """
                            if (sofronDynamicFog(FogEnvironmentalEnd)) {
                                float amount = sofronCombinedFog(sofronRelative, FogEnvironmentalStart,
                                        FogEnvironmentalEnd, FogRenderDistanceEnd);
                                color.rgb = mix(color.rgb, FogColor.rgb, amount);
                            } else
                            """ + fragment)
                    .replace(entry, entry + """

                                if (sofronDynamicFog(FogEnvironmentalEnd) &&
                                    sofronHorizonUncovered(sofronRelative.xz, gl_FragCoord.xy, FogRenderDistanceEnd)) discard;
                            """));
        }
    }
}

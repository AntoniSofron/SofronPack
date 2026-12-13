package pl.sofron.extended.mixin;

import com.mojang.renderpearl.api.pipeline.ShaderType;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Extend the entity program once per resource reload, before compiling material and OIT variants. */
@Mixin(targets = "net.minecraft.client.renderer.ShaderManager$Configs")
abstract class EntityFogShaderMixin {
    @Shadow public abstract String getShader(Identifier id, ShaderType type);

    @Unique private String sofron$vertex;
    @Unique private String sofron$fragment;

    @Inject(method = "<init>", at = @At("RETURN"), require = 1)
    private void sofron$prepareEntityFog(CallbackInfo ci) {
        Identifier id = Identifier.parse("minecraft:core/entity");
        String vs = getShader(id, ShaderType.VERTEX);
        String fs = getShader(id, ShaderType.FRAGMENT);
        String vertex = "sphericalVertexDistance = fog_spherical_distance(Position);";
        String fragment = "color = apply_fog(";
        String entry = "void main() {";
        String calculate = "vec4 calculateFinalColor(vec4 color) {";
        // Never patch only one side of the varying when a resource pack replaces a shader.
        if (vs == null || fs == null || !vs.contains(vertex) || !vs.contains(entry)
                || !fs.contains(fragment) || !fs.contains(calculate) || !fs.contains(entry)
                || vs.contains("location = 8") || fs.contains("location = 8")) return;

        sofron$vertex = vs.replace(entry, "layout(location = 8) out vec3 sofronRelative;\n" + entry)
                .replace(vertex, "sofronRelative = Position;\n    " + vertex);
        sofron$fragment = fs.replace(calculate, """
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
                        """);
        System.out.println("[SofronPack] Entity fog shader linked to terrain profile");
    }

    @Inject(method = "getShader", at = @At("HEAD"), cancellable = true, require = 1)
    private void sofron$entityFog(Identifier id, ShaderType type, CallbackInfoReturnable<String> result) {
        if (sofron$fragment == null || !id.toString().equals("minecraft:core/entity")) return;
        if (type == ShaderType.VERTEX) result.setReturnValue(sofron$vertex);
        if (type == ShaderType.FRAGMENT) result.setReturnValue(sofron$fragment);
    }
}

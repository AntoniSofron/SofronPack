#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:fog.glsl>
#include <sofronpack:extended_fog.glsl>

uniform sampler2D Sampler0;

layout(location = 0) in vec2 texCoord0;
layout(location = 1) in vec4 vertexColor;
layout(location = 2) in vec3 fogRelative;
layout(location = 3) in float sphericalBlocks;
layout(location = 4) in float cylindricalBlocks;

layout(location = 5) flat in vec4 tileUv;
layout(location = 6) flat in vec2 lodFade;
layout(location = 8) flat in vec4 snowLightAndWeight;
layout(location = 0) out vec4 fragColor;

void main() {
    vec2 du = dFdx(texCoord0), dv = dFdy(texCoord0);
    if (sofronDynamicFog(FogEnvironmentalEnd) && sofronHorizonUncovered(fogRelative.xz, gl_FragCoord.xy, FogRenderDistanceEnd)) discard;

    // Exclude the near field even when a surface section is occluded or still loading.
    // Stable coverage in the narrow overlap keeps opaque depth writes intact.
    float horizontal = length(fogRelative.xz);
    if (horizontal <= lodFade.x) discard;
    if (horizontal < lodFade.y) {
        float threshold = fract(52.9829189 * fract(dot(floor(gl_FragCoord.xy), vec2(0.06711056, 0.00583715))));
        if (smoothstep(lodFade.x, lodFade.y, horizontal) <= threshold) discard;
    }

    vec4 sampled = tileUv.z > 0.0
            ? textureGrad(Sampler0, tileUv.xy + fract(texCoord0) * tileUv.zw, du * tileUv.zw, dv * tileUv.zw)
            : textureGrad(Sampler0, texCoord0, du, dv);
    sampled *= vertexColor;
    sampled.rgb = mix(sampled.rgb, snowLightAndWeight.rgb, snowLightAndWeight.a);
    if (sampled.a < 0.05) discard;

    // Keep continuous backing geometry across the overlap. The ordinary
    // chunk wins the depth test wherever it actually covers the pixel.

    // Same ordinary + volumetric fog compositor as native Sodium terrain.
    float fog = sofronDynamicFog(FogEnvironmentalEnd)
            ? sofronCombinedFog(fogRelative, FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceEnd)
            : max(linear_fog_value(sphericalBlocks, FogEnvironmentalStart, FogEnvironmentalEnd),
                  linear_fog_value(cylindricalBlocks, FogRenderDistanceStart, FogRenderDistanceEnd));
    // FogColor comes from the live blended biome/environment, not a fixed hue.
    sampled.rgb = mix(sampled.rgb, FogColor.rgb, sofronDynamicFog(FogEnvironmentalEnd) ? fog : fog * FogColor.a);
    // At the current horizon even semi-transparent water must disappear completely
    // into the surrounding fog, rather than retaining a distant silhouette.
    sampled.a = 1.0;
    fragColor = sampled;
}

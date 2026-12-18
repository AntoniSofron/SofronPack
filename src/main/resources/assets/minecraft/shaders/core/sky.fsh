#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:fog.glsl>
#include <minecraft:dynamictransforms.glsl>

layout(location = 0) in float sphericalVertexDistance;
layout(location = 1) in float cylindricalVertexDistance;

layout(location = 0) out vec4 fragColor;

vec3 SofronSaturation(vec3 color, float saturation) {
    float luminance = dot(
        color,
        vec3(0.2126, 0.7152, 0.0722)
    );

    return clamp(
        mix(
            vec3(luminance),
            color,
            saturation
        ),
        0.0,
        1.0
    );
}

void main() {
    vec4 skyColor = ColorModulator;

    // Sofron: bardziej nasycone niebo
    skyColor.rgb = SofronSaturation(
        skyColor.rgb,
        1.18
    );

    fragColor = apply_fog(
        skyColor,
        sphericalVertexDistance,
        cylindricalVertexDistance,
        0.0,
        FogSkyEnd,
        FogSkyEnd,
        FogSkyEnd,
        FogColor
    );
}
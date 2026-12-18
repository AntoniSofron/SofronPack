#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:projection.glsl>
#include <sofronpack:snow_filter.glsl>
#include <minecraft:dynamictransforms.glsl>

// 48 bytes PER QUAD at instance rate, rather than 96 bytes per quad
// (four 24-byte vertices). The fixed six-index quad buffer reconstructs
// its four corners with gl_VertexIndex; works with RenderPearl OpenGL/Vulkan.
layout(location = 0) in uvec4 PackedA;
layout(location = 1) in uvec4 PackedB;
layout(location = 2) in uvec4 PackedC;

layout(location = 0) out vec2 texCoord0;
layout(location = 1) out vec4 vertexColor;
layout(location = 2) out vec3 fogRelative;
layout(location = 3) out float sphericalBlocks;
layout(location = 4) out float cylindricalBlocks;
layout(location = 5) flat out vec4 tileUv;
layout(location = 6) flat out vec2 lodFade;

layout(location = 8) flat out vec4 snowLightAndWeight;

uniform sampler2D Sampler2;

// The lower 24 bytes store 12 signed fixed-point 16-bit numbers:
// 4 vertices * (x, y, z), at 1/32-block precision.
vec3 quadPosition(int corner) {
    uvec3 words;
    if (corner == 0) words = PackedA.xxy >> uvec3(0, 16, 0);
    else if (corner == 1) words = PackedA.yzz >> uvec3(16, 0, 16);
    else if (corner == 2) words = uvec3(PackedA.ww, PackedB.x) >> uvec3(0, 16, 0);
    else words = PackedB.xyy >> uvec3(16, 0, 16);
    return vec3(ivec3(words << 16u) >> 16) * (1.0 / 32.0);
}

uint uvWord(int corner) {
    return corner == 0 ? PackedB.z : corner == 1 ? PackedB.w
            : corner == 2 ? PackedC.x : PackedC.y;
}

vec2 unpackRange(float value) {
    uint bits = floatBitsToUint(value) - 0x00800000u;
    return vec2(bits & 32767u, bits >> 15u) / 32767.0;
}

void main() {
    int corner = gl_VertexIndex & 3;
    vec3 Position = quadPosition(corner);
    uint rgba = PackedC.z;
    vec4 Color = vec4(
            float(rgba & 255u),
            float((rgba >> 8u) & 255u),
            float((rgba >> 16u) & 255u),
            float((rgba >> 24u) & 255u)) * (1.0 / 255.0);

    // Base vertex carries the camera-relative tile. Position stays local
    // for repeating UVs, even at the world border.
    ivec2 tile = (ivec2(gl_VertexIndex) >> ivec2(2, 10)) & ivec2(255);
    vec2 shift = vec2(tile - ivec2(128)) * 64.0;
    vec3 relative = Position + (ModelOffset + vec3(shift.x, 0.0, shift.y));
    gl_Position = ProjMat * (ModelViewMat * vec4(relative, 1.0));
    lodFade = ColorModulator.xy;
    tileUv = vec4(0.0);
    int emission = 0;
    int material = int(rgba >> 24u);

    if ((PackedC.w & 1u) != 0u) {
        // Repeating scan-merged faces: original 30-bit atlas endpoints,
        // kept bit-for-bit rather than reduced to normalized 16-bit UVs.
        vec2 u = unpackRange(uintBitsToFloat(PackedB.z));
        vec2 v = unpackRange(uintBitsToFloat(PackedB.w));
        tileUv = vec4(u.x, v.x, u.y - u.x, v.y - v.x);
        int flags = 254 - material;
        int axis = flags % 3;
        emission = flags / 3;
        texCoord0 = axis == 0 ? Position.xz : axis == 1
                ? vec2(Position.x, -Position.y) : vec2(Position.z, -Position.y);
    } else {
        // Baked model geometry, resource-pack UV, biome tint and emission.
        uint uv = uvWord(corner);
        texCoord0 = vec2(float(uv & 65535u), float(uv >> 16u)) * (1.0 / 65535.0);
        if (material >= 128 && material <= 143) emission = material - 128;
    }
    uint light = PackedC.w;
    float strength=float(light >> 25u)/127.0;
    int level=emission;
    if(strength>0.0 && emission==0){
        level=int(round(15.0*sqrt(strength)));
    }
    vec3 lightColor = texelFetch(Sampler2,ivec2(level,15),0).rgb;
    vec3 lit = Color.rgb * lightColor;
    uint snow = (PackedC.w & 1u) != 0u ? PackedC.x : 0u;
    snowLightAndWeight = vec4(lightColor * (float(snow >> 8u) / 255.0), sofronSnowWeight(snow & 255u));
    if(strength>0.0 && emission==0){
        vec3 hue=vec3(float((light>>1u)&255u),float((light>>9u)&255u),float((light>>17u)&255u))/255.0;
        float daylight=1.0-smoothstep(0.38,0.85,texelFetch(Sampler2,ivec2(0,15),0).r);
        float redBoost=1.0+0.65*max(0.0,hue.r-max(hue.g,hue.b));
        if (snow != 0u) snowLightAndWeight.rgb = mix(snowLightAndWeight.rgb, min(vec3(1.0), snowLightAndWeight.rgb*hue*redBoost), min(strength*daylight,0.92));
        lit=mix(lit,min(vec3(1.0),lit*hue*redBoost),min(strength*daylight,0.92));
    }
    vertexColor=vec4(lit,1.0);

    // Fog calculations retain the original 16/32/64/128-chunk bands.
    fogRelative = relative;
    sphericalBlocks = length(relative);
    cylindricalBlocks = max(length(relative.xz), abs(relative.y));
}

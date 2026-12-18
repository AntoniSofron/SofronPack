package pl.sofron.extended;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * RenderPearl-portable, GPU-instanced quad payload. One 48-byte instance
 * replaces four 24-byte vertices (96 bytes) in the original distant renderer.
 *
 * Position is signed fixed-point in 1/32 blocks, preserving exact block Y
 * and 1/16-pixel vanilla model coordinates within ±1024 local blocks.
 * Atlas UVs use U16 normalized values for ordinary model faces, or the
 * original pair of bit-perfect packed atlas ranges for repeating scan faces.
 * Every RGB/alpha/emission bit is preserved.
 *
 * No global arrays, material-id lookups, GL-specific SSBOs or texel buffers.
 * This layout is consumed by the 26.3 RenderPearl instanced vertex binding
 * on both OpenGL and Vulkan.
 */
public final class ExtendedPackedQuads {
    public static final int QUAD_BYTES = 48;
    private static final int OLD_VERTEX_BYTES = ExtendedVoxelMesher.VERTEX_BYTES;
    private static final int OLD_QUAD_BYTES = 4 * OLD_VERTEX_BYTES;
    private static final float POSITION_SCALE = 32.0f;
    private static final float UV_SCALE = 65535f;

    private ExtendedPackedQuads() {}

    // Repeating quads carry one color per instance. The other corners' alpha
    // bytes in staging are free until pack() writes the spare third UV word.
    static void snowFilter(ByteBuffer vertices, int steps, int shade) {
        if (steps <= 4) return;
        int start = vertices.position() - OLD_QUAD_BYTES;
        vertices.put(start + OLD_VERTEX_BYTES + 23, (byte)(steps - 4));
        vertices.put(start + 2 * OLD_VERTEX_BYTES + 23, (byte)shade);
    }

    public static ByteBuffer pack(ByteBuffer source) {return pack(source,null);}

    public static ByteBuffer pack(ByteBuffer source,LodRgbLighting lighting) {
        return packParts(source,null,lighting);
    }

    /** Feed both worker views straight into one owned buffer for GPU upload and disk I/O. */
    public static ByteBuffer packParts(ByteBuffer source, ByteBuffer extra, LodRgbLighting lighting) {
        int count=Math.addExact(count(source),extra==null ? 0 : count(extra));
        ByteBuffer output=ByteBuffer.allocateDirect(Math.multiplyExact(count,QUAD_BYTES)).order(ByteOrder.nativeOrder());
        append(source,output,lighting);
        if (extra!=null) append(extra,output,lighting);
        return output.flip();
    }

    private static int count(ByteBuffer source) {
        if (source.remaining()%OLD_QUAD_BYTES!=0) throw new IllegalArgumentException("Unaligned legacy quad payload");
        return source.remaining()/OLD_QUAD_BYTES;
    }

    private static void append(ByteBuffer source,ByteBuffer output,LodRgbLighting lighting) {
        int start=source.position(),quads=source.remaining()/OLD_QUAD_BYTES;
        for (int quad = 0; quad < quads; quad++) {
            int base = start + quad * OLD_QUAD_BYTES;
            int alpha = source.get(base + 20 + 3) & 255;
            boolean repeating = alpha < 255 && !(alpha >= 128 && alpha <= 143);
            for (int corner = 0; corner < 4; corner++) {
                int p = base + corner * OLD_VERTEX_BYTES;
                output.putShort(fixed(source.getFloat(p)));
                output.putShort(fixed(source.getFloat(p + 4)));
                output.putShort(fixed(source.getFloat(p + 8)));
            }
            if (repeating) {
                // Preserve all 32 bits of the encoded atlas endpoints,
                // including the special 15+15-bit packed-UV representation.
                output.putInt(source.getInt(base + 12));
                output.putInt(source.getInt(base + 16));
                int snow = source.get(base + OLD_VERTEX_BYTES + 23) & 255;
                int shade = source.get(base + 2 * OLD_VERTEX_BYTES + 23) & 255;
                output.putInt(snow >= 1 && snow <= 4 && snow != alpha ? snow | (shade << 8) : 0);
                output.putInt(0);
            } else {
                for (int corner = 0; corner < 4; corner++) {
                    int p = base + corner * OLD_VERTEX_BYTES;
                    output.putShort(unorm(source.getFloat(p + 12)));
                    output.putShort(unorm(source.getFloat(p + 16)));
                }
            }
            int r = source.get(base + 20) & 255;
            int g = source.get(base + 21) & 255;
            int b = source.get(base + 22) & 255;
            output.putInt(r | g << 8 | b << 16 | alpha << 24);
            int rgb=0;
            if(lighting!=null){
                float x=0,y=0,z=0;
                for(int corner=0;corner<4;corner++){
                    int p=base+corner*OLD_VERTEX_BYTES;
                    x+=source.getFloat(p);y+=source.getFloat(p+4);z+=source.getFloat(p+8);
                }
                rgb=lighting.packed(x*.25f,y*.25f,z*.25f);
            }
            output.putInt(rgb | (repeating ? 1 : 0));
        }
    }

    private static short fixed(float coordinate) {
        int bits = Math.round(coordinate * POSITION_SCALE);
        if (bits < Short.MIN_VALUE || bits > Short.MAX_VALUE)
            throw new IllegalArgumentException("LOD vertex outside ±1024-block tile coordinate space: " + coordinate);
        return (short) bits;
    }

    private static short unorm(float value) {
        return (short) Math.round(Math.clamp(value, 0f, 1f) * UV_SCALE);
    }
}

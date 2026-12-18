package pl.sofron.extended.client;

/** The low two bits select a quad corner. Vertex inputs are all instance-rate,
 * so base vertex can carry the signed displacement from a camera-local anchor.
 * Keep in sync with extended_voxel.vsh on OpenGL and Vulkan. */
final class LodTileOffset {
    private LodTileOffset() {}

    static int anchor(double coordinate) {
        return (int)Math.floor(coordinate / 64.0 + 0.5);
    }

    static int encode(int tx, int tz, int anchorX, int anchorZ) {
        int x = tx - anchorX + 128;
        int z = tz - anchorZ + 128;
        if (((x | z) & ~255) != 0) throw new IllegalArgumentException("Outside LOD frustum");
        return (x << 2) | (z << 10);
    }
}

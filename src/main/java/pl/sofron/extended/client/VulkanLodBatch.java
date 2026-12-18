package pl.sofron.extended.client;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.buffers.TransientMemory;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.device.DeviceInfo;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import pl.sofron.extended.ExtendedPackedQuads;

/** CPU-side draw list. Only page references and command words survive a frame.
 * RenderPearl owns the mapped memory until the corresponding GPU work completes. */
final class VulkanLodBatch {
    static final int STRIDE = 5 * Integer.BYTES; // VkDrawIndexedIndirectCommand
    private static final class Group {
        GpuBufferSlice vertices;
        int first, count, cursor;
    }

    private final IdentityHashMap<GpuBuffer,Group> pages = new IdentityHashMap<>();
    private final ArrayList<Group> groups = new ArrayList<>();
    private int groupCount, count, calls;
    private Group[] owners = new Group[0];
    private int[] base = new int[0], instances = new int[0], offsets = new int[0];
    private ByteBuffer commands = ByteBuffer.allocate(0);
    private final int limit;

    static int limit(DeviceInfo info) {
        var f = info.features();
        if (!"Vulkan".equalsIgnoreCase(info.backendName()) || !f.drawIndirect()
                || !f.multiDrawIndirect() || !f.nonZeroFirstInstance()) return 0;
        // A Vulkan uint limit may be reported as a negative Java int.
        return (int)Math.min(Integer.MAX_VALUE, Integer.toUnsignedLong(info.limits().maxDrawIndirectDrawCount()));
    }

    VulkanLodBatch(int limit) {
        if (limit < 2) throw new IllegalArgumentException("Indirect draw limit");
        this.limit = limit;
    }

    void reset(int visible) {
        pages.clear();
        for (int i=0;i<groupCount;i++) groups.get(i).vertices=null;
        groupCount=count=calls=0;
        if (owners.length < visible) {
            int capacity = Math.max(256, Integer.highestOneBit(visible-1)<<1);
            owners = new Group[capacity];
            base = new int[capacity];
            instances = new int[capacity];
            offsets = new int[capacity];
            commands = ByteBuffer.allocate(capacity*STRIDE).order(ByteOrder.nativeOrder());
        }
    }

    // Keep near terrain in front of distant terrain. Only combine tiles
    // using the same physical page inside the current distance band.
    void nextBand() { pages.clear(); }

    void add(GpuBufferSlice tile, int quads, int vertexOffset) {
        GpuBuffer page = tile.buffer();
        Group group = pages.get(page);
        if (group == null) {
            if (groupCount == groups.size()) groups.add(new Group());
            group = groups.get(groupCount++);
            group.vertices = page.slice();
            group.count = 0;
            pages.put(page, group);
        }
        group.count++;
        owners[count] = group;
        instances[count] = quads;
        base[count] = vertexOffset;
        offsets[count] = Math.toIntExact(tile.offset()/ExtendedPackedQuads.QUAD_BYTES);
        count++;
    }

    void finish() {
        int start=0;
        for (int i=0;i<groupCount;i++) {
            Group g=groups.get(i);
            g.first=g.cursor=start;
            start+=g.count;
            calls+=Math.ceilDiv(g.count,limit);
        }
        commands.clear().limit(count*STRIDE);
        for (int i=0;i<count;i++) {
            int at=owners[i].cursor++ * STRIDE;
            commands.putInt(at,6).putInt(at+4,instances[i]).putInt(at+8,0)
                    .putInt(at+12,base[i]).putInt(at+16,offsets[i]);
        }
    }

    int calls() { return calls; }
    boolean worthwhile() { return count >= 4 && calls*4 <= count*3; }

    GpuBufferSlice upload(TransientMemory memory) {
        try (var mapped = memory.allocateStaging(commands.limit(), 4, GpuBuffer.USAGE_INDIRECT_PARAMETERS)) {
            mapped.data().put(0,commands,0,commands.limit());
            return mapped.slice();
        }
    }

    void draw(RenderPass pass, GpuBufferSlice data) {
        for (int i=0;i<groupCount;i++) {
            Group g=groups.get(i);
            pass.setVertexBuffer(0,g.vertices);
            for (int j=0;j<g.count;) {
                int n=Math.min(g.count-j,limit);
                pass.drawIndexedIndirect(data.slice((long)(g.first+j)*STRIDE,(long)n*STRIDE),n);
                j+=n;
            }
        }
    }
}

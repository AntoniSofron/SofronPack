package pl.sofron.light.render.gpu;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import java.nio.ByteBuffer;
import pl.sofron.light.runtime.ChunkLightAtlas;

public final class RenderPearlChunkAtlasBuffer implements AutoCloseable {
    private final GpuDevice device;
    private final String uniform;
    private GpuBuffer buffer;
    private int capacityBytes;
    private boolean ready;
    public RenderPearlChunkAtlasBuffer(GpuDevice device, String uniform) { this.device=device; this.uniform=uniform; }
    public void upload(ChunkLightAtlas.Snapshot atlas) {
        upload(atlas.bytes().asReadOnlyBuffer());
    }
    private boolean needsResize(int size) {
        return buffer == null || size > capacityBytes || (size <= 4 && capacityBytes > (4 << 20));
    }
    public void upload(ByteBuffer data) {
        int size=data.remaining();
        if (needsResize(size)) {
            if (buffer != null) buffer.close();
            // Reserve a little room for incremental scans, capped at 1 MiB.
            // Keep the length aligned with the texel stride.
            int growth = Math.min(capacityBytes / 4, 1 << 20);
            int next = size <= 4 ? 256 : Math.max(256, Math.max(size, capacityBytes + growth));
            capacityBytes = (next + 15) & ~15;
            buffer=device.createBuffer(() -> uniform,
                GpuBuffer.USAGE_UNIFORM_TEXEL_BUFFER | GpuBuffer.USAGE_COPY_DST, capacityBytes);
        }
        CommandEncoder encoder=device.createCommandEncoder();
        encoder.writeToBuffer(buffer.slice(0, size), data);
        encoder.submit();
        ready=true;
    }
    /** Apply worker-computed dirty ranges in one command submission. A reallocation
     * needs the complete image; otherwise existing GPU bytes remain valid. */
    public void uploadDelta(pl.sofron.light.runtime.AsyncStationaryAtlas.Result update) {
        ByteBuffer data = update.atlas().bytes().duplicate();
        uploadRanges(data,update.ranges(),update.full());
    }
    public void uploadRanges(ByteBuffer data,java.util.List<pl.sofron.light.runtime.AsyncStationaryAtlas.Range> ranges,boolean full){
        int size=data.remaining();
        if (full || needsResize(size)) { upload(data); return; }
        if (ranges.isEmpty()) return;
        long changed=0;
        for (var range : ranges) changed+=range.length();
        if (changed*2 >= size) { upload(data); return; }
        CommandEncoder encoder=device.createCommandEncoder();
        for (var range : ranges) {
            encoder.writeToBuffer(buffer.slice(range.offset(),range.length()),
                    data.slice(data.position()+range.offset(),range.length()));
        }
        encoder.submit();
        ready=true;
    }
    public void bind(RenderPass pass) {
        if (ready && buffer != null) pass.setUniform(uniform, buffer);
    }
    @Override public void close() {
        ready=false;
        if(buffer!=null) buffer.close();
        buffer=null;
        capacityBytes=0;
    }
}

package pl.sofron.extended.client;

import com.mojang.renderpearl.api.buffers.*;
import com.mojang.renderpearl.api.commands.RenderPass;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class VulkanLodBatchTest {
    private static class Page implements GpuBuffer {
        public long size() { return 48L * 900000; }
        public int usage() { return USAGE_VERTEX; }
        public boolean isClosed() { return false; }
        public void close() {}
        public GpuBufferSlice.MappedView map(long a,long b,boolean r,boolean w) {
            throw new UnsupportedOperationException();
        }
    }

    private static TransientMemory staging(ByteBuffer bytes) {
        return (TransientMemory)Proxy.newProxyInstance(TransientMemory.class.getClassLoader(),
                new Class<?>[]{TransientMemory.class}, (proxy,m,args) -> {
                    assertEquals("allocateStaging",m.getName());
                    assertEquals((long)bytes.capacity(),args[0]);
                    assertEquals(4L,args[1]);
                    assertEquals(GpuBuffer.USAGE_INDIRECT_PARAMETERS,args[2]);
                    return new GpuBufferSlice.MappedView(new Page().slice(64,bytes.capacity()),bytes,()->{});
                });
    }

    @Test void splitByPageBandAndDeviceLimitWithoutLosingOffsets() {
        var batch = new VulkanLodBatch(3);
        Page[] pages={new Page(),new Page()};
        batch.reset(20);
        for (int i=0;i<20;i++) {
            if (i==10) batch.nextBand();
            batch.add(pages[i%2].slice(48L*i*40000,48L*(33000+i)),33000+i,4*i);
        }
        batch.finish();
        assertTrue(batch.worthwhile());
        assertEquals(8,batch.calls());
        var bytes=ByteBuffer.allocate(20*20).order(ByteOrder.nativeOrder());
        var data=batch.upload(staging(bytes));
        var seen=new boolean[20];
        var bound=new GpuBuffer[1];
        var calls=new int[1];
        var pass=(RenderPass)Proxy.newProxyInstance(RenderPass.class.getClassLoader(),
                new Class<?>[]{RenderPass.class},(p,m,a)-> {
                    if (m.getName().equals("setVertexBuffer")) {
                        bound[0]=((GpuBufferSlice)a[1]).buffer();
                        return null;
                    }
                    assertEquals("drawIndexedIndirect",m.getName());
                    GpuBufferSlice slice=(GpuBufferSlice)a[0];
                    int n=(int)a[1];
                    assertTrue(n>0 && n<=3);
                    assertEquals(20L*n,slice.length());
                    for (int j=0;j<n;j++) {
                        int at=(int)slice.offset()-64+j*20;
                        int i=bytes.getInt(at+12)/4;
                        assertEquals(calls[0]/4,i/10);
                        assertFalse(seen[i]);
                        seen[i]=true;
                        assertSame(pages[i%2],bound[0]);
                        assertEquals(6,bytes.getInt(at));
                        assertEquals(33000+i,bytes.getInt(at+4));
                        assertEquals(0,bytes.getInt(at+8));
                        assertEquals(i*40000,bytes.getInt(at+16));
                    }
                    calls[0]++;
                    return null;
                });
        batch.draw(pass,data);
        assertEquals(8,calls[0]);
        for(boolean submitted:seen) assertTrue(submitted);
        batch.reset(1);
        batch.add(pages[1].slice(0,48),1,0);
        batch.finish();
        assertFalse(batch.worthwhile());
    }

    @Test void denselySharedPagesCollapseManyDraws() {
        var batch=new VulkanLodBatch(65535);
        var pages=new Page[]{new Page(),new Page(),new Page(),new Page()};
        batch.reset(1024);
        for (int i=0;i<1024;i++) {
            if (i%256==0) batch.nextBand();
            batch.add(pages[i%4].slice(48L*i,48),1,i*4);
        }
        batch.finish();
        assertEquals(16,batch.calls());
    }
}

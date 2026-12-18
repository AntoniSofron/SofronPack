package pl.sofron.extended;

import java.io.ByteArrayOutputStream;
import java.util.zip.Deflater;
import java.util.zip.Inflater;
import java.util.zip.DataFormatException;

/** Lossless full-resolution voxel codec. Legacy SFV4 zlib streams remain readable. */
public final class ExtendedVoxelCodec {
    private static final int GRID_AREA = 256;
    private static final int BITS = 1, COLUMN_RUNS = 2, STRATA = 3, SPARSE_LAYERS = 4;
    private static final int HEADER = 6;
    private ExtendedVoxelCodec() {}

    // Reuse only scratch, never the byte[] handed to a VoxelChunk. Different
    // world heights and palette widths can alternate on the same encoder.
    // Only the synchronous compressor sees these bytes and the exact length.
    // One writer per scratch buffer. No monitor acquisition per palette ID.
    private static final class RunBuffer {
        private byte[] buf = new byte[4096];
        private int count;
        void reset() { count=0; }
        int size() { return count; }
        void write(int value) {
            if (count==buf.length) buf=java.util.Arrays.copyOf(buf,count*2);
            buf[count++]=(byte)value;
        }
        byte[] copy() { return java.util.Arrays.copyOf(buf,count); }
        byte[] compressRuns(int mode, byte[] buffer, byte[] best) {
            return compress(buf, count, mode, buffer, best);
        }
    }

    private static final class Scratch {
        final byte[] buffer=new byte[8192];
        byte[] legacy=new byte[0], packed=new byte[0];
        final RunBuffer runs=new RunBuffer();
    }
    private static final ThreadLocal<Scratch> LOCAL=ThreadLocal.withInitial(Scratch::new);

    public static byte[] encode(short[] cells, int paletteSize) {
        if (paletteSize < 1 || paletteSize > 32767 || cells.length % GRID_AREA != 0)
            throw new IllegalArgumentException("Invalid voxel volume");
        int bits = Math.max(1, 32 - Integer.numberOfLeadingZeros(paletteSize - 1));
        Scratch scratch=cells.length<=256*1024 ? LOCAL.get() : new Scratch();
        byte[] strata = encodeStrata(cells, paletteSize, scratch.runs);
        if (strata != null) return strata;
        // Explicitly clear unused tails. Air above the surface does
        // not need conversion to bytes or bit-packing, but remains in the stream.
        int used = cells.length;
        while (used > 0 && cells[used - 1] == 0) used--;
        byte[] buffer=scratch.buffer;
        byte[] sparse = encodeSparseLayers(cells, used, paletteSize, buffer, scratch.runs);
        if (sparse != null) return sparse;
        int legacySize=cells.length*2,packedSize=(cells.length*bits+7)/8;
        if(scratch.legacy.length<legacySize) scratch.legacy=new byte[legacySize];
        if(scratch.packed.length<packedSize) scratch.packed=new byte[packedSize];
        byte[] legacy=scratch.legacy,packed=scratch.packed;
        java.util.Arrays.fill(legacy,used*2,legacySize,(byte)0);
        java.util.Arrays.fill(packed,(used*bits+7)/8,packedSize,(byte)0);
        int accumulator = 0, count = 0, pos = 0;
        for (int i = 0; i < used; i++) {
            int value = cells[i] & 65535;
            if (value >= paletteSize) throw new IllegalArgumentException("Invalid palette index");
            legacy[i * 2] = (byte)value;
            legacy[i * 2 + 1] = (byte)(value >>> 8);
            accumulator |= value << count;
            count += bits;
            while (count >= 8) {
                packed[pos++] = (byte)accumulator;
                accumulator >>>= 8;
                count -= 8;
            }
        }
        if (count != 0) packed[pos] = (byte)accumulator;
        // Every candidate is exact; never store a larger stream than the
        // original fast zlib representation. No downsampling or eviction.
        byte[] best = compress(legacy,legacySize,0,buffer,null);
        best = compress(packed,packedSize,BITS,buffer,best);
        RunBuffer runs=scratch.runs;
        runs.reset();
        int height = cells.length / GRID_AREA;
        int activeHeight = (used + GRID_AREA - 1) / GRID_AREA;
        for (int column = 0; column < GRID_AREA; column++) {
            int y = 0;
            while (y < height) {
                int value = cells[y * GRID_AREA + column] & 65535;
                int end = y + 1;
                while (end < activeHeight && cells[end * GRID_AREA + column] == value) end++;
                if (end >= activeHeight && value == 0) end = height;
                varint(runs, end - y);
                varint(runs, value);
                y = end;
            }
            // Abort this candidate on very noisy volumes, not the chunk.
            if (runs.size() > legacySize) return best;
        }
        return runs.compressRuns(COLUMN_RUNS, buffer, best);
    }

    private static byte[] encodeSparseLayers(short[] cells, int used, int paletteSize, byte[] buffer, RunBuffer raw) {
        // In terrain layers one state usually dominates. Store its ID and only
        // the positions and states of exceptions. Cap scratch space on noisy data.
        int limit = cells.length / 8;
        raw.reset();
        for (int start=0; start<used; start+=GRID_AREA) {
            int base=cells[start+128];
            if (base<0 || base>=paletteSize) throw new IllegalArgumentException("Invalid layer state");
            varint(raw,base);
            int previous=-1;
            for (int x=0; x<GRID_AREA; x++) {
                int value=cells[start+x];
                if (value==base) continue;
                if (value<0 || value>=paletteSize) throw new IllegalArgumentException("Invalid layer state");
                varint(raw,x-previous);
                varint(raw,value);
                previous=x;
            }
            raw.write(0);
            if (raw.size()>limit) return null;
        }
        return raw.compressRuns(SPARSE_LAYERS,buffer,null);
    }

    private static byte[] encodeStrata(short[] cells, int paletteSize, RunBuffer out) {
        if (cells.length==0) return null;
        // A few homogeneous spans (void, flat worlds and layered previews)
        // fit in a tiny self-contained stream without a compression context.
        out.reset();
        out.write(0);
        out.write(STRATA);
        for (int i=0; i<cells.length;) {
            int end=i+1;
            short value=cells[i];
            if (value<0 || value>=paletteSize) throw new IllegalArgumentException("Invalid palette index");
            while (end<cells.length && cells[end]==value) end++;
            varint(out,end-i);
            varint(out,value);
            if (out.size()>24) return null;
            i=end;
        }
        return out.copy();
    }

    public static boolean legacy(byte[] encoded) {
        return encoded.length != 0 && encoded[0] != 0;
    }

    public static short[] decode(byte[] encoded, int cellCount, int paletteSize) {
        if (encoded.length == 0 || cellCount < 1 || cellCount > 256 * 1024
                || cellCount % GRID_AREA != 0 || paletteSize < 1 || paletteSize > 32767)
            throw new IllegalArgumentException("Invalid voxel stream");
        short[] result = new short[cellCount];
        if (legacy(encoded)) {
            byte[] raw = inflate(encoded, 0, cellCount * 2);
            for (int i = 0; i < cellCount; i++) {
                int v = (raw[i * 2] & 255) | ((raw[i * 2 + 1] & 255) << 8);
                if (v >= paletteSize) throw new IllegalArgumentException("Invalid legacy palette index");
                result[i] = (short)v;
            }
            return result;
        }
        if (encoded.length>=2 && encoded[1]==STRATA) {
            int[] pos={2};
            int cell=0;
            while (cell<cellCount) {
                int run=readVarint(encoded,pos), value=readVarint(encoded,pos);
                if (run<1 || run>cellCount-cell || value>=paletteSize)
                    throw new IllegalArgumentException("Invalid stratum");
                if (value!=0) java.util.Arrays.fill(result,cell,cell+run,(short)value);
                cell+=run;
            }
            if (pos[0]!=encoded.length) throw new IllegalArgumentException("Trailing strata");
            return result;
        }
        if (encoded.length <= HEADER) throw new IllegalArgumentException("Truncated voxel stream");
        int mode = encoded[1] & 255;
        int length = (encoded[2] & 255) << 24 | (encoded[3] & 255) << 16
                | (encoded[4] & 255) << 8 | (encoded[5] & 255);
        int bits = Math.max(1, 32 - Integer.numberOfLeadingZeros(paletteSize - 1));
        if (mode == SPARSE_LAYERS) {
            if (length<1 || length>cellCount/8) throw new IllegalArgumentException("Invalid sparse layer length");
            byte[] raw=inflate(encoded,HEADER,length);
            int[] pos={0};
            for (int start=0; pos[0]<length; start+=GRID_AREA) {
                int base=readVarint(raw,pos);
                if (start>=cellCount || base>=paletteSize) throw new IllegalArgumentException("Invalid layer");
                if (base!=0) java.util.Arrays.fill(result,start,start+GRID_AREA,(short)base);
                int x=-1;
                for (int gap; (gap=readVarint(raw,pos))!=0;) {
                    x+=gap;
                    int value=readVarint(raw,pos);
                    if (x>=GRID_AREA || value>=paletteSize) throw new IllegalArgumentException("Invalid layer exception");
                    result[start+x]=(short)value;
                }
            }
            return result;
        }
        if (mode == BITS) {
            if (length != (cellCount * bits + 7) / 8)
                throw new IllegalArgumentException("Invalid packed length");
            byte[] raw = inflate(encoded, HEADER, length);
            int accumulator = 0, count = 0, pos = 0, mask = (1 << bits) - 1;
            for (int i = 0; i < cellCount; i++) {
                while (count < bits) {
                    accumulator |= (raw[pos++] & 255) << count;
                    count += 8;
                }
                int v = accumulator & mask;
                if (v >= paletteSize) throw new IllegalArgumentException("Invalid packed palette index");
                result[i] = (short)v;
                accumulator >>>= bits;
                count -= bits;
            }
        } else if (mode == COLUMN_RUNS) {
            if (length < 1 || length > cellCount * 2)
                throw new IllegalArgumentException("Invalid run length");
            byte[] raw = inflate(encoded, HEADER, length);
            int[] offset = {0};
            int height = cellCount / GRID_AREA;
            for (int column = 0; column < GRID_AREA; column++) {
                int y = 0;
                while (y < height) {
                    int run = readVarint(raw, offset), v = readVarint(raw, offset);
                    if (run < 1 || run > height - y || v >= paletteSize)
                        throw new IllegalArgumentException("Invalid column run");
                    if (v == 0) {
                        y += run;
                        continue;
                    }
                    for (int end = y + run; y < end; y++) result[y * GRID_AREA + column] = (short)v;
                }
            }
            if (offset[0] != raw.length) throw new IllegalArgumentException("Trailing column data");
        } else throw new IllegalArgumentException("Unknown voxel codec");
        return result;
    }

    private static void varint(RunBuffer out, int value) {
        while (value >= 128) { out.write((value & 127) | 128); value >>>= 7; }
        out.write(value);
    }

    private static int readVarint(byte[] raw, int[] pos) {
        int value = 0;
        for (int shift = 0; shift <= 14; shift += 7) {
            if (pos[0] >= raw.length) throw new IllegalArgumentException("Truncated column run");
            int b = raw[pos[0]++] & 255;
            value |= (b & 127) << shift;
            if ((b & 128) == 0) return value;
        }
        throw new IllegalArgumentException("Oversized column run");
    }

    private static byte[] compress(byte[] raw,int length,int mode,byte[] buffer,byte[] best) {
        Deflater d = new Deflater(mode == 0 ? Deflater.BEST_SPEED : 3);
        try {
            d.setInput(raw,0,length);
            d.finish();
            // The common case fits in scratch. Allocate overflow storage only
            // when zlib actually needs a second output block.
            int start=mode==0 ? 0 : HEADER;
            if (mode!=0) {
                buffer[0]=0;
                buffer[1]=(byte)mode;
                for (int i=0;i<4;i++) buffer[2+i]=(byte)(length >>> (24-8*i));
            }
            int first=d.deflate(buffer,start,buffer.length-start);
            int size=start+first;
            if (best!=null && size>=best.length) return best;
            if (d.finished()) return java.util.Arrays.copyOf(buffer,size);
            ByteArrayOutputStream out = new ByteArrayOutputStream(buffer.length*2);
            out.write(buffer,0,size);
            while (!d.finished()) {
                int n = d.deflate(buffer);
                if (n == 0 && !d.finished()) throw new IllegalStateException("Zlib made no progress");
                // Once the prefix reaches the incumbent size this candidate cannot win.
                if (best != null && out.size() + n >= best.length) return best;
                out.write(buffer, 0, n);
            }
            return out.toByteArray();
        } finally { d.end(); }
    }

    private static byte[] inflate(byte[] encoded, int offset, int length) {
        byte[] raw = new byte[length];
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(encoded, offset, encoded.length - offset);
            int pos = 0;
            while (pos < raw.length) {
                int n = inflater.inflate(raw, pos, raw.length - pos);
                if (n == 0) throw new IllegalArgumentException("Incomplete voxel stream");
                pos += n;
            }
            // Finish checksum processing even when the last output exactly
            // fills the buffer. Reject surplus bytes and corrupt streams.
            if (!inflater.finished() && inflater.inflate(new byte[1]) != 0)
                throw new IllegalArgumentException("Oversized voxel stream");
            if (!inflater.finished() || inflater.getRemaining() != 0)
                throw new IllegalArgumentException("Corrupt voxel stream");
            return raw;
        } catch (DataFormatException e) {
            throw new IllegalArgumentException("Corrupt voxel stream", e);
        } finally { inflater.end(); }
    }
}

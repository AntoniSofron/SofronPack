package pl.sofron.light.runtime;

import java.util.ArrayDeque;
import java.util.ArrayList;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;
import pl.sofron.light.config.LightConfig;
import pl.sofron.light.engine.BlockLightRules;
import pl.sofron.light.engine.LightSource;


public final class ChunkLightIndex {
    private record ChunkKey(int x, int z) {}
    private record Entry(List<LightSource> lights, long scannedTick) {}
    private final Map<ChunkKey, Entry> indexed = new HashMap<>();
    private final ChunkLightBuckets buckets = new ChunkLightBuckets();
    private Object lastLevel;
    private long ticks;
    private int previousX, previousZ, previousRadius;
    private long nextDiscovery;
    private final ArrayDeque<ChunkKey> pending = new ArrayDeque<>();
    private final ArrayDeque<ChunkKey> refresh=new ArrayDeque<>();
    private long[] discovery=new long[0];
    private int discoveryCursor;
    private static final int PROBES_PER_TICK=256;
    private long revision;
    private record Emission(float radius, BlockLightRules.Rule rule) {}
    private static final Emission UNLIT = new Emission(0, null);
    private final Map<BlockState, Emission> emissions = new IdentityHashMap<>();
    private float configuredRadius;
    private boolean configuredColor;
    private long lastRuleRevision = Long.MIN_VALUE;
    public long revision() { return revision; }
    public ChunkLightBuckets snapshot() { return buckets.snapshot(); }
    public ChunkLightBuckets snapshotFor(Object level) { return lastLevel == level ? snapshot() : new ChunkLightBuckets(); }
    private static final int SCANS_PER_TICK = 3;
    private static final int REFRESH_TICKS = 600;
    private final Set<ChunkKey> dirty = new HashSet<>();
    public void invalidate(int cx, int cz) {
        ChunkKey key = new ChunkKey(cx, cz);
        // Unscanned columns are already handled by distance-ordered discovery.
        if (indexed.containsKey(key)) dirty.add(key);
    }
    public void clear() {
        if (lastLevel != null || !indexed.isEmpty()) revision++;
        emissions.clear(); pending.clear(); refresh.clear(); indexed.clear(); buckets.clear(); dirty.clear(); lastLevel = null; ticks = 0;
    }
    public int indexedChunks() { return indexed.size(); }
    public int indexedLights() { return buckets.sourceCount(); }

    public void tick(Minecraft client, LightConfig cfg) {
        if (client.level == null || client.player == null) { clear(); return; }
        if (lastLevel != client.level) { clear(); lastLevel = client.level; revision++; }
        ticks++;
        long currentRuleRevision = BlockLightRules.revision();
        boolean rulesChanged = lastRuleRevision != currentRuleRevision
                || configuredRadius != (float)cfg.dynamicLightRadius || configuredColor != cfg.coloredLighting;
        if (rulesChanged) {
            indexed.clear(); buckets.clear(); revision++;
            emissions.clear();
            configuredRadius = (float)cfg.dynamicLightRadius;
            configuredColor = cfg.coloredLighting;
            lastRuleRevision = currentRuleRevision;
        }
        int cx = client.player.blockPosition().getX() >> 4;
        int cz = client.player.blockPosition().getZ() >> 4;
        int radius = Math.max(1, client.options.renderDistance().get());
        boolean moved = cx != previousX || cz != previousZ || radius != previousRadius;
        if (ticks == 1 || rulesChanged || moved || ticks >= nextDiscovery) {
            previousX = cx;
            previousZ = cz;
            previousRadius = radius;
            nextDiscovery = ticks + 20;
            indexed.keySet().removeIf(key -> {
                if (Math.abs(key.x - cx) <= radius + 1 && Math.abs(key.z - cz) <= radius + 1
                        && client.level.hasChunk(key.x, key.z)) return false;
                Entry entry = indexed.get(key);
                if (buckets.geometry().remove(key.x,key.z)) revision++;
                if (!entry.lights.isEmpty()) {
                    buckets.remove(key.x, key.z);
                    revision++;
                }
                return true;
            });
            // Visit near chunks first. Keep scanning the same ring list between
            // ticks, and leave the larger safety refresh behind new arrivals.
            if (discovery.length!=(2*radius+1)*(2*radius+1))
                discovery=pl.sofron.extended.ExtendedWorldPrefetch.spiralOffsets(radius);
            if (moved || rulesChanged || ticks==1 || (discoveryCursor==discovery.length
                    && pending.isEmpty() && refresh.isEmpty())) {
                discoveryCursor=0;
                pending.clear();
                refresh.clear();
            }
        }
        int end=Math.min(discovery.length,discoveryCursor+PROBES_PER_TICK);
        while (discoveryCursor<end) {
            long offset=discovery[discoveryCursor++];
            int x=cx+(int)(offset>>32),z=cz+(int)offset;
            if(!client.level.hasChunk(x,z)) continue;
            var key=new ChunkKey(x,z);
            var old=indexed.get(key);
            if(old==null) pending.addLast(key);
            else if(ticks-old.scannedTick>=REFRESH_TICKS) refresh.addLast(key);
        }
        if (pending.isEmpty() && discoveryCursor==discovery.length && !refresh.isEmpty()) {
            while (pending.size() < SCANS_PER_TICK && !refresh.isEmpty()) pending.addLast(refresh.removeFirst());
        }
        if (dirty.isEmpty() && pending.isEmpty()) return;
        var changes = dirty.iterator();
        int scans = 0;
        long deadline=System.nanoTime()+1_250_000L;
        while (scans < SCANS_PER_TICK && (changes.hasNext() || !pending.isEmpty())) {
            if(scans>0 && System.nanoTime()>=deadline) break;
            ChunkKey key;
            if (changes.hasNext()) {
                key = changes.next();
                changes.remove();
                if (Math.abs(key.x - cx) > radius || Math.abs(key.z - cz) > radius) continue;
            } else {
                key = pending.removeFirst();
                Entry old = indexed.get(key);
                if (old != null && ticks - old.scannedTick < REFRESH_TICKS) continue;
            }
            if (!client.level.hasChunk(key.x, key.z)) continue;
            scans++;
            List<LightSource> lights = scanChunk(client, cfg, key.x, key.z);
            Entry old = indexed.put(key, new Entry(lights, ticks));
            if (old == null ? !lights.isEmpty() : !old.lights().equals(lights)) {
                buckets.replace(key.x, key.z, lights);
                revision++;
            }
        }
    }

    public List<LightSource> allLights() { return buckets.allLights(); }
    public List<LightSource> sampleLights(int limit){return buckets.sampleLights(limit);}

    public List<LightSource> lightsAffectingChunk(int chunkX, int chunkZ) {
        return buckets.affecting(chunkX, chunkZ);
    }

    private Emission emission(BlockState state) {
        Emission cached = emissions.get(state);
        if (cached != null) return cached;
        int vanilla = state.getLightEmission();
        Emission result = UNLIT;
        if (vanilla > 0) {
            var rule = BlockLightRules.rule(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
            if (rule != null && rule.intensity() > 0) {
                int level = rule.emission() == null ? vanilla : rule.emission();
                float radius = BlockLightRules.tintRadius(rule, configuredRadius, level);
                if (level > 0 && radius > 0) result = new Emission(radius, rule);
            }
        }
        emissions.put(state, result);
        return result;
    }

    private List<LightSource> scanChunk(Minecraft client, LightConfig cfg, int cx, int cz) {
        var chunk = client.level.getChunkSource().getChunkNow(cx, cz);
        if (chunk == null || !cfg.coloredLighting) return List.of();
        List<LightSource> found = new ArrayList<>();
        long[][] masks=new long[chunk.getSections().length][];
        for(int i=0;i<masks.length;i++){
            var section=chunk.getSection(i);
            if(section.hasOnlyAir())continue;
            boolean luminous=section.maybeHas(state->emission(state)!=UNLIT);
            boolean opaque=section.maybeHas(BlockState::canOcclude);
            boolean mixed=opaque&&section.maybeHas(s->!s.canOcclude());
            long[] bits=mixed?new long[64]:null;
            masks[i]=mixed?bits:opaque?StationaryOcclusion.FULL:null;
            if(!luminous&&!mixed)continue;
            int baseY=chunk.getSectionYFromSectionIndex(i)<<4;
            // A mixed lit section is read once, not separately for lights and geometry.
            for(int y=0;y<16;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++){
                var state=section.getBlockState(x,y,z);
                if(mixed&&state.canOcclude())StationaryOcclusion.set(bits,x,y,z);
                if(!luminous||state.getLightEmission()==0)continue;
                Emission value=emission(state);
                if(value==UNLIT)continue;
                found.add(new LightSource((cx<<4)+x+.5,baseY+y+.5,(cz<<4)+z+.5,
                    value.radius,value.rule.intensity(),value.rule.color()));
            }
        }
        if(buckets.geometry().replace(cx,cz,new StationaryOcclusion.Column(chunk.getSectionYFromSectionIndex(0),masks)))revision++;
        return List.copyOf(found);
    }
}

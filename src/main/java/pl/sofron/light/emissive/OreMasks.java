package pl.sofron.light.emissive;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import java.util.Collections;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.resources.Identifier;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

public record OreMasks(Map<TextureAtlasSprite, TextureAtlasSprite> pairs, Set<TextureAtlasSprite> selfLit, Map<TextureAtlasSprite, LeafSide> leafDetails, ByteBuffer rectangles) {
    private static volatile OreMasks current = new OreMasks(Map.of(), Set.of(), Map.of(), allocate(16));
    public static OreMasks current() { return current; }

    public enum LeafSide { TOP, BOTTOM }

    private static final Map<SpriteContents, LeafSide> leafAliases =
        Collections.synchronizedMap(new WeakHashMap<>());

    public static LeafSide leafSide(String path) {
        if (path.endsWith("_leaves_top") || path.endsWith("_leaves_top_neutral")) return LeafSide.TOP;
        if (path.endsWith("_leaves_bottom") || path.endsWith("_leaves_bottom_neutral")) return LeafSide.BOTTOM;
        return null;
    }

    public static void markLeafAlias(SpriteContents contents, LeafSide side) {
        if (contents != null) leafAliases.put(contents, side);
    }

    private static final String ALIAS_PREFIX = "ore_mask_alias/";
    public static Identifier maskAlias(Identifier base) {
        return Identifier.fromNamespaceAndPath("sofronpack", ALIAS_PREFIX + base.getNamespace() + "/" + base.getPath());
    }

    public static void rebuild(SpriteLoader.Preparations atlas) {
        Map<TextureAtlasSprite, TextureAtlasSprite> pairs = new HashMap<>();
        Set<TextureAtlasSprite> selfLit = new HashSet<>();
        Map<TextureAtlasSprite, LeafSide> leaves = new HashMap<>();
        atlas.regions().forEach((id, mask) -> {
            String path = id.getPath();
            var side = leafAliases.get(mask.contents());
            if (side == null) side = leafSide(path);
            if (side != null) leaves.put(mask,side);
            Identifier baseId;
            if (id.getNamespace().equals("sofronpack") && path.startsWith(ALIAS_PREFIX)) {
                String[] parts = path.substring(ALIAS_PREFIX.length()).split("/", 2);
                if (parts.length != 2) return;
                baseId = Identifier.tryBuild(parts[0], parts[1]);
                if (baseId == null) return;
            } else {
                if (!path.startsWith("block/") || !path.endsWith("_e")) return;
                baseId = id.withPath(path.substring(0, path.length() - 2));
            }
            var base = atlas.regions().get(baseId);
            if (base != null) {
                pairs.put(base, mask);
                // Only ores use position-dependent fading. Alias masks are ores too.
                if (path.startsWith("block/") && !path.endsWith("_ore_e")) selfLit.add(base);
            }
        });
        current = new OreMasks(Map.copyOf(pairs), Set.copyOf(selfLit), Map.copyOf(leaves), tileIndex(atlas, pairs));
        // Source-pack details and bundled near-only leaf textures use the
        // same sprite identification. The original cube remains rendered.
        System.out.println("[SofronPack] Near-leaf top/bottom sprites: " + leaves.size());
    }

    private static ByteBuffer tileIndex(SpriteLoader.Preparations atlas, Map<TextureAtlasSprite, TextureAtlasSprite> pairs) {
        if (pairs.isEmpty()) return allocate(16);
        int tile = Math.max(16, Math.max(atlas.width(), atlas.height()) / 128);
        int columns = Math.ceilDiv(atlas.width(), tile);
        var cells = new java.util.ArrayList<java.util.ArrayList<Integer>>(
            java.util.Collections.nCopies(columns * Math.ceilDiv(atlas.height(), tile), null));
        var sprites = java.util.List.copyOf(pairs.keySet());
        int descriptor = 0;
        for (var base : sprites) {
            int x0 = Math.round(base.getU0() * atlas.width()) / tile;
            int y0 = Math.round(base.getV0() * atlas.height()) / tile;
            int x1 = (Math.round(base.getU1() * atlas.width()) - 1) / tile;
            int y1 = (Math.round(base.getV1() * atlas.height()) - 1) / tile;
            for (int y=y0; y<=y1; y++) for (int x=x0; x<=x1; x++) {
                int index = y*columns+x;
                var list = cells.get(index);
                if (list == null) { list = new java.util.ArrayList<>(); cells.set(index, list); }
                list.add(descriptor);
            }
            descriptor++;
        }
        int shared = cells.stream().filter(list -> list != null && list.size() > 1)
            .mapToInt(java.util.List::size).sum();
        int next = 1 + cells.size();
        ByteBuffer data = allocate(16*(next + 2*shared));
        data.putInt(tile).putInt(columns).putLong(0L);
        for (var list : cells) {
            if (list == null) {
                data.putLong(0L).putLong(0L);
            } else if (list.size() == 1) {
                var base = sprites.get(list.get(0));
                putTransform(data, base, pairs.get(base));
            } else {
                data.putInt(-list.size()).putInt(next).putLong(0L);
                next += 2*list.size();
            }
        }
        for (var list : cells) {
            if (list == null || list.size() < 2) continue;
            for (int id : list) {
                var base = sprites.get(id);
                putRect(data, base);
                putTransform(data, base, pairs.get(base));
            }
        }
        return data.flip().asReadOnlyBuffer();
    }

    private static void putTransform(ByteBuffer data, TextureAtlasSprite base, TextureAtlasSprite mask) {
        float sx = (mask.getU1()-mask.getU0()) / (base.getU1()-base.getU0());
        float sy = (mask.getV1()-mask.getV0()) / (base.getV1()-base.getV0());
        data.putFloat(sx).putFloat(sy).putFloat(mask.getU0()-sx*base.getU0())
            .putFloat(mask.getV0()-sy*base.getV0());
    }

    private static ByteBuffer allocate(int size) {
        return ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder());
    }

    private static void putRect(ByteBuffer data, TextureAtlasSprite sprite) {
        data.putFloat(sprite.getU0()).putFloat(sprite.getV0());
        data.putFloat(sprite.getU1()).putFloat(sprite.getV1());
    }
}

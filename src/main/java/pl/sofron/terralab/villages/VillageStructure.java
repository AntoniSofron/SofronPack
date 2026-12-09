package pl.sofron.terralab.villages;

import com.mojang.serialization.MapCodec;
import java.util.ArrayList;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.*;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.level.levelgen.structure.pools.*;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;

public final class VillageStructure extends Structure {
    private static final MapCodec<VillageStructure> CODEC = simpleCodec(VillageStructure::new);
    private static final StructureType<VillageStructure> TYPE = () -> CODEC;
    private static final String PREFIX = "sofronpack:village/plains/";
    private static final String VILLAGER = "minecraft:village/plains/villagers/unemployed";

    public static void register() {
        Registry.register(BuiltInRegistries.STRUCTURE_PIECE, Identifier.parse("sofronpack:village_ground"), VillageGround.TYPE);
        Registry.register(BuiltInRegistries.STRUCTURE_TYPE, Identifier.parse("sofronpack:village"), TYPE);
        ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> {
            if (!generated) return;
            for (var start : chunk.getAllStarts().values()) {
                if (!(start.getStructure() instanceof VillageStructure) || start.getPieces().isEmpty()) continue;
                int x=chunk.getPos().getMiddleBlockX(), z=chunk.getPos().getMiddleBlockZ();
                for (var piece : start.getPieces()) {
                    var box=piece.getBoundingBox();
                    // The 15x15 fountain is centered inside its start chunk in every rotation.
                    if (!(piece instanceof PoolElementStructurePiece) || box.minX()!=x-7 || box.maxX()!=x+7
                            || box.minZ()!=z-7 || box.maxZ()!=z+7 || box.getYSpan()!=4) continue;
                    // Neighboring chunks may extend ore veins across the boundary after
                    // this chunk's decoration pass. Finalize the authored stone squares once.
                    var pos=new BlockPos.MutableBlockPos();
                    for (int dz=-6; dz<=6; dz++) for (int dx=-6; dx<=6; dx++) {
                        if (((dx+dz)&1)==0) continue;
                        pos.set(x+dx,box.minY(),z+dz);
                        if (!chunk.getBlockState(pos).is(Blocks.STONE))
                            level.setBlock(pos,Blocks.STONE.defaultBlockState(),2);
                    }
                    break;
                }
            }
        });
    }
    private VillageStructure(StructureSettings settings) { super(settings); }
    @Override public StructureType<?> type() { return TYPE; }

    private static int height(GenerationContext c, int x, int z) {
        return c.chunkGenerator().getFirstOccupiedHeight(x,z,Heightmap.Types.OCEAN_FLOOR_WG,c.heightAccessor(),c.randomState());
    }

    @Override protected Optional<GenerationStub> findGenerationPoint(GenerationContext c) {
        int x = c.chunkPos().getMiddleBlockX(), z = c.chunkPos().getMiddleBlockZ();
        int y = height(c,x,z);
        if (y < c.chunkGenerator().getSeaLevel() || y > 200) return Optional.empty();
        var center = new BlockPos(x,y,z);
        var layout = new Layout(c, center, Rotation.getRandom(c.random()));
        // These four plaza corners are always sampled by fitsTerrain. Reject
        // unsuitable sites before resolving templates and constructing roads.
        for (int dx : new int[]{-7,7}) for (int dz : new int[]{-7,7})
            if (!layout.suitable(x+dx,z+dz)) return Optional.empty();
        layout.plan();
        if (!layout.fitsTerrain()) return Optional.empty();
        return Optional.of(new GenerationStub(center, layout::addTo));
    }

    private static final class Layout {
        final GenerationContext context;
        final BlockPos center;
        final Rotation orientation;
        final List<PoolElementStructurePiece> buildings = new ArrayList<>();
        final List<VillageGround> ground = new ArrayList<>();

        final Long2IntOpenHashMap heights = new Long2IntOpenHashMap();
        final Long2IntOpenHashMap samples = new Long2IntOpenHashMap();
        final VillageGrade grade = new VillageGrade(this::terrain);
        final LongOpenHashSet paths = new LongOpenHashSet();

        static long key(int x,int z) { return ((long)x<<32)|Integer.toUnsignedLong(z); }

        int sample(int x,int z) {
            long key=key(x,z);
            int value=samples.get(key);
            if (value!=Integer.MIN_VALUE) return value;
            BlockPos pos=position(x,0,z);
            value=terrainHeight(pos.getX(),pos.getZ())-center.getY();
            samples.put(key,value);
            return value;
        }

        int terrainHeight(int x,int z) {
            long key=key(x,z);
            int y=heights.get(key);
            if (y!=Integer.MIN_VALUE) return y;
            y=height(context,x,z);
            heights.put(key,y);
            return y;
        }

        boolean suitable(int x,int z) {
            int h=terrainHeight(x,z);
            return h>=context.chunkGenerator().getSeaLevel() && Math.abs(h-center.getY())<=4;
        }

        int terrain(int x,int z) {
            int a=x & ~7, b=z & ~7, dx=x-a, dz=z-b;
            return Math.round(((8-dz)*((8-dx)*sample(a,b)+dx*sample(a+8,b))
                    + dz*((8-dx)*sample(a,b+8)+dx*sample(a+8,b+8)))/64f);
        }

        Layout(GenerationContext context, BlockPos center, Rotation orientation) {
            samples.defaultReturnValue(Integer.MIN_VALUE);
            heights.defaultReturnValue(Integer.MIN_VALUE);
            this.context = context;
            this.center = center;
            this.orientation = orientation;
        }

        BlockPos position(int x, int y, int z) {
            return center.offset(new BlockPos(x,y,z).rotate(orientation));
        }

        void add(String id, BlockPos origin, Rotation rotation) {
            var manager = context.structureTemplateManager();
            var element = StructurePoolElement.single(id).apply(StructureTemplatePool.Projection.RIGID);
            buildings.add(new PoolElementStructurePiece(manager,element,origin,1,rotation,
                    element.getBoundingBox(manager,origin,rotation),LiquidSettings.IGNORE_WATERLOGGING));
        }

        final List<Runnable> placements=new ArrayList<>();

        int lot(String name, int x, int y, int z, Rotation local) {
            var element=StructurePoolElement.single(PREFIX+name).apply(StructureTemplatePool.Projection.RIGID);
            var footprint=element.getBoundingBox(context.structureTemplateManager(),new BlockPos(x,0,z),local);
            int pad=grade.addPad(footprint.minX(),footprint.minZ(),footprint.maxX(),footprint.maxZ());
            placements.add(() -> {
                add(PREFIX + name, position(x,y+grade.level(pad),z), orientation.getRotated(local));
                var box=buildings.getLast().getBoundingBox();
                int support=box.minY()-1;
                ground.add(new VillageGround(new BlockPos(box.minX(),support,box.minZ()),
                        new BlockPos(box.maxX(),support,box.maxZ()), VillageGround.Surface.FOUNDATION, Direction.NORTH));
                if (name.startsWith("house")) {
                    Rotation facing=orientation.getRotated(local);
                    // The one-block margin holds torches beyond the footprint of the walls.
                    BlockPos origin=position(x,y+grade.level(pad),z).offset(new BlockPos(-1,4,-1).rotate(facing));
                    add(PREFIX+"exterior_torches/"+name,origin,facing);
                }
            });
            return pad;
        }

        void resident(int x,int y,int z) {
            add(VILLAGER,position(x,y,z),orientation);
        }

        private record House(String model, int x, int y, int z, Rotation rotation, int residentX, int residentZ) {}

        private static final List<House> HOUSES = List.of(
                new House("house", -17,0,-10, Rotation.NONE, -16,-8),
                new House("house_corner_alt", -18,0,-18, Rotation.NONE, -16,-16),
                new House("house_corner", -12,0,19, Rotation.CLOCKWISE_180, -18,15),
                new House("house_farm", -1,0,13, Rotation.CLOCKWISE_90, -5,12),
                new House("house_farm_alt", 9,0,13, Rotation.CLOCKWISE_90, 7,14),
                new House("house", 17,0,10, Rotation.CLOCKWISE_180, 16,8));

        private record Farm(String model, int x, int z) {}
        private static final List<Farm> FARMS = List.of(
                new Farm("wheat_farm", 18,19),
                new Farm("potato_carrot_farm", 18,-4),
                new Farm("potato_carrot_farm", 28,-4));

        private <T> List<T> selectLots(List<T> candidates, int minimum) {
            return takeLots(candidates, minimum + context.random().nextInt(candidates.size() - minimum + 1));
        }

        private <T> List<T> takeLots(List<T> candidates, int count) {
            var available = new ArrayList<>(candidates);
            for (int i = 0; i < count; i++) {
                java.util.Collections.swap(available, i, i + context.random().nextInt(available.size()-i));
            }
            return available.subList(0,count);
        }

        private record StreetHouse(String model, int entranceX, int doorOffset, boolean north) {}

        private static final List<StreetHouse> WEST_STREET = List.of(
                new StreetHouse("house", -26, 2, true),
                new StreetHouse("house_farm", -26, 4, false),
                new StreetHouse("house_farm_alt", -36, 2, true),
                new StreetHouse("house", -36, 2, false),
                new StreetHouse("house", -46, 2, true),
                new StreetHouse("house_farm_alt", -46, 2, false));

        void westStreet(int count) {
            int end = -10;
            for (StreetHouse site : takeLots(WEST_STREET, count)) {
                int side = site.north ? -1 : 1;
                boolean plain = site.model.equals("house");
                // The plain house opens toward local +X, the garden houses toward -X.
                boolean clockwise = plain == site.north;
                Rotation rotation = clockwise ? Rotation.CLOCKWISE_90 : Rotation.COUNTERCLOCKWISE_90;
                int x = site.entranceX + (clockwise ? site.doorOffset : -site.doorOffset);
                int z = side * (plain ? 8 : 4);
                int pad = lot(site.model, x, 0, z, rotation);
                placements.add(() -> resident(site.entranceX, grade.level(pad)+1, side*5));
                road(site.entranceX, Math.min(0,side*3), site.entranceX, Math.max(0,side*3));
                end = Math.min(end, site.entranceX);
            }
            road(end,-1,-10,1);
        }

        void plan() {
            // Local ground level is zero. Align each doorway or farm gate with the ring or a spur.
            lot("square_fountain",-7,0,-7,Rotation.NONE);
            lot("church",12,0,-39,Rotation.CLOCKWISE_90);
            for (int z=-10; z<=10; z++) for (int x=-10; x<=10; x++)
                if (Math.max(Math.abs(x),Math.abs(z))>=8) paths.add(key(x,z));
            road(10,-1,32,1);
            road(-1,-13,1,-10); // church front steps
            List<House> centralHouses=selectLots(HOUSES, 3);
            for (House house : centralHouses) {
                int pad=lot(house.model, house.x, house.y, house.z, house.rotation);
                placements.add(() -> resident(house.residentX, grade.level(pad)+1, house.residentZ));
                switch (house.model) {
                    case "house" -> road(Math.min(house.residentX,0),house.residentZ,
                            Math.max(house.residentX,0),house.residentZ);
                    case "house_corner" -> {
                        road(-12,13,-10,13);
                        road(-11,10,-10,13);
                    }
                    case "house_corner_alt" -> {
                        road(-11,-20,-10,-10);
                        road(-16,-20,-10,-19);
                    }
                    case "house_farm" -> {
                        road(-5,10,-5,13);
                    }
                    case "house_farm_alt" -> {
                        road(7,10,7,13);
                    }
                }
            }
            westStreet(centralHouses.size());
            for (Farm farm : selectLots(FARMS, 1)) {
                lot(farm.model, farm.x, 0, farm.z, Rotation.COUNTERCLOCKWISE_90);
                road(farm.x+4,Math.min(0,farm.z),farm.x+4,farm.z>0 ? 4 : 0);
            }
            lot("plain_well",33,-4,-2,Rotation.NONE);
            grade.resolve();
            placements.forEach(Runnable::run);
            for (int x : new int[]{-5,5}) for (int z : new int[]{-5,5}) {
                int model=1+context.random().nextInt(2);
                var rotation=orientation.getRotated(Rotation.getRandom(context.random()));
                var trunk=new BlockPos(6,0,model==1 ? 6 : 7).rotate(rotation);
                add(PREFIX+"large_oak_"+model,position(x,2,z).subtract(trunk),rotation);
            }
            roads();
        }

        void road(int x0,int z0,int x1,int z1) {
            for (int x=x0; x<=x1; x++) for (int z=z0; z<=z1; z++) paths.add(key(x,z));
        }

        VillageGround.Surface paving(int x,int z,int level) {
            if (grade.occupied(x,z)) return null;
            boolean slab=(level & 1)!=0;
            if (paths.contains(key(x,z))) return slab ? VillageGround.Surface.SLAB : VillageGround.Surface.PATH;
            for (int dx=-1; dx<=1; dx++) for (int dz=-1; dz<=1; dz++) {
                if (paths.contains(key(x+dx,z+dz))) return slab ? VillageGround.Surface.CURB_SLAB : VillageGround.Surface.CURB;
            }
            return null;
        }

        void roads() {
            int minX=-48, minZ=-22, width=83, depth=39;
            int[][] levels=grade.roadLevels(minX,minZ,width,depth);
            for (int row=0; row<depth; row++) {
                int z=minZ+row;
                for (int col=0; col<width;) {
                    int start=col, level=levels[row][col++];
                    var material=paving(minX+start,z,level);
                    while (col<width && levels[row][col]==level && paving(minX+col,z,level)==material) col++;
                    if (material!=null) {
                        int y=Math.floorDiv(level+1,2);
                        ground.add(new VillageGround(position(minX+start,y,z),position(minX+col-1,y,z),material,Direction.NORTH));
                    }
                }
            }
        }

        boolean fitsTerrain() {
            for (var strip : ground) {
                var box = strip.getBoundingBox();
                for (int x=box.minX();; x=Math.min(x+5,box.maxX())) {
                    for (int z=box.minZ();; z=Math.min(z+5,box.maxZ())) {
                        if (!suitable(x,z)) return false;
                        if (z==box.maxZ()) break;
                    }
                    if (x==box.maxX()) break;
                }
            }
            return true;
        }

        void addTo(StructurePiecesBuilder builder) {
            ground.forEach(builder::addPiece);
            buildings.forEach(builder::addPiece);
        }
    }
}

package smp.carpet428.exploration;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.GZIPInputStream;
import java.util.zip.InflaterInputStream;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.LevelResource;
import smp.carpet428.Carpet428;
import smp.carpet428.network.ExplorationMapTilePayload;

/** Reads saved chunk NBT on one background thread. It never asks the world to load or generate a chunk. */
public final class ExplorationMapService {
    private static final int TILE_BLOCKS=128, TILE_CHUNKS=8;
    private static final ExecutorService WORKER=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"428 map tiles");t.setDaemon(true);return t;});
    private static final Map<TileKey,int[]> CACHE=new ConcurrentHashMap<>();
    private static final Map<TileKey,Boolean> IN_FLIGHT=new ConcurrentHashMap<>();
    private ExplorationMapService() {}
    /** Vacía la caché en RAM al parar el servidor: es estática y la clave no lleva el mundo, así que al cambiar de mundo en la misma partida se veían trozos del anterior. */
    public static void onServerStopped(){CACHE.clear();IN_FLIGHT.clear();}
    /** Clears only one dimension's map cache, both RAM and the world's persistent cache directory. */
    public static void clearTile(MinecraftServer server, String dimension, int rx, int rz) {
        String dim = normalizeDimension(dimension); if (dim == null) return;
        CACHE.remove(new TileKey(dim, rx, rz));
        Path file = server.getWorldPath(LevelResource.ROOT).resolve("data/carpet428_map_cache").resolve(dim.replace(':', '_')).resolve(rx + "_" + rz + ".bin");
        try { Files.deleteIfExists(file); } catch (IOException ignored) {}
    }
    public static int clearCache(MinecraftServer server,String requestedDimension){
        String dimension=normalizeDimension(requestedDimension);if(dimension==null)return -1;
        CACHE.keySet().removeIf(key->key.dimension.equals(dimension));
        Path directory=server.getWorldPath(LevelResource.ROOT).resolve("data/carpet428_map_cache").resolve(dimension.replace(':','_'));
        if(!Files.isDirectory(directory))return 0;
        try(Stream<Path> paths=Files.walk(directory)){List<Path> all=paths.sorted(Comparator.reverseOrder()).toList();for(Path path:all)Files.deleteIfExists(path);return all.size();}catch(IOException ignored){return -1;}
    }
    public static void request(MinecraftServer server,ServerPlayer player,String dimension,int rx,int rz){
        if(!validDimension(dimension)||Math.abs(rx)>1_000_000||Math.abs(rz)>1_000_000)return;
        TileKey key=new TileKey(dimension,rx,rz);int[] cached=CACHE.get(key);if(cached!=null){send(player,key,cached);return;}
        if(IN_FLIGHT.putIfAbsent(key,Boolean.TRUE)!=null)return;
        CompletableFuture.supplyAsync(()->readTile(server,key),WORKER).whenComplete((colors,error)->server.execute(()->{IN_FLIGHT.remove(key);if(error!=null)return;CACHE.put(key,colors);send(player,key,colors);}));
    }
    private static void send(ServerPlayer player,TileKey key,int[] colors){if(player.connection!=null&&ServerPlayNetworking.canSend(player,ExplorationMapTilePayload.ID))ServerPlayNetworking.send(player,new ExplorationMapTilePayload(key.dimension,key.x,key.z,colors));}
    private static boolean validDimension(String d){return "minecraft:overworld".equals(d)||"minecraft:the_nether".equals(d)||"minecraft:the_end".equals(d);}
    private static String normalizeDimension(String dimension){return switch(dimension){case "overworld","minecraft:overworld"->"minecraft:overworld";case "nether","minecraft:the_nether"->"minecraft:the_nether";case "end","minecraft:the_end"->"minecraft:the_end";default->null;};}
    private static int[] readTile(MinecraftServer server,TileKey key){
        int[] colors=new int[TILE_BLOCKS*TILE_BLOCKS];Path root=server.getWorldPath(LevelResource.ROOT);Path dir=regionDir(root,key.dimension);
        int startChunkX=key.x*TILE_CHUNKS,startChunkZ=key.z*TILE_CHUNKS,regionX=Math.floorDiv(startChunkX,32),regionZ=Math.floorDiv(startChunkZ,32);Path region=dir.resolve("r."+regionX+"."+regionZ+".mca");if(!Files.isRegularFile(region))return colors;long stamp=sourceStamp(region);Path cache=root.resolve("data/carpet428_map_cache").resolve(key.dimension.replace(':','_')).resolve(key.x+"_"+key.z+".bin");int[] cached=readCache(cache,stamp);if(cached!=null)return cached;
        Tile tile=new Tile(colors,server);
        try(RandomAccessFile file=new RandomAccessFile(region.toFile(),"r")){for(int z=0;z<TILE_CHUNKS;z++)for(int x=0;x<TILE_CHUNKS;x++){CompoundTag nbt=readChunk(file,region,startChunkX+x,startChunkZ+z);if(nbt!=null)renderChunk(nbt,key.dimension,tile,x*16,z*16);}}catch(IOException ignored){}
        relief(tile);if(stamp==sourceStamp(region))writeCache(cache,stamp,colors);return colors;
    }
    /** Carpeta de regiones: 26.x usa dimensions/<ns>/<nombre>/region; los mundos antiguos, region, DIM-1 y DIM1. */
    static Path regionDir(Path root,String dimension){
        int colon=dimension.indexOf(':');
        Path modern=root.resolve("dimensions").resolve(dimension.substring(0,colon)).resolve(dimension.substring(colon+1)).resolve("region");
        if(Files.isDirectory(modern))return modern;
        return switch(dimension){case "minecraft:the_nether"->root.resolve("DIM-1/region");case "minecraft:the_end"->root.resolve("DIM1/region");default->root.resolve("region");};
    }
    private static long sourceStamp(Path source){try{return Files.getLastModifiedTime(source).toMillis()^Files.size(source)^0x4D415036L;}catch(IOException ignored){return Long.MIN_VALUE;}}
    private static int[] readCache(Path cache,long stamp){try(DataInputStream input=new DataInputStream(Files.newInputStream(cache))){if(input.readLong()!=cacheStamp(stamp))return null;int[] colors=new int[TILE_BLOCKS*TILE_BLOCKS];for(int i=0;i<colors.length;i++)colors[i]=input.readInt();return colors;}catch(IOException ignored){return null;}}
    /** Sube CACHE_FORMAT cuando cambie cómo se pinta un trozo: así se repinta lo que ya estaba en caché. */
    private static final long CACHE_FORMAT=2;
    private static long cacheStamp(long stamp){return stamp^(CACHE_FORMAT*0x9E3779B97F4A7C15L);}
    private static void writeCache(Path cache,long stamp,int[] colors){try{Files.createDirectories(cache.getParent());try(DataOutputStream output=new DataOutputStream(Files.newOutputStream(cache))){output.writeLong(cacheStamp(stamp));for(int color:colors)output.writeInt(color);}}catch(IOException ignored){}}
    private static CompoundTag readChunk(RandomAccessFile file,Path region,int chunkX,int chunkZ)throws IOException{
        int localX=Math.floorMod(chunkX,32),localZ=Math.floorMod(chunkZ,32);file.seek((localX+localZ*32L)*4);int location=file.readInt();int sector=location>>>8;if(sector<2)return null;file.seek(sector*4096L);int length=file.readInt();if(length<2||length>1_048_576)return null;int version=file.readUnsignedByte();byte[] data=new byte[length-1];file.readFully(data);int compression=version&0x7F;InputStream raw;
        if((version&0x80)!=0){Path external=region.resolveSibling("c."+chunkX+"."+chunkZ+".mcc");if(!Files.isRegularFile(external))return null;raw=Files.newInputStream(external);}else raw=new ByteArrayInputStream(data);
        try(raw;InputStream decoded=switch(compression){case 1->new GZIPInputStream(raw);case 2->new InflaterInputStream(raw);case 3->raw;default->null;}){return decoded==null?null:NbtIo.read(new DataInputStream(decoded));}
    }
    /** Colores sin relieve, alturas y qué píxeles son agua de un trozo de 128×128 bloques. */
    private static final class Tile {
        final int[] colors; final int[] heights=new int[TILE_BLOCKS*TILE_BLOCKS]; final boolean[] water=new boolean[TILE_BLOCKS*TILE_BLOCKS];
        final Registry<Biome> biomes;
        Tile(int[] colors,MinecraftServer server){this.colors=colors;java.util.Arrays.fill(heights,Integer.MIN_VALUE);Registry<Biome> b=null;try{b=server.registryAccess().lookupOrThrow(Registries.BIOME);}catch(Exception ignored){}biomes=b;}
    }

    private static void renderChunk(CompoundTag chunk,String dimension,Tile tile,int offsetX,int offsetZ){
        try{
            long[] heights=chunk.getCompound("Heightmaps").flatMap(h->h.getLongArray("WORLD_SURFACE")).orElse(null);ListTag sections=chunk.getList("sections").orElse(null);if(heights==null||sections==null)return;
            boolean scanSections="minecraft:the_nether".equals(dimension)||"minecraft:the_end".equals(dimension);
            int baseX=chunk.getInt("xPos").orElse(0)*16,baseZ=chunk.getInt("zPos").orElse(0)*16;
            for(int z=0;z<16;z++)for(int x=0;x<16;x++){
                Surface surface=scanSections?highestSurface(sections,x,z):topSurface(sections,height(heights,x+z*16)-64,x,z);
                if(air(surface.block))continue;
                int index=(offsetZ+z)*TILE_BLOCKS+offsetX+x;
                tile.heights[index]=surface.y;
                Biome biome=biomeAt(tile.biomes,sections,x,surface.y,z);
                if(isWater(surface.block)){
                    int depth=0;String floor="minecraft:stone";int floorY=surface.y;
                    for(int y=surface.y-1;y>=surface.y-40;y--){String b=topBlock(sections,y,x,z);if(isWater(b)||air(b)){depth++;continue;}floor=b;floorY=y;break;}
                    int floorColor=blockColor(floor,biomeAt(tile.biomes,sections,x,floorY,z),baseX+x,baseZ+z);
                    int waterColor=biome!=null?biome.getWaterColor():0x3F76E4;
                    double a=Math.min(0.94,0.52+depth*0.045);
                    tile.colors[index]=0xFF000000|mix(floorColor,mix(waterColor,0x10204A,Math.min(0.5,depth/40.0)),a);
                    tile.water[index]=true;
                }else{
                    tile.colors[index]=0xFF000000|blockColor(surface.block,biome,baseX+x,baseZ+z);
                }
            }
        }catch(Exception ignored){}
    }

    /** Luz desde el noroeste según la pendiente, como los mapas tipo Xaero, más un leve tono por altura. */
    private static void relief(Tile tile){
        int n=TILE_BLOCKS;int[] out=tile.colors.clone();
        for(int z=0;z<n;z++)for(int x=0;x<n;x++){
            int i=z*n+x;int h=tile.heights[i];if(h==Integer.MIN_VALUE)continue;
            double factor=1+Math.max(-14,Math.min(14,(h-64)/2))*0.006;
            if(!tile.water[i]){
                int west=heightOr(tile,x-1,z,x+1,z,h,true),north=heightOr(tile,x,z-1,x,z+1,h,true);
                int slope=(h-west)+(h-north);
                factor+=Math.max(-6,Math.min(6,slope))*0.055;
            }else{
                // Orillas: el agua junto a tierra más alta se oscurece un poco.
                int west=heightOr(tile,x-1,z,x+1,z,h,false),north=heightOr(tile,x,z-1,x,z+1,h,false);
                if(west>h||north>h)factor-=0.08;
            }
            out[i]=0xFF000000|scale(tile.colors[i]&0xFFFFFF,factor);
        }
        System.arraycopy(out,0,tile.colors,0,out.length);
    }

    /** Altura del vecino; en el borde del trozo se usa el del otro lado (reflejado) para no dejar costuras. */
    private static int heightOr(Tile tile,int x,int z,int mx,int mz,int fallback,boolean mirror){
        int n=TILE_BLOCKS;
        if(x>=0&&z>=0&&x<n&&z<n){int h=tile.heights[z*n+x];return h==Integer.MIN_VALUE?fallback:h;}
        if(!mirror||mx<0||mz<0||mx>=n||mz>=n)return fallback;
        int h=tile.heights[mz*n+mx];return h==Integer.MIN_VALUE?fallback:2*fallback-h;
    }

    private static Surface topSurface(ListTag sections,int y,int x,int z){
        for(int current=y;current>=y-24;current--){String block=topBlock(sections,current,x,z);if(!air(block)&&!invisible(block))return new Surface(block,current);}
        return new Surface("minecraft:stone",y);
    }

    private static boolean isWater(String b){return b.equals("minecraft:water")||b.equals("minecraft:bubble_column")||b.equals("minecraft:kelp")||b.equals("minecraft:kelp_plant")||b.equals("minecraft:seagrass")||b.equals("minecraft:tall_seagrass");}
    private static boolean invisible(String b){return b.equals("minecraft:barrier")||b.equals("minecraft:light")||b.equals("minecraft:structure_void")||b.endsWith("glass_pane")||b.equals("minecraft:glass");}

    private static int blockColor(String block,Biome biome,int wx,int wz){
        String path=block.substring(block.indexOf(':')+1);
        if(biome!=null){
            if(path.equals("grass_block")||path.equals("short_grass")||path.equals("tall_grass")||path.equals("fern")||path.equals("large_fern")||path.equals("sugar_cane"))
                return mix(biome.getGrassColor(wx,wz),0x000000,0.12);
            if(path.equals("vine")||path.equals("oak_leaves")||path.equals("jungle_leaves")||path.equals("acacia_leaves")||path.equals("dark_oak_leaves")||path.equals("mangrove_leaves"))
                return mix(biome.getFoliageColor(),0x000000,0.22);
        }
        if(path.equals("spruce_leaves"))return 0x4F7A4F;
        if(path.equals("birch_leaves"))return 0x6D8F48;
        int rgb;
        try{MapColor mc=BuiltInRegistries.BLOCK.getValue(Identifier.parse(block)).defaultMapColor();rgb=mc==MapColor.NONE?0x7E7E7E:mc.col;}catch(Exception ignored){rgb=0x7E7E7E;}
        // Variación mínima por bloque para que las superficies grandes no sean planas.
        int noise=(int)((wx*73856093L^wz*19349663L)&7)-3;
        return scale(rgb,1+noise*0.012);
    }

    private static Biome biomeAt(Registry<Biome> registry,ListTag sections,int x,int y,int z){
        if(registry==null)return null;
        try{
            for(int i=0;i<sections.size();i++){
                CompoundTag section=sections.getCompound(i).orElse(null);
                if(section==null||section.getByte("Y").orElse((byte)0)!=(byte)Math.floorDiv(y,16))continue;
                CompoundTag b=section.getCompound("biomes").orElse(null);if(b==null)return null;
                ListTag palette=b.getList("palette").orElse(null);if(palette==null||palette.isEmpty())return null;
                int pi=0;
                if(palette.size()>1){long[] data=b.getLongArray("data").orElse(new long[0]);int bits=32-Integer.numberOfLeadingZeros(palette.size()-1),per=64/bits;int index=(Math.floorMod(y,16)>>2)*16+(z>>2)*4+(x>>2),slot=index/per;if(slot<data.length)pi=(int)((data[slot]>>>((index%per)*bits))&((1L<<bits)-1));}
                String name=palette.getString(Math.min(pi,palette.size()-1)).orElse(null);
                return name==null?null:registry.getValue(Identifier.parse(name));
            }
        }catch(Exception ignored){}
        return null;
    }

    private static int mix(int a,int b,double t){
        int r=(int)Math.round((a>>16&255)*(1-t)+(b>>16&255)*t),g=(int)Math.round((a>>8&255)*(1-t)+(b>>8&255)*t),bl=(int)Math.round((a&255)*(1-t)+(b&255)*t);
        return (r<<16)|(g<<8)|bl;
    }

    private static int scale(int rgb,double f){
        int r=Math.max(0,Math.min(255,(int)Math.round((rgb>>16&255)*f))),g=Math.max(0,Math.min(255,(int)Math.round((rgb>>8&255)*f))),b=Math.max(0,Math.min(255,(int)Math.round((rgb&255)*f)));
        return (r<<16)|(g<<8)|b;
    }

    private static Surface highestSurface(ListTag sections,int x,int z){List<Section> ordered=new ArrayList<>();for(int i=0;i<sections.size();i++){CompoundTag section=sections.getCompound(i).orElse(null);if(section!=null)ordered.add(new Section(section,section.getByte("Y").orElse((byte)0)));}ordered.sort(Comparator.comparingInt(Section::y).reversed());for(Section section:ordered)for(int localY=15;localY>=0;localY--){String block=blockAt(section.data,localY,x,z);if(!air(block))return new Surface(block,section.y*16+localY);}return new Surface("minecraft:air",0);}
    private static boolean air(String block){return block.endsWith(":air")||block.endsWith(":cave_air")||block.endsWith(":void_air");}
    private static int height(long[] values,int index){int bits=Math.max(1,(values.length*64)/256),per=64/bits,slot=index/per;return slot>=values.length?63:(int)((values[slot]>>>((index%per)*bits))&((1L<<bits)-1))-1;}
    private static String topBlock(ListTag sections,int y,int x,int z){for(int i=0;i<sections.size();i++){CompoundTag section=sections.getCompound(i).orElse(null);if(section==null||section.getByte("Y").orElse((byte)0)!=(byte)Math.floorDiv(y,16))continue;return blockAt(section,Math.floorMod(y,16),x,z);}return "minecraft:air";}
    private static String blockAt(CompoundTag section,int localY,int x,int z){CompoundTag states=section.getCompound("block_states").orElse(null);if(states==null)return "minecraft:air";ListTag palette=states.getList("palette").orElse(null);if(palette==null||palette.isEmpty())return "minecraft:air";int index=localY*256+z*16+x,pi=0;if(palette.size()>1){long[] data=states.getLongArray("data").orElse(new long[0]);int bits=Math.max(4,32-Integer.numberOfLeadingZeros(palette.size()-1)),per=64/bits,slot=index/per;if(slot>=data.length)return "minecraft:air";pi=(int)((data[slot]>>>((index%per)*bits))&((1L<<bits)-1));}return pi>=palette.size()?"minecraft:air":paletteName(palette,pi);}
    /** Nombre del bloque de una entrada de paleta: 26.x guarda strings («minecraft:dirt»), antes era {Name:…}. */
    static String paletteName(ListTag palette,int index){String name=palette.getString(index).orElse(null);if(name==null)name=palette.getCompound(index).flatMap(p->p.getString("Name")).orElse("minecraft:air");int bracket=name.indexOf('[');return bracket<0?name:name.substring(0,bracket);}
    private record Surface(String block,int y){}
    private record Section(CompoundTag data,int y){}
    private record TileKey(String dimension,int x,int z){}
}

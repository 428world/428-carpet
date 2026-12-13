package smp.carpet428.motd;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import smp.carpet428.Carpet428;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** World-persistent public tasks shown in the MOTD overlay card. */
public final class MotdTaskStore {
    private static final Gson GSON=new GsonBuilder().setPrettyPrinting().create();
    private static final Type TYPE=new TypeToken<List<String>>(){}.getType();
    private static List<String> tasks=new ArrayList<>(); private static Path file;
    private MotdTaskStore(){}
    public static synchronized void load(MinecraftServer server){loadFrom(server.getWorldPath(LevelResource.ROOT).resolve("data").resolve("carpet428_motd_tasks.json"));}
    static synchronized void loadFrom(Path path){file=path;tasks=new ArrayList<>();try{if(Files.exists(file)){List<String> loaded=GSON.fromJson(Files.readString(file),TYPE);if(loaded!=null)for(String task:loaded)if(valid(task))tasks.add(task.strip());}}catch(Exception e){Carpet428.LOGGER.error("Could not load MOTD tasks",e);}}
    public static synchronized List<String> all(){return List.copyOf(tasks);}
    public static synchronized boolean add(String task){if(!valid(task)||tasks.size()>=64)return false;tasks.add(task.strip());save();return true;}
    public static synchronized boolean remove(int index){if(index<0||index>=tasks.size())return false;tasks.remove(index);save();return true;}
    public static synchronized void replaceAll(List<String> next){List<String> clean=new ArrayList<>();if(next!=null)for(String task:next){if(clean.size()>=64)break;if(valid(task))clean.add(task.strip());}tasks=clean;save();}
    private static boolean valid(String task){return task!=null&&!task.strip().isEmpty()&&task.strip().length()<=180&&task.indexOf('\u0000')<0;}
    private static void save(){if(file==null)return;try{Files.createDirectories(file.getParent());Files.writeString(file,GSON.toJson(tasks));}catch(Exception e){Carpet428.LOGGER.error("Could not save MOTD tasks",e);}}
}

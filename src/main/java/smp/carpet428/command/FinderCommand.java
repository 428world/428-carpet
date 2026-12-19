package smp.carpet428.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import smp.carpet428.Settings428;
import smp.carpet428.finder.FinderContainer;
import smp.carpet428.finder.FinderHints;
import smp.carpet428.finder.FinderItemNames;
import smp.carpet428.finder.FinderPlace;
import smp.carpet428.finder.FinderScanner;
import smp.carpet428.finder.FinderStore;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/** Native Finder commands. Areas are explicit: no hidden pos1/pos2 state. */
public final class FinderCommand {
    private static final String NEAR_ME = "near_me";
    private static final int NEAR_ME_RADIUS = 20;
    private FinderCommand() { }
    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(literal("find").requires(carpet.utils.CommandHelper.requireCondition(() -> Settings428.commandFinder))
            .then(argument("lugar", net.minecraft.commands.arguments.StringArgument.word()).suggests(Sugerencias428.servidor(FinderCommand::suggestQueryPlaces))
                .then(argument("texto", net.minecraft.commands.arguments.StringArgument.greedyString()).suggests(Sugerencias428.servidor((c, b) -> FinderItemNames.suggest(b.getRemaining(), b))).executes(c -> query(c, false)))));
        d.register(literal("count").requires(carpet.utils.CommandHelper.requireCondition(() -> Settings428.commandFinder))
            .then(argument("lugar", net.minecraft.commands.arguments.StringArgument.word()).suggests(Sugerencias428.servidor(FinderCommand::suggestQueryPlaces))
                .then(argument("texto", net.minecraft.commands.arguments.StringArgument.greedyString()).suggests(Sugerencias428.servidor((c, b) -> FinderItemNames.suggest(b.getRemaining(), b))).executes(c -> query(c, true)))));
        d.register(literal("findmark").requires(carpet.utils.CommandHelper.requireCondition(() -> Settings428.commandFinder))
            .then(argument("pos", BlockPosArgument.blockPos()).executes(FinderCommand::markOne)));
        // Crear y ver áreas es de todos; cambiar o borrar las que ya hay, solo de OP.
        d.register(literal("finder").requires(carpet.utils.CommandHelper.requireCondition(() -> Settings428.commandFinder))
            .then(literal("help").executes(FinderCommand::help))
            .then(literal("list").executes(FinderCommand::list))
            .then(literal("remove").requires(OP).then(argument("name",net.minecraft.commands.arguments.StringArgument.word()).suggests(Sugerencias428.servidor(FinderCommand::suggestStoredPlaces)).executes(FinderCommand::remove)))
            .then(literal("check").requires(OP).executes(c -> check(c,null)).then(argument("pos",BlockPosArgument.blockPos()).executes(c -> check(c,BlockPosArgument.getBlockPos(c,"pos")))))
            .then(literal("toggle-block").requires(OP).executes(c -> toggle(c,null)).then(argument("pos",BlockPosArgument.blockPos()).executes(c -> toggle(c,BlockPosArgument.getBlockPos(c,"pos")))))
            .then(literal("show_excludes").requires(OP).executes(FinderCommand::excludes))
            .then(literal("clean").requires(OP).executes(FinderCommand::clean))
            .then(literal("scan")
                .then(argument("coord1",BlockPosArgument.blockPos()).then(argument("coord2",BlockPosArgument.blockPos()).then(argument("name",net.minecraft.commands.arguments.StringArgument.word()).executes(FinderCommand::scan))))));
    }
    private static CompletableFuture<Suggestions> suggestQueryPlaces(CommandContext<CommandSourceStack> c, SuggestionsBuilder b){return SuggestionContext.suggest(Stream.concat(Stream.of(NEAR_ME),FinderStore.all().stream().map(p->p.name)),b);}
    private static CompletableFuture<Suggestions> suggestStoredPlaces(CommandContext<CommandSourceStack> c, SuggestionsBuilder b){return SuggestionContext.suggest(FinderStore.all().stream().map(p->p.name),b);}
    private static final java.util.function.Predicate<CommandSourceStack> OP=net.minecraft.commands.Commands.hasPermission(net.minecraft.commands.CommandPermissionLevels.LEVEL_GAMEMASTERS);
    private static int help(CommandContext<CommandSourceStack> c){feedback(c,"/finder scan <coord1> <coord2> <nombre>: crea un área"+(OP.test(c.getSource())?" o actualiza la que ya hay.":"."),ChatFormatting.GRAY);feedback(c,"/finder list: muestra las áreas registradas.",ChatFormatting.GRAY);if(OP.test(c.getSource()))feedback(c,"/finder check, toggle-block, show_excludes, clean y remove <nombre>: inspección y mantenimiento.",ChatFormatting.GRAY);feedback(c,"/find <lugar|near_me> <texto> y /count <lugar|near_me> <texto>: buscan en un área o a 20 bloques.",ChatFormatting.GRAY);return 1;}
    private static int scan(CommandContext<CommandSourceStack> c)throws CommandSyntaxException {
        String name=StringArgumentType.getString(c,"name"); if(!FinderStore.isValidName(name)){error(c,"Nombre inválido: usa solo letras (a-z, A-Z) y números (0-9), sin espacios ni símbolos.");return 0;}
        BlockPos a=BlockPosArgument.getBlockPos(c,"coord1"), b=BlockPosArgument.getBlockPos(c,"coord2"); ServerLevel world=c.getSource().getLevel();
        long volume=((long)Math.abs(a.getX()-b.getX())+1)*((long)Math.abs(a.getY()-b.getY())+1)*((long)Math.abs(a.getZ()-b.getZ())+1);
        if(volume>10_000_000L){error(c,"Región demasiado grande: "+volume+" bloques. Límite: 10000000.");return 0;}
        FinderPlace old=FinderStore.get(name); boolean op=OP.test(c.getSource());
        if(old!=null&&!op){error(c,"Ya existe el área "+old.name+": solo un OP puede cambiarla. Usa otro nombre.");return 0;}
        FinderPlace place=new FinderPlace(name,world.dimension(),a,b);
        if(old!=null){place.createdAt=old.createdAt;place.excluded.addAll(old.excluded);}
        if(place.chunks()>256){error(c,"Región demasiado grande: "+place.chunks()+" chunks. Límite: 256 (16x16).");return 0;}
        UUID requester=player(c)==null?null:player(c).getUUID();if(requester==null){error(c,"El escaneo debe iniciarlo un jugador.");return 0;}
        // Leer un área lejana obliga a cargar (o generar) su terreno: sin ser OP hay que estar cerca.
        if(!op&&!isLoaded(world,place)){error(c,"Acércate: todo el área tiene que estar cargada para escanearla.");return 0;}
        FinderStore.put(place);
        if(!FinderScanner.start(world,place,requester)){error(c,"Ya hay un scan activo para "+name+".");return 0;}
        feedback(c,"Scan iniciado: "+place.name+" §8| §f"+volume+" bloques §8| §f"+place.chunks()+" chunks.",ChatFormatting.GRAY);return 1;
    }
    private static boolean isLoaded(ServerLevel world,FinderPlace p){
        for(int cz=Math.floorDiv(p.minZ,16);cz<=Math.floorDiv(p.maxZ,16);cz++)for(int cx=Math.floorDiv(p.minX,16);cx<=Math.floorDiv(p.maxX,16);cx++)if(world.getChunkSource().getChunk(cx,cz,false)==null)return false;
        return true;
    }
    private static int list(CommandContext<CommandSourceStack> c){if(FinderStore.all().isEmpty()){feedback(c,"No hay lugares guardados. Usa /finder scan <coord1> <coord2> <nombre>.",ChatFormatting.GRAY);return 1;}feedback(c,"Lugares guardados:",ChatFormatting.GRAY);for(FinderPlace p:FinderStore.all()){boolean op=OP.test(c.getSource());String run="/finder scan "+p.minX+" "+p.minY+" "+p.minZ+" "+p.maxX+" "+p.maxY+" "+p.maxZ+" "+p.name;var line=Component.empty().append(Component.literal("• ").withStyle(ChatFormatting.DARK_GRAY)).append(Component.literal(p.name).withStyle(ChatFormatting.AQUA)).append(Component.literal(" | "+p.containers.size()+" contenedores | "+p.dimension).withStyle(ChatFormatting.GRAY));if(op)line.append(Component.literal(" [↻]").setStyle(Style.EMPTY.withColor(ChatFormatting.AQUA).withClickEvent(new ClickEvent.RunCommand(run)).withHoverEvent(new HoverEvent.ShowText(Component.literal("Actualizar este scan"))))).append(Component.literal(" [X]").setStyle(Style.EMPTY.withColor(ChatFormatting.RED).withClickEvent(new ClickEvent.RunCommand("/finder remove "+p.name)).withHoverEvent(new HoverEvent.ShowText(Component.literal("Eliminar este lugar")))));c.getSource().sendSuccess(()->line,false);}return 1;}
    private static int remove(CommandContext<CommandSourceStack> c){String n=StringArgumentType.getString(c,"name");if(!FinderStore.remove(n)){error(c,"No existe el lugar: "+n);return 0;}success(c,"Lugar eliminado: "+n);list(c);return 1;}
    private static int check(CommandContext<CommandSourceStack> c,BlockPos pos){ServerPlayer p=player(c);if(pos==null){if(p==null)return 0;pos=p.blockPosition().below();}String id=BuiltInRegistries.BLOCK.getKey(c.getSource().getLevel().getBlockState(pos).getBlock()).toString();boolean valid=FinderScanner.isStorage(id);FinderHints.flash(c.getSource().getLevel(),p,pos,valid);if(valid)success(c,"finder check §7["+pos.toShortString()+"]§f: entra como contenedor (§e"+id+"§f).");else error(c,"finder check §7["+pos.toShortString()+"]§f: no es un contenedor soportado (§e"+id+"§f).");return valid?1:0;}
    private static int toggle(CommandContext<CommandSourceStack> c,BlockPos pos){ServerPlayer p=player(c);if(pos==null){if(p==null)return 0;pos=p.blockPosition().below();}int changed=0;boolean excluded=false;for(FinderPlace place:FinderStore.all())if(place.belongsTo(c.getSource().getLevel().dimension())&&place.contains(pos)){String key=place.key(pos);excluded=place.excluded.add(key);if(!excluded)place.excluded.remove(key);changed++;}if(changed==0){error(c,"La posición no pertenece a ningún lugar.");return 0;}FinderStore.save();FinderHints.flash(c.getSource().getLevel(),p,pos,!excluded);if(excluded)feedback(c,"Bloque excluido de scan: §7["+pos.toShortString()+"]",ChatFormatting.YELLOW);else success(c,"Bloque removido de exclusión: §7["+pos.toShortString()+"]");return 1;}
    private static int excludes(CommandContext<CommandSourceStack> c){int n=0;for(FinderPlace p:FinderStore.all())if(!p.excluded.isEmpty()){feedback(c,p.name+": "+String.join("; ",p.excluded),ChatFormatting.GRAY);n+=p.excluded.size();}if(n==0)feedback(c,"No hay bloques excluidos.",ChatFormatting.GRAY);return 1;}
    private static int clean(CommandContext<CommandSourceStack> c){int removed=FinderHints.clean(c.getSource().getServer());if(removed>0)success(c,"Se eliminaron §e"+removed+"§f entidades block_display.");else feedback(c,"No se encontraron entidades block_display cargadas.",ChatFormatting.GRAY);return removed;}
    private static int query(CommandContext<CommandSourceStack> c,boolean count){String placeName=StringArgumentType.getString(c,"lugar");String raw=StringArgumentType.getString(c,"texto");String item=normalize(raw);if(item==null){error(c,"Ítem no válido: §e"+raw);return 0;}ServerPlayer player=player(c);FinderPlace p;if(NEAR_ME.equalsIgnoreCase(placeName)){if(player==null){error(c,"near_me solo puede usarlo un jugador.");return 0;}p=FinderScanner.scanAround(player.level(),player.blockPosition(),NEAR_ME_RADIUS);}else{p=FinderStore.get(placeName);if(p==null){error(c,"No existe el lugar: §e"+placeName);return 0;}if(!refreshForQuery(c,p))return 0;}int total=0,stacks=0,containers=0;List<BlockPos> found=new ArrayList<>();for(FinderContainer f:p.containers){int amount=f.items.getOrDefault(item,0);if(amount==0)continue;total+=amount;stacks+=f.stacks.getOrDefault(item,0);containers++;found.add(new BlockPos(f.x,f.y,f.z));if(!count)c.getSource().sendSuccess(()->Component.empty().append(Component.literal("• "+f.blockId.replace("minecraft:","")+" ").withStyle(ChatFormatting.WHITE)).append(Component.literal(f.x+", "+f.y+", "+f.z).withStyle(ChatFormatting.YELLOW)).append(Component.literal(" ("+amount+")").withStyle(ChatFormatting.GRAY)).setStyle(Style.EMPTY.withClickEvent(new ClickEvent.RunCommand("/findmark "+f.x+" "+f.y+" "+f.z)).withHoverEvent(new HoverEvent.ShowText(Component.literal("Clic: marcar solo este cofre.")))),false);}if(!count&&player!=null&&!found.isEmpty())FinderHints.mark(player,p,found);if(count)feedback(c,"§e"+item+"§7 en §b"+p.name+"§7: §f"+total+" items | §e"+stacks+" stacks",ChatFormatting.GRAY);else if(containers>0)success(c,"Coincidencias: §e"+containers+"§f. Ruta temporal marcada.");else feedback(c,"En §b"+p.name+"§7 no hay §f"+item+"§7.",ChatFormatting.GRAY);return 1;}
    /** Every query takes a fresh snapshot; Finder deliberately has no inventory cache. */
    /** Marca un solo cofre (el que se pulsa en la lista de /find). */
    private static int markOne(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {ServerPlayer p=player(c);if(p==null)return 0;BlockPos pos=BlockPosArgument.getBlockPos(c,"pos");FinderHints.mark(p,null,List.of(pos));success(c,"Marcado el cofre de §e"+pos.getX()+", "+pos.getY()+", "+pos.getZ()+"§f.");return 1;}
    private static boolean refreshForQuery(CommandContext<CommandSourceStack> c,FinderPlace place){ServerLevel world=c.getSource().getServer().getLevel(ResourceKey.create(Registries.DIMENSION,Identifier.parse(place.dimension)));if(world==null){error(c,"No se pudo abrir la dimensión de "+place.name+".");return false;}try{FinderScanner.refreshNow(world,place);return true;}catch(RuntimeException exception){error(c,"No se pudo actualizar Finder para "+place.name+".");return false;}}
    private static String normalize(String raw){return FinderItemNames.resolve(raw);}
    private static ServerPlayer player(CommandContext<CommandSourceStack> c){return c.getSource().getEntity() instanceof ServerPlayer p?p:null;}
    private static void feedback(CommandContext<CommandSourceStack> c,String text,ChatFormatting color){c.getSource().sendSuccess(()->Component.empty().append(Component.literal("[Finder] ").withStyle(ChatFormatting.DARK_GRAY)).append(Component.literal(text).withStyle(color)),false);}
    private static void success(CommandContext<CommandSourceStack> c,String text){c.getSource().sendSuccess(()->Component.empty().append(Component.literal("✔ ").withStyle(ChatFormatting.GREEN)).append(Component.literal(text).withStyle(ChatFormatting.WHITE)),false);}
    private static void error(CommandContext<CommandSourceStack> c,String text){c.getSource().sendSuccess(()->Component.empty().append(Component.literal("✖ ").withStyle(ChatFormatting.RED)).append(Component.literal(text).withStyle(ChatFormatting.WHITE)),false);}
}

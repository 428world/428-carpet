package smp.carpet428.client;

import com.google.gson.Gson;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import smp.carpet428.actions.CommandPack;
import smp.carpet428.network.CommandActionRunPayload;
import smp.carpet428.network.CommandPacksUpdatePayload;
import java.util.List;

final class CommandPacksRequest {
    private static final Gson GSON = new Gson();
    private CommandPacksRequest() { }
    static void save(List<CommandPack> packs) { ClientPlayNetworking.send(new CommandPacksUpdatePayload(GSON.toJson(packs))); }
    static void run(CommandPack pack) { ClientPlayNetworking.send(new CommandActionRunPayload(pack.id)); }
}

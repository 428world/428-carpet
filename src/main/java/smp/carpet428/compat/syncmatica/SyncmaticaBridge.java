package smp.carpet428.compat.syncmatica;

import ch.endte.syncmatica.Context;
import ch.endte.syncmatica.Feature;
import ch.endte.syncmatica.Syncmatica;
import ch.endte.syncmatica.communication.CommunicationManager;
import ch.endte.syncmatica.communication.ExchangeTarget;
import ch.endte.syncmatica.communication.FeatureSet;
import ch.endte.syncmatica.communication.ServerCommunicationManager;
import ch.endte.syncmatica.data.ServerPlacement;
import ch.endte.syncmatica.data.SyncmaticManager;
import ch.endte.syncmatica.extended_core.PlayerIdentifier;
import ch.endte.syncmatica.extended_core.SubRegionData;
import ch.endte.syncmatica.extended_core.SubRegionPlacementModification;
import ch.endte.syncmatica.network.PacketType;
import ch.endte.syncmatica.util.SyncmaticaUtil;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.storage.LevelResource;
import smp.carpet428.Carpet428;
import smp.carpet428.Settings428;
import smp.carpet428.materials.MaterialList;
import smp.carpet428.materials.MaterialsStore;
import smp.carpet428.network.MaterialsNetworking;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Sincroniza en ambos sentidos los placements de Syncmatica con los Proyectos (/projects).
 * <ul>
 *   <li>Placement nuevo en Syncmatica → se crea un proyecto con el mismo .litematic y posición.</li>
 *   <li>Proyecto con posición configurada → se comparte en Syncmatica.</li>
 *   <li>Mover/rotar/espejar (y subregiones) en un lado se refleja en el otro.</li>
 *   <li>Borrar en un lado borra en el otro. Resubir el .litematic de un proyecto lo recomparte.</li>
 * </ul>
 * Solo se carga si Syncmatica está instalado (ver {@link SyncmaticaCompat}).
 */
final class SyncmaticaBridge {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final int STARTUP_DELAY_TICKS = 100;
	private static final int INTERVAL_TICKS = 20;

	private static final class Link {
		String project;
		UUID placement;
		/** Firma (dimensión, posición, rotación, espejo, subregiones) en la que ambos lados coincidían. */
		String sig = "";
		long stampTime;
		long stampSize;
		transient boolean pending;

		Link() {}

		Link(String project, UUID placement) {
			this.project = project;
			this.placement = placement;
		}
	}

	private static final Map<String, Link> byProject = new LinkedHashMap<>();
	private static final Map<UUID, Link> byPlacement = new HashMap<>();
	private static final PairingTracker tracker = new PairingTracker();
	private static final Set<UUID> failedPlacements = new HashSet<>();
	private static final Set<String> failedProjects = new HashSet<>();
	/** Placements de no-OP ya avisados en modo "op" (para no repetir el aviso). */
	private static final Set<UUID> deniedPlacements = new HashSet<>();

	private static Field broadcastTargetsField;
	private static Path linksFile;
	/** Modo del tick anterior, para notar cuándo cambia. */
	private static Mode lastMode;
	private static boolean active;
	private static boolean dirty;
	private static int ticks;

	private SyncmaticaBridge() {}

	// ==================== Ciclo de vida ====================

	static void start(MinecraftServer server) {
		clear();
		linksFile = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve("carpet428_syncmatica_links.json");
		loadLinks();
		active = true;
		Carpet428.LOGGER.info("[428] Puente Syncmatica <-> Proyectos activo ({} enlaces guardados)", byProject.size());
	}

	static void stop() {
		if (active && dirty) saveLinks();
		active = false;
		clear();
	}

	private static void clear() {
		byProject.clear();
		byPlacement.clear();
		tracker.reset();
		failedPlacements.clear();
		failedProjects.clear();
		deniedPlacements.clear();
		SyncmaticaActors.clear();
		lastMode = null;
		dirty = false;
		ticks = 0;
	}

	/** Un jugador ha subido un Proyecto desde /projects, nuevo o encima de otro. */
	static void projectUploaded(String project) {
		if (!active) return;
		Link link = byProject.get(project);
		if (link != null) tracker.projectReuploaded(project, link.placement, existing());
	}

	static void tick(MinecraftServer server) {
		if (!active) return;
		// Las reglas se miran en cada tick: un off breve entre dos ciclos también cuenta.
		Mode mode = mode();
		boolean running = tracker.updateRules(mode != Mode.OFF, Settings428.commandProjects, SyncmaticaBridge::existing);
		if (mode != lastMode) {
			// Lo que un modo deniega, otro puede aceptarlo: el siguiente ciclo lo vuelve a evaluar.
			deniedPlacements.clear();
			lastMode = mode;
		}
		// Quién quitó un plano solo importa si está emparejado: se guarda hasta que se decida su baja.
		SyncmaticaActors.retainOnly(byPlacement.keySet());
		ticks++;
		if (ticks < STARTUP_DELAY_TICKS || ticks % INTERVAL_TICKS != 0) return;

		// Con Proyectos apagado tampoco se sube, borra ni mueve nada desde Syncmatica.
		if (!running) return;

		Context ctx = startedContext();
		if (ctx == null) return;

		Map<UUID, ServerPlacement> placements = sharedPlans(ctx);
		applyDecisions(server, ctx, placements);
		syncFromSyncmatica(server, ctx, placements);
		syncFromProjects(server, ctx, placements);

		if (dirty) saveLinks();
	}

	/** El contexto de servidor de Syncmatica, o null si aún no está listo. */
	private static Context startedContext() {
		Context ctx = Syncmatica.getContext(Syncmatica.SERVER_CONTEXT);
		if (ctx == null || !ctx.isServer() || !ctx.isStarted() || ctx.getSyncmaticManager() == null) return null;
		return ctx;
	}

	/** Lo que existe ahora en cada lado, o null si Syncmatica aún no está listo. */
	private static PairingTracker.Existing existing() {
		Context ctx = startedContext();
		if (ctx == null) return null;
		return new PairingTracker.Existing(sharedPlans(ctx).keySet(), existingProjects());
	}

	/** Copia de los Planos compartidos que hay ahora en Syncmatica, por id. */
	private static Map<UUID, ServerPlacement> sharedPlans(Context ctx) {
		Map<UUID, ServerPlacement> sharedPlans = new LinkedHashMap<>();
		for (ServerPlacement p : new ArrayList<>(ctx.getSyncmaticManager().getAll())) sharedPlans.put(p.getId(), p);
		return sharedPlans;
	}

	private static Set<String> existingProjects() {
		Set<String> projects = new HashSet<>();
		for (MaterialList list : MaterialsStore.all()) {
			if (isProject(list)) projects.add(list.name);
		}
		return projects;
	}

	/** Si cuenta como un Proyecto que existe: para el puente, uno sin .litematic es como si no estuviera. */
	private static boolean isProject(MaterialList list) {
		return list != null && list.name != null && list.hasSchematic;
	}

	// ==================== Emparejamientos rotos ====================

	/**
	 * Va antes que el resto del ciclo: lo que se suelta aquí, el mismo ciclo lo vuelve a emparejar
	 * o compartir si hace falta.
	 */
	private static void applyDecisions(MinecraftServer server, Context ctx, Map<UUID, ServerPlacement> placements) {
		List<PairingTracker.Pairing> pairings = new ArrayList<>();
		for (Link link : byProject.values()) {
			// También espera a una resubida desde /projects: si no, la baja borraría el archivo recién subido.
			boolean uploading = link.pending || MaterialsStore.isUploading(link.project);
			pairings.add(new PairingTracker.Pairing(link.project, link.placement, uploading));
		}
		PairingTracker.Existing existing = new PairingTracker.Existing(placements.keySet(), existingProjects());

		for (PairingTracker.Decision decision : tracker.decide(pairings, existing)) {
			Link link = byProject.get(decision.pairing().project());
			switch (decision.fate()) {
				case REMOVED_IN_SYNCMATICA -> removedInSyncmatica(server, link);
				case REMOVED_IN_PROJECTS -> removedInProjects(server, ctx, link, placements);
				case RELEASE -> {
					unlink(link);
					SyncmaticaActors.takeRemover(link.placement);
				}
				case WAIT -> { }
			}
		}
	}

	private static void removedInSyncmatica(MinecraftServer server, Link link) {
		unlink(link);
		GameProfile remover = SyncmaticaActors.takeRemover(link.placement);
		if (!allowed(server, remover)) {
			// Modo "op": el proyecto se queda y se vuelve a compartir.
			tell(server, remover, "Solo los OP pueden borrar proyectos desde Syncmatica: «" + link.project + "» se vuelve a compartir.");
			Carpet428.LOGGER.info("[428] {} quitó '{}' de Syncmatica sin ser OP; se recomparte", nameOf(remover), link.project);
			return;
		}
		MaterialsStore.delete(link.project);
		MaterialsNetworking.broadcastData(server);
		announce(server, nameOf(remover) + " quitó «" + link.project + "» de Syncmatica → borrado de Proyectos");
		Carpet428.LOGGER.info("[428] Proyecto '{}' borrado porque {} lo quitó de Syncmatica", link.project, nameOf(remover));
	}

	private static void removedInProjects(MinecraftServer server, Context ctx, Link link, Map<UUID, ServerPlacement> placements) {
		unlink(link);
		// Fuera también de este ciclo, o se volvería a añadir a Proyectos como un plano nuevo.
		ServerPlacement sp = placements.remove(link.placement);
		try {
			removeFromSyncmatica(ctx, sp);
			announce(server, "Proyecto «" + link.project + "» borrado → quitado de Syncmatica");
			Carpet428.LOGGER.info("[428] Plano compartido '{}' quitado de Syncmatica porque se borró el proyecto", sp.getName());
		} catch (Exception e) {
			Carpet428.LOGGER.error("[428] No se pudo quitar '{}' de Syncmatica", sp.getName(), e);
		}
	}

	// ==================== Syncmatica → Proyectos ====================

	private static void syncFromSyncmatica(MinecraftServer server, Context ctx, Map<UUID, ServerPlacement> placements) {
		for (ServerPlacement p : placements.values()) {
			UUID id = p.getId();
			Link link = byPlacement.get(id);
			try {
				if (link == null) {
					if (!failedPlacements.contains(id)) pullNewPlacement(server, ctx, p);
				} else if (!link.pending) {
					String sig = sigOf(p);
					if (!sig.equals(link.sig)) applyPlacementToProject(server, ctx, link, p, sig);
				}
			} catch (Exception e) {
				failedPlacements.add(id);
				Carpet428.LOGGER.error("[428] Syncmatica → Proyectos: fallo con el placement '{}'", p.getName(), e);
			}
		}
	}

	private static void pullNewPlacement(MinecraftServer server, Context ctx, ServerPlacement p) throws Exception {
		if (deniedPlacements.contains(p.getId())) return;
		if (!ctx.getFileStorage().getLocalState(p).isLocalFileReady()) return; // aún subiéndose
		GameProfile owner = profileOf(p.getOwner());
		if (!allowed(server, owner)) {
			deniedPlacements.add(p.getId());
			tell(server, owner, "«" + p.getName() + "» está en Syncmatica, pero solo los OP pueden añadir planos a Proyectos.");
			return;
		}
		Path file = ctx.getFileStorage().getLocalLitematic(p);
		if (file == null || !Files.isRegularFile(file)) return;

		String base = sanitizeName(p.getName());
		if (base.isEmpty()) base = "syncmatica";

		// ¿Ya existe un proyecto con ese nombre y exactamente el mismo archivo? Se enlazan sin duplicar.
		MaterialList existing = MaterialsStore.get(base);
		if (existing != null && existing.hasSchematic && !byProject.containsKey(base)) {
			byte[] projectBytes = MaterialsStore.readSchematicBytes(base);
			if (projectBytes != null && checksum(projectBytes).equals(p.getHash())) {
				Link link = new Link(base, p.getId());
				// Firma del proyecto: en el siguiente ciclo manda la posición de Syncmatica.
				link.sig = sigOf(existing.placement);
				recordStamp(link);
				putLink(link);
				announce(server, "«" + p.getName() + "» de Syncmatica enlazado con el proyecto «" + base + "»");
				Carpet428.LOGGER.info("[428] Placement de Syncmatica '{}' enlazado con el proyecto existente '{}'", p.getName(), base);
				return;
			}
		}

		String name = uniqueProjectName(base);
		byte[] bytes = Files.readAllBytes(file);
		MaterialList.PlacementInfo info = toPlacementInfo(p, null);

		Link link = new Link(name, p.getId());
		link.pending = true;
		link.sig = sigOf(p);
		putLink(link);

		UUID id = p.getId();
		String ownerName = nameOf(owner);
		MaterialsStore.uploadProjectAsync(name, bytes, ownerName, info,
			ok -> {
				link.pending = false;
				tracker.projectCreated(link.project);
				dirty = true;
				announce(server, ownerName + " compartió «" + p.getName() + "» en Syncmatica → añadido a Proyectos como «" + ok + "»");
				Carpet428.LOGGER.info("[428] Proyecto '{}' creado desde Syncmatica ('{}')", ok, p.getName());
			},
			err -> {
				unlink(link);
				failedPlacements.add(id);
				Carpet428.LOGGER.warn("[428] No se pudo crear el proyecto desde Syncmatica '{}': {}", p.getName(), err);
			});
	}

	private static void applyPlacementToProject(MinecraftServer server, Context ctx, Link link, ServerPlacement p, String sig) throws Exception {
		MaterialList list = MaterialsStore.get(link.project);
		if (list == null) return;
		GameProfile modifier = profileOf(p.getLastModifiedBy());
		if (!allowed(server, modifier) && isConfigured(list.placement)) {
			// Modo "op": manda la posición del proyecto; se deshace el cambio en Syncmatica.
			applyProjectToPlacement(ctx, p, list.placement);
			link.sig = sigOf(list.placement);
			dirty = true;
			tell(server, modifier, "Solo los OP pueden mover proyectos desde Syncmatica: «" + link.project + "» vuelve a su sitio.");
			return;
		}
		MaterialList.PlacementInfo info = toPlacementInfo(p, list.placement);
		if (MaterialsStore.updatePlacement(link.project, info)) {
			link.sig = sig;
			dirty = true;
			announce(server, nameOf(modifier) + " movió «" + link.project + "» en Syncmatica → Proyectos actualizado");
		}
	}

	// ==================== Proyectos → Syncmatica ====================

	private static void syncFromProjects(MinecraftServer server, Context ctx, Map<UUID, ServerPlacement> placements) {
		for (MaterialList list : new ArrayList<>(MaterialsStore.all())) {
			if (!isProject(list)) continue;
			String name = list.name;
			Link link = byProject.get(name);
			try {
				if (link == null) {
					if (isConfigured(list.placement) && !failedProjects.contains(name)) pushNewProject(server, ctx, list);
					continue;
				}
				if (link.pending) continue;
				ServerPlacement sp = placements.get(link.placement);
				if (sp == null) continue;

				if (link.stampTime == 0) {
					recordStamp(link);
				} else if (schematicChanged(link)) {
					// El .litematic del proyecto se ha resubido: Syncmatica no permite cambiar el archivo de un
					// placement, así que se quita el viejo y se comparte uno nuevo.
					removeFromSyncmatica(ctx, sp);
					unlink(link);
					if (isConfigured(list.placement)) pushNewProject(server, ctx, list);
					continue;
				}

				if (!isConfigured(list.placement)) continue;
				String sig = sigOf(list.placement);
				if (!sig.equals(link.sig)) {
					applyProjectToPlacement(ctx, sp, list.placement);
					link.sig = sig;
					dirty = true;
					announce(server, "Proyecto «" + name + "» movido → Syncmatica actualizado");
				}
			} catch (Exception e) {
				failedProjects.add(name);
				Carpet428.LOGGER.error("[428] Proyectos → Syncmatica: fallo con el proyecto '{}'", name, e);
			}
		}
	}

	private static void pushNewProject(MinecraftServer server, Context ctx, MaterialList list) throws Exception {
		byte[] bytes = MaterialsStore.readSchematicBytes(list.name);
		if (bytes == null) {
			failedProjects.add(list.name);
			return;
		}
		UUID hash = checksum(bytes);
		Path folder = ctx.getLitematicFolder();
		Files.createDirectories(folder);
		Path target = folder.resolve(hash + ".litematic");
		if (!Files.isRegularFile(target)) Files.write(target, bytes);

		PlayerIdentifier owner = ownerFor(server, ctx, list.uploadedBy);
		ServerPlacement sp = new ServerPlacement(UUID.randomUUID(), list.name + ".litematic", list.name, hash, owner);
		sp.setLastModifiedBy(owner);
		applyPosition(sp, list.placement);

		Link link = new Link(list.name, sp.getId());
		link.sig = sigOf(list.placement);
		recordStamp(link);
		putLink(link);
		tracker.sharedPlanCreated(sp.getId());

		CommunicationManager com = ctx.getCommunicationManager();
		if (com instanceof ServerCommunicationManager scm) {
			// Con un UUID nuevo nunca se usa el ExchangeTarget (solo sirve para cancelar duplicados).
			scm.addPlacement(null, sp);
		} else {
			ctx.getSyncmaticManager().addPlacement(sp);
		}
		announce(server, "Proyecto «" + list.name + "» compartido en Syncmatica");
		Carpet428.LOGGER.info("[428] Proyecto '{}' compartido en Syncmatica", list.name);
	}

	private static void applyProjectToPlacement(Context ctx, ServerPlacement sp, MaterialList.PlacementInfo info) throws Exception {
		applyPosition(sp, info);
		ctx.getSyncmaticManager().updateServerPlacement(sp);
		broadcastModify(ctx, sp);
	}

	private static void removeFromSyncmatica(Context ctx, ServerPlacement sp) throws Exception {
		ctx.getSyncmaticManager().removePlacement(sp);
		for (ExchangeTarget target : broadcastTargets(ctx)) {
			sendRemove(ctx, target, sp.getId());
		}
	}

	// ==================== Red de Syncmatica ====================

	/** Igual que hace Syncmatica tras un "modify" de un jugador: avisa a todos los clientes. */
	private static void broadcastModify(Context ctx, ServerPlacement sp) throws Exception {
		CommunicationManager com = ctx.getCommunicationManager();
		PlayerIdentifier modifier = sp.getLastModifiedBy() != null ? sp.getLastModifiedBy()
			: sp.getOwner() != null ? sp.getOwner() : PlayerIdentifier.MISSING_PLAYER;
		for (ExchangeTarget target : broadcastTargets(ctx)) {
			FeatureSet features = target.getFeatureSet();
			if (features != null && features.hasFeature(Feature.MODIFY)) {
				FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
				buf.writeUUID(sp.getId());
				com.putPositionData(sp, buf, target);
				if (features.hasFeature(Feature.CORE_EX)) {
					buf.writeUUID(modifier.uuid);
					buf.writeUtf(modifier.getName());
				}
				target.sendPacket(PacketType.MODIFY, buf, ctx);
			} else {
				sendRemove(ctx, target, sp.getId());
				FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
				com.putMetaData(sp, buf, target);
				target.sendPacket(PacketType.REGISTER_METADATA, buf, ctx);
			}
		}
	}

	private static void sendRemove(Context ctx, ExchangeTarget target, UUID id) {
		FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
		buf.writeUUID(id);
		target.sendPacket(PacketType.REMOVE_SYNCMATIC, buf, ctx);
	}

	@SuppressWarnings("unchecked")
	private static List<ExchangeTarget> broadcastTargets(Context ctx) throws Exception {
		if (broadcastTargetsField == null) {
			Field f = CommunicationManager.class.getDeclaredField("broadcastTargets");
			f.setAccessible(true);
			broadcastTargetsField = f;
		}
		Object raw = broadcastTargetsField.get(ctx.getCommunicationManager());
		return raw instanceof Collection<?> c ? new ArrayList<>((Collection<ExchangeTarget>) c) : List.of();
	}

	private static PlayerIdentifier ownerFor(MinecraftServer server, Context ctx, String playerName) {
		if (playerName != null && !playerName.isBlank()) {
			ServerPlayer player = server.getPlayerList().getPlayerByName(playerName);
			if (player != null) return ctx.getPlayerIdentifierProvider().createOrGet(player.getGameProfile());
		}
		return PlayerIdentifier.MISSING_PLAYER;
	}

	// ==================== Permisos y avisos ====================

	private enum Mode { OFF, OP, ALL }

	private static Mode mode() {
		String v = Settings428.syncmaticaSync;
		if ("all".equalsIgnoreCase(v)) return Mode.ALL;
		if ("op".equalsIgnoreCase(v)) return Mode.OP;
		return Mode.OFF;
	}

	/** En modo "all" todo vale; en modo "op" solo si el jugador es OP (conectado o no). */
	private static boolean allowed(MinecraftServer server, GameProfile actor) {
		if (mode() == Mode.ALL) return true;
		if (actor == null || actor.id() == null) return false;
		ServerPlayer online = server.getPlayerList().getPlayer(actor.id());
		if (online != null) return online.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER);
		return server.getPlayerList().isOp(new net.minecraft.server.players.NameAndId(actor));
	}

	private static GameProfile profileOf(PlayerIdentifier id) {
		if (id == null || id == PlayerIdentifier.MISSING_PLAYER || id.uuid == null) return null;
		return new GameProfile(id.uuid, id.getName());
	}

	private static String nameOf(GameProfile profile) {
		return profile != null && profile.name() != null && !profile.name().isBlank() ? profile.name() : "Alguien";
	}

	private static MutableComponent prefix() {
		return Component.literal("[428] ").withStyle(ChatFormatting.GOLD);
	}

	/** Aviso para todos los jugadores conectados. */
	private static void announce(MinecraftServer server, String message) {
		server.getPlayerList().broadcastSystemMessage(prefix().append(Component.literal(message).withStyle(ChatFormatting.GRAY)), false);
	}

	/** Aviso solo para un jugador, si está conectado. */
	private static void tell(MinecraftServer server, GameProfile who, String message) {
		if (who == null || who.id() == null) return;
		ServerPlayer player = server.getPlayerList().getPlayer(who.id());
		if (player != null) player.sendSystemMessage(prefix().append(Component.literal(message).withStyle(ChatFormatting.YELLOW)));
	}

	// ==================== Conversión de posiciones ====================

	private record Sub(String name, boolean enabled, int x, int y, int z, String rotation, String mirror) {}

	private static boolean isConfigured(MaterialList.PlacementInfo info) {
		return info != null && info.configured;
	}

	private static String sigOf(ServerPlacement p) {
		BlockPos pos = p.getPosition();
		List<Sub> subs = new ArrayList<>();
		SubRegionData data = p.getSubRegionData();
		if (data != null && data.getModificationData() != null) {
			for (SubRegionPlacementModification m : data.getModificationData().values()) {
				subs.add(new Sub(m.name, true, m.position.getX(), m.position.getY(), m.position.getZ(),
					m.rotation.name(), m.mirror.name()));
			}
		}
		return sig(p.getDimension(), pos.getX(), pos.getY(), pos.getZ(), p.getRotation().name(), p.getMirror().name(), subs);
	}

	private static String sigOf(MaterialList.PlacementInfo info) {
		if (info == null) return "";
		return sig(info.dimension, info.x, info.y, info.z, info.rotation, info.mirror, parseSubs(info.subregionsJson));
	}

	private static String sig(String dim, int x, int y, int z, String rot, String mir, List<Sub> subs) {
		StringBuilder sb = new StringBuilder();
		sb.append(dim).append('|').append(x).append(',').append(y).append(',').append(z)
			.append('|').append(rot).append('|').append(mir);
		Map<String, Sub> sorted = new TreeMap<>();
		for (Sub s : subs) sorted.put(s.name(), s);
		for (Sub s : sorted.values()) {
			sb.append('|').append(s.name()).append(':').append(s.x()).append(',').append(s.y()).append(',').append(s.z())
				.append(',').append(s.rotation()).append(',').append(s.mirror());
		}
		return sb.toString();
	}

	private static MaterialList.PlacementInfo toPlacementInfo(ServerPlacement p, MaterialList.PlacementInfo previous) {
		Map<String, Boolean> enabled = new HashMap<>();
		if (previous != null) {
			for (Sub s : parseSubs(previous.subregionsJson)) enabled.put(s.name(), s.enabled());
		}
		JsonArray subs = new JsonArray();
		SubRegionData data = p.getSubRegionData();
		if (data != null && data.getModificationData() != null) {
			List<SubRegionPlacementModification> mods = new ArrayList<>(data.getModificationData().values());
			mods.sort(Comparator.comparing(m -> m.name));
			for (SubRegionPlacementModification m : mods) {
				JsonObject o = new JsonObject();
				o.addProperty("name", m.name);
				o.addProperty("enabled", enabled.getOrDefault(m.name, true));
				o.addProperty("x", m.position.getX());
				o.addProperty("y", m.position.getY());
				o.addProperty("z", m.position.getZ());
				o.addProperty("rotation", m.rotation.name());
				o.addProperty("mirror", m.mirror.name());
				subs.add(o);
			}
		}
		BlockPos pos = p.getPosition();
		return new MaterialList.PlacementInfo(p.getDimension(), pos.getX(), pos.getY(), pos.getZ(),
			p.getRotation().name(), p.getMirror().name(), subs.toString());
	}

	private static void applyPosition(ServerPlacement sp, MaterialList.PlacementInfo info) {
		sp.move(info.dimension, new BlockPos(info.x, info.y, info.z), rotation(info.rotation), mirror(info.mirror));
		SubRegionData data = sp.getSubRegionData();
		data.reset();
		for (Sub s : parseSubs(info.subregionsJson)) {
			data.modify(s.name(), new BlockPos(s.x(), s.y(), s.z()), rotation(s.rotation()), mirror(s.mirror()));
		}
	}

	private static List<Sub> parseSubs(String json) {
		List<Sub> out = new ArrayList<>();
		if (json == null || json.isBlank()) return out;
		try {
			JsonElement root = JsonParser.parseString(json);
			if (!root.isJsonArray()) return out;
			for (JsonElement e : root.getAsJsonArray()) {
				if (!e.isJsonObject()) continue;
				JsonObject o = e.getAsJsonObject();
				if (!o.has("name")) continue;
				out.add(new Sub(
					o.get("name").getAsString(),
					!o.has("enabled") || o.get("enabled").getAsBoolean(),
					o.has("x") ? o.get("x").getAsInt() : 0,
					o.has("y") ? o.get("y").getAsInt() : 0,
					o.has("z") ? o.get("z").getAsInt() : 0,
					o.has("rotation") ? o.get("rotation").getAsString() : "NONE",
					o.has("mirror") ? o.get("mirror").getAsString() : "NONE"));
			}
		} catch (Exception e) {
			Carpet428.LOGGER.warn("[428] subregionsJson inválido: {}", json);
		}
		return out;
	}

	private static Rotation rotation(String name) {
		try {
			return Rotation.valueOf(name);
		} catch (Exception e) {
			return Rotation.NONE;
		}
	}

	private static Mirror mirror(String name) {
		try {
			return Mirror.valueOf(name);
		} catch (Exception e) {
			return Mirror.NONE;
		}
	}

	// ==================== Utilidades ====================

	private static UUID checksum(byte[] bytes) throws Exception {
		return SyncmaticaUtil.createChecksum(new ByteArrayInputStream(bytes));
	}

	/** Mismo saneado que usa MaterialsStore para los nombres de proyecto. */
	private static String sanitizeName(String raw) {
		if (raw == null) return "";
		String s = raw.trim().replaceAll("(?i)\\.litematic$", "");
		return s.replaceAll("[^a-zA-Z0-9_-]", "_").replaceAll("^_+|_+$", "");
	}

	private static String uniqueProjectName(String base) {
		String name = base;
		int i = 2;
		while (MaterialsStore.get(name) != null || byProject.containsKey(name)) {
			name = base + "_" + i++;
		}
		return name;
	}

	private static void recordStamp(Link link) {
		Path p = MaterialsStore.schematicPath(link.project);
		if (p == null) return;
		try {
			BasicFileAttributes a = Files.readAttributes(p, BasicFileAttributes.class);
			link.stampTime = a.lastModifiedTime().toMillis();
			link.stampSize = a.size();
			dirty = true;
		} catch (Exception ignored) {
		}
	}

	private static boolean schematicChanged(Link link) {
		Path p = MaterialsStore.schematicPath(link.project);
		if (p == null) return false;
		try {
			BasicFileAttributes a = Files.readAttributes(p, BasicFileAttributes.class);
			return a.lastModifiedTime().toMillis() != link.stampTime || a.size() != link.stampSize;
		} catch (Exception e) {
			return false;
		}
	}

	private static void putLink(Link link) {
		byProject.put(link.project, link);
		byPlacement.put(link.placement, link);
		dirty = true;
	}

	private static void unlink(Link link) {
		byProject.remove(link.project, link);
		byPlacement.remove(link.placement, link);
		dirty = true;
	}

	// ==================== Persistencia ====================

	private static void loadLinks() {
		if (linksFile == null || !Files.isRegularFile(linksFile)) return;
		try {
			List<Link> list = GSON.fromJson(Files.readString(linksFile), new TypeToken<List<Link>>() {}.getType());
			if (list == null) return;
			for (Link l : list) {
				if (l == null || l.project == null || l.placement == null) continue;
				if (l.sig == null) l.sig = "";
				byProject.put(l.project, l);
				byPlacement.put(l.placement, l);
			}
		} catch (Exception e) {
			Carpet428.LOGGER.error("[428] No se pudo leer {}", linksFile, e);
		}
	}

	private static void saveLinks() {
		if (linksFile == null) return;
		dirty = false;
		List<Link> list = new ArrayList<>();
		for (Link l : byProject.values()) if (!l.pending) list.add(l);
		try {
			Files.createDirectories(linksFile.getParent());
			Files.writeString(linksFile, GSON.toJson(list));
		} catch (Exception e) {
			Carpet428.LOGGER.error("[428] No se pudo guardar {}", linksFile, e);
		}
	}
}

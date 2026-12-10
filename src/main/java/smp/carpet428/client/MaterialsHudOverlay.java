package smp.carpet428.client;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import smp.carpet428.client.ui.Theme428;
import smp.carpet428.materials.MaterialEntry;
import smp.carpet428.materials.MaterialList;

public final class MaterialsHudOverlay {
	private static final Gson GSON = new Gson();
	private static final List<MaterialEntry> claimedEntries = new ArrayList<>();
	private static String currentPlayer;
	private static String lastJson;
	/** Proyectos que el jugador ha quitado del HUD (se guarda en hud.json). */
	private static final java.util.Set<String> hiddenProjects = new java.util.HashSet<>();

	public static boolean hudEnabled = true;
	public static HudPos hudPosition = HudPos.NE;
	public static boolean todoCollapsed = false;
	public static boolean todoPinned = false;

	private MaterialsHudOverlay() {}

	public enum HudPos {
		NW, N, NE, E, SE, S, SW, W;
		public HudPos next() { return values()[(ordinal() + 1) % values().length]; }
		public int[] box(int sw, int sh, int w, int h, int m) {
			return switch (this) {
				case NW -> new int[]{m, m};
				case N  -> new int[]{(sw - w) / 2, m};
				case NE -> new int[]{sw - w - m, m};
				case E  -> new int[]{sw - w - m, (sh - h) / 2};
				case SE -> new int[]{sw - w - m, sh - h - m};
				case S  -> new int[]{(sw - w) / 2, sh - h - m};
				case SW -> new int[]{m, sh - h - m};
				case W  -> new int[]{m, (sh - h) / 2};
			};
		}
	}

	public static void clear() {
		claimedEntries.clear();
		currentPlayer = null;
	}

	public static void update(String player, String json) {
		currentPlayer = player;
		lastJson = json;
		claimedEntries.clear();
		MaterialList[] lists = GSON.fromJson(json, MaterialList[].class);
		if (lists == null) return;
		for (MaterialList list : lists) {
			if (hiddenProjects.contains(list.name)) continue;
			for (MaterialEntry entry : list.entries)
				if (player.equals(entry.claimedBy) && entry.missing() > 0)
					claimedEntries.add(entry);
		}
		claimedEntries.sort((a, b) -> Integer.compare(b.total, a.total));
	}

	/** Materiales reclamados por el jugador que aún faltan (para el bloque Continuar del menú). */
	public static int claimedCount() { return claimedEntries.size(); }
	public static int claimedMissing() {
		int n = 0;
		for (MaterialEntry e : claimedEntries) n += e.missing();
		return n;
	}

	public static boolean showsProject(String name) { return !hiddenProjects.contains(name); }

	public static void toggleProject(String name) {
		if (!hiddenProjects.remove(name)) hiddenProjects.add(name);
		save();
		if (currentPlayer != null && lastJson != null) update(currentPlayer, lastJson);
	}

	public static String positionLabel() {
		return switch (hudPosition) {
			case NW -> "Arriba izq.";
			case N -> "Arriba";
			case NE -> "Arriba dcha.";
			case E -> "Derecha";
			case SE -> "Abajo dcha.";
			case S -> "Abajo";
			case SW -> "Abajo izq.";
			case W -> "Izquierda";
		};
	}

	public static void toggle() { hudEnabled = !hudEnabled; save(); }
	public static void cyclePosition() { hudPosition = hudPosition.next(); save(); }

	private static final Path CFG = FabricLoader.getInstance().getConfigDir().resolve("carpet428/hud.json");

	public static void load() {
		try {
			if (Files.exists(CFG)) {
				JsonObject j = GSON.fromJson(Files.readString(CFG), JsonObject.class);
				if (j != null) {
					if (j.has("enabled")) hudEnabled = j.get("enabled").getAsBoolean();
					if (j.has("position")) hudPosition = HudPos.valueOf(j.get("position").getAsString());
					if (j.has("todoCollapsed")) todoCollapsed = j.get("todoCollapsed").getAsBoolean();
					if (j.has("todoPinned")) todoPinned = j.get("todoPinned").getAsBoolean();
					hiddenProjects.clear();
					if (j.has("hiddenProjects")) for (var e : j.getAsJsonArray("hiddenProjects")) hiddenProjects.add(e.getAsString());
				}
			}
		} catch (Exception ignored) { }
	}

	public static void save() {
		try {
			Files.createDirectories(CFG.getParent());
			JsonObject j = new JsonObject();
			j.addProperty("enabled", hudEnabled);
			j.addProperty("position", hudPosition.name());
			j.addProperty("todoCollapsed", todoCollapsed);
			j.addProperty("todoPinned", todoPinned);
			com.google.gson.JsonArray hidden = new com.google.gson.JsonArray();
			for (String n : hiddenProjects) hidden.add(n);
			j.add("hiddenProjects", hidden);
			Files.writeString(CFG, GSON.toJson(j));
		} catch (Exception ignored) { }
	}

	public static int topRightOccupiedHeight() {
		MinecraftClient client = MinecraftClient.getInstance();
		if (!hudEnabled || hudPosition != HudPos.NE || client.player == null || claimedEntries.isEmpty()) return 0;
		int shown = Math.min(claimedEntries.size(), 7);
		return 22 + shown * 20 + 6;
	}

	public static void render(DrawContext context) {
		if (!hudEnabled) return;
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || claimedEntries.isEmpty()) return;

		int shown = Math.min(claimedEntries.size(), 7);
		int w = 136;
		int h = 22 + shown * 20;
		int[] o = hudPosition.box(GuiScale428.hudWidth(client), GuiScale428.hudHeight(client), w, h, 6);
		int x = o[0];
		int y = o[1];

		context.fill(x, y, x + w, y + h, 0xCC0D0D10);
		context.drawBorder(x, y, w, h, Theme428.BORDER_BRIGHT);
		context.fill(x + 1, y + 1, x + w - 1, y + 2, Theme428.ACCENT_GOLD);

		context.drawText(client.textRenderer, "MATERIALES", x + 6, y + 6, Theme428.ACCENT_GOLD, false);
		String countStr = claimedEntries.size() + "";
		context.drawText(client.textRenderer, countStr, x + w - 6 - client.textRenderer.getWidth(countStr), y + 6, Theme428.TEXT_MUTED, false);

		int listY = y + 19;
		for (int i = 0; i < shown; i++) {
			MaterialEntry entry = claimedEntries.get(i);
			int rowY = listY + i * 20;
			if (i % 2 == 0) context.fill(x + 2, rowY, x + w - 2, rowY + 19, 0x381E1E24);

			Theme428.drawItemIcon(context, entry.itemId, x + 5, rowY + 1);

			int missing = entry.missing();
			int have = Math.min(entry.total, entry.placed + entry.available);
			float ratio = entry.total <= 0 ? 1f : Math.min(1f, (float) have / (float) entry.total);
			String missingTxt = formatStack(missing);
			context.drawText(client.textRenderer, missingTxt, x + 26, rowY + 3, Theme428.TEXT_PRIMARY, false);
			Theme428.drawProgressBar(context, x + 26, rowY + 14, w - 33, 3, ratio, Theme428.ACCENT_CYAN);
		}
	}

	private static String formatStack(int n) {
		if (n >= 93312) return String.format(java.util.Locale.ROOT, "SDC %.2f", n / 93312.0);
		if (n >= 1728) return String.format(java.util.Locale.ROOT, "SB %.2f", n / 1728.0);
		int stacks = n / 64, singles = n % 64;
		if (stacks > 0) return singles == 0 ? "64 x " + stacks : "64 x " + stacks + " + " + singles;
		return String.valueOf(n);
	}
}

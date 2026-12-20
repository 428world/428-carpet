package smp.carpet428.client;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import com.mojang.blaze3d.platform.InputConstants;
import smp.carpet428.client.ui.Theme428;
import smp.carpet428.client.ui.UiButton;
import smp.carpet428.client.ui.UiScreen;
import smp.carpet428.client.ui.UiTextField;
import smp.carpet428.materials.MaterialEntry;
import smp.carpet428.materials.MaterialList;
import smp.carpet428.network.MaterialsDeletePayload;
import smp.carpet428.network.MaterialsRefreshPayload;
import smp.carpet428.network.ProjectDownloadRequestPayload;

/** Lista de proyectos: tarjetas en dos columnas con estado, progreso de material y de obra, filtros y HUD. */
public final class MaterialsScreen extends UiScreen {
	private static final Gson GSON = new Gson();
	private static final int CARD_H = 76;
	private static final int GAP = 6;
	private static final int BTN_H = 16;

	private enum Filter { ALL("Todos"), ACTIVE("En obra"), MINE("Míos");
		final String label;
		Filter(String l) { label = l; }
	}

	private enum Sort { LIST("lista"), PROGRESS("progreso"), NAME("nombre");
		final String label;
		Sort(String l) { label = l; }
		Sort next() { return values()[(ordinal() + 1) % values().length]; }
	}

	private enum Status { NEW("NUEVO", 0xFF202028, Theme428.TEXT_SECONDARY), ACTIVE("EN OBRA", 0xFF1B2433, 0xFF8AB4F8),
		ALMOST("CASI", Theme428.BRAND_BG, Theme428.BRAND), DONE("COMPLETO", 0xFF152920, Theme428.ACCENT_GREEN);
		final String label;
		final int bg, fg;
		Status(String l, int bg, int fg) { label = l; this.bg = bg; this.fg = fg; }
	}

	private record Card(MaterialList list, float material, int completed, float build, Status status, boolean mine) {}

	private record Hit(int x, int y, int w, int h, Runnable action, @Nullable String tip) {
		boolean contains(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
	}

	private List<MaterialList> lists;
	private Filter filter = Filter.ALL;
	private Sort sort = Sort.LIST;
	private UiTextField searchField;
	private final List<UiButton> filterButtons = new ArrayList<>();
	private UiButton sortButton, refreshButton, hudToggleButton, hudPosButton;
	private long refreshEnableAt;
	private double scroll, targetScroll;
	private boolean draggingScrollbar;
	private int contentH;

	private final List<Hit> hits = new ArrayList<>();
	/** Menú ⋯ abierto: proyecto y posición. */
	private @Nullable MaterialList menuFor;
	private int menuX, menuY;
	/** Proyecto pendiente de confirmar borrado. */
	private @Nullable MaterialList confirmDelete;

	public MaterialsScreen(String json) {
		super(Component.literal("Proyectos"));
		lists = decode(json);
	}

	public void replaceData(String json) {
		lists = decode(json);
		if (menuFor != null && lists.stream().noneMatch(l -> l.name.equals(menuFor.name))) menuFor = null;
		if (confirmDelete != null && lists.stream().noneMatch(l -> l.name.equals(confirmDelete.name))) confirmDelete = null;
		clampScroll();
	}

	/** Nombres de los proyectos que ya hay en el servidor (para avisar antes de reemplazar uno). */
	java.util.Set<String> projectNames() {
		java.util.Set<String> out = new java.util.HashSet<>();
		if (lists != null) for (MaterialList l : lists) if (l.name != null) out.add(l.name.toLowerCase(java.util.Locale.ROOT));
		return out;
	}

	private boolean isOp() { return minecraft != null && minecraft.player != null && minecraft.player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER); }

	private String playerName() { return minecraft != null && minecraft.player != null ? minecraft.player.getGameProfile().name() : ""; }

	private void layoutPanel() {
		computeStandardPanel();
	}

	@Override
	protected void init() {
		String prev = searchField != null ? searchField.getValue() : "";
		clearWidgets();
		filterButtons.clear();
		layoutPanel();

		int y = panelY + 52;
		int right = panelX + panelW - 12;
		sortButton = UiButton.secondary(right - 104, y, 104, 18, sortLabel(), b -> {
			sort = sort.next();
			b.setLabel(sortLabel());
		});
		addRenderableWidget(sortButton);
		int x = right - 108;
		Filter[] fs = Filter.values();
		for (int i = fs.length - 1; i >= 0; i--) {
			Filter f = fs[i];
			int w = font.width(f.label) + 14;
			x -= w;
			UiButton b = UiButton.secondary(x, y, w, 18, f.label, btn -> {
				filter = f;
				targetScroll = scroll = 0;
				updateFilterButtons();
			});
			filterButtons.add(0, b);
			addRenderableWidget(b);
			x -= 4;
		}
		updateFilterButtons();

		searchField = new UiTextField(font, panelX + 12, y, x - panelX - 16, 18, "Filtrar proyectos…");
		searchField.setMaxLength(64);
		searchField.setValue(prev);
		searchField.setResponder(s -> targetScroll = scroll = 0);
		addRenderableWidget(searchField);

		int footerY = panelY + panelH - 28;
		hudToggleButton = UiButton.secondary(panelX + 40, footerY, 74, 20, hudLabel(), b -> {
			MaterialsHudOverlay.toggle();
			b.setLabel(hudLabel());
			b.setVariant(MaterialsHudOverlay.hudEnabled ? UiButton.Variant.SUCCESS : UiButton.Variant.SECONDARY);
		});
		hudToggleButton.setVariant(MaterialsHudOverlay.hudEnabled ? UiButton.Variant.SUCCESS : UiButton.Variant.SECONDARY);
		addRenderableWidget(hudToggleButton);

		hudPosButton = UiButton.secondary(panelX + 118, footerY, 92, 20, "▣ " + MaterialsHudOverlay.positionLabel(), b -> {
			MaterialsHudOverlay.cyclePosition();
			b.setLabel("▣ " + MaterialsHudOverlay.positionLabel());
		});
		addRenderableWidget(hudPosButton);

		refreshButton = UiButton.secondary(right - 78, footerY, 78, 20, "Refrescar", b -> {
			b.active = false;
			b.setFocused(false);
			refreshEnableAt = System.currentTimeMillis() + 300;
			ClientPlayNetworking.send(new MaterialsRefreshPayload());
		});
		addRenderableWidget(refreshButton);
	}

	private String sortLabel() { return "Orden: " + sort.label + " ▾"; }

	private String hudLabel() { return MaterialsHudOverlay.hudEnabled ? "Activo" : "Apagado"; }

	private void updateFilterButtons() {
		Filter[] fs = Filter.values();
		for (int i = 0; i < filterButtons.size(); i++) {
			filterButtons.get(i).setVariant(fs[i] == filter ? UiButton.Variant.PRIMARY : UiButton.Variant.SECONDARY);
		}
	}

	// ---- Datos ----

	private Card card(MaterialList list) {
		float material = 0f;
		int completed = 0;
		if (list.entries != null && !list.entries.isEmpty()) {
			long total = 0, have = 0;
			for (MaterialEntry e : list.entries) {
				int t = Math.max(0, e.total);
				int h = Math.max(0, Math.min(t, e.placed + e.available));
				total += t;
				have += h;
				if (h >= t) completed++;
			}
			material = total == 0 ? 1f : (float) have / total;
		}
		float build = list.hasSchematic && list.totalBlocks > 0 ? Math.min(1f, (float) list.placedBlocks / list.totalBlocks) : -1f;
		float progress = build >= 0 ? build : material;
		boolean anyClaim = false, mine = false;
		String me = playerName();
		if (me.equals(list.uploadedBy)) mine = true;
		if (list.entries != null) for (MaterialEntry e : list.entries) {
			if (e.claimedBy != null) anyClaim = true;
			if (me.equals(e.claimedBy)) mine = true;
		}
		if (list.subregions != null) for (MaterialList.SubregionInfo s : list.subregions) {
			if (s.claimedBy != null) anyClaim = true;
			if (me.equals(s.claimedBy)) mine = true;
		}
		Status status;
		if (progress >= 0.999f) status = Status.DONE;
		else if (progress >= 0.9f) status = Status.ALMOST;
		else if (progress > 0f || material > 0f || anyClaim) status = Status.ACTIVE;
		else status = Status.NEW;
		return new Card(list, material, completed, build, status, mine);
	}

	private List<Card> visibleCards() {
		String q = searchField == null ? "" : searchField.getValue().trim().toLowerCase(Locale.ROOT);
		List<Card> out = new ArrayList<>();
		for (MaterialList l : lists) {
			if (!q.isEmpty() && !l.name.toLowerCase(Locale.ROOT).contains(q)) continue;
			Card c = card(l);
			if (filter == Filter.ACTIVE && c.status == Status.DONE) continue;
			if (filter == Filter.MINE && !c.mine) continue;
			out.add(c);
		}
		switch (sort) {
			case PROGRESS -> out.sort(Comparator.comparingDouble((Card c) -> c.build >= 0 ? c.build : c.material).reversed());
			case NAME -> out.sort(Comparator.comparing((Card c) -> c.list.name.toLowerCase(Locale.ROOT)));
			default -> { }
		}
		return out;
	}

	private int listTop() { return panelY + 78; }
	private int listBottom() { return panelY + panelH - 42; }

	private int maxScrollPx() { return Math.max(0, contentH - (listBottom() - listTop())); }

	private void clampScroll() {
		int max = maxScrollPx();
		targetScroll = Math.max(0, Math.min(targetScroll, max));
		scroll = Math.max(0, Math.min(scroll, max));
	}

	private static String dimensionName(String id) {
		if (id == null) return "";
		return switch (id) {
			case "minecraft:overworld" -> "Overworld";
			case "minecraft:the_nether" -> "Nether";
			case "minecraft:the_end" -> "End";
			default -> id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
		};
	}

	private static String thousands(int n) {
		return String.format(Locale.ROOT, "%,d", n).replace(',', '.');
	}

	private String meta(Card c) {
		MaterialList l = c.list;
		List<String> parts = new ArrayList<>();
		int subs = l.subregions == null ? 0 : l.subregions.size();
		if (l.hasSchematic) {
			if (subs > 1) {
				int claimed = 0;
				for (MaterialList.SubregionInfo s : l.subregions) if (s.claimedBy != null || "DONE".equals(s.status)) claimed++;
				parts.add(claimed + " de " + subs + " subregiones en marcha");
			} else {
				parts.add("1 sección");
			}
			if (l.placement != null && l.placement.configured) parts.add(dimensionName(l.placement.dimension));
			if (l.totalBlocks > 0) parts.add(thousands(l.totalBlocks) + " bloques");
		} else {
			int n = l.entries == null ? 0 : l.entries.size();
			parts.add("Solo lista · " + c.completed + " de " + n + " materiales");
		}
		if (l.uploadedBy != null && !l.uploadedBy.isBlank()) parts.add("de " + l.uploadedBy);
		return String.join(" · ", parts);
	}

	// ---- Dibujo ----

	@Override
	public void extractRenderState(GuiGraphicsExtractor c) {
		int mx = c.mouseX();
		int my = c.mouseY();
		float d = c.partialTicks();
		layoutPanel();
		List<Card> cards = visibleCards();
		boolean op = isOp();
		int cols = panelW >= 460 ? 2 : 1;
		int slots = cards.size() + (op ? 1 : 0);
		int rowsN = (slots + cols - 1) / cols;
		contentH = Math.max(0, rowsN * (CARD_H + GAP) - GAP);
		scroll += (targetScroll - scroll) * Math.min(1.0, d * 0.45 + 0.25);
		clampScroll();

		extractBackground(c);
		drawWindowFrame(c, "PROYECTOS", subtitle());
		drawCloseButton(c, mx, my);

		hits.clear();
		boolean modal = menuFor != null || confirmDelete != null;
		int lTop = listTop(), lBottom = listBottom();
		int gridX = panelX + 12;
		int gridW = panelW - 30;
		int cardW = (gridW - GAP * (cols - 1)) / cols;

		if (lists.isEmpty() && !op) {
			int cy = (lTop + lBottom) / 2;
			c.centeredText(font, "Todavía no hay proyectos.", width / 2, cy - 12, Theme428.TEXT_SECONDARY);
			c.centeredText(font, "Un OP puede subirlos desde un plano de Litematica.", width / 2, cy + 4, Theme428.TEXT_MUTED);
		} else if (cards.isEmpty() && !op) {
			c.centeredText(font, "Ningún proyecto coincide con el filtro.", width / 2, (lTop + lBottom) / 2 - 4, Theme428.TEXT_MUTED);
		} else {
			c.enableScissor(panelX + 6, lTop, panelX + panelW - 10, lBottom);
			int pmx = modal ? -1 : mx, pmy = modal ? -1 : my;
			for (int i = 0; i < slots; i++) {
				int col = i % cols, row = i / cols;
				int x = gridX + col * (cardW + GAP);
				int y = lTop + row * (CARD_H + GAP) - (int) Math.round(scroll);
				if (y + CARD_H < lTop || y > lBottom) continue;
				if (i < cards.size()) renderCard(c, cards.get(i), x, y, cardW, pmx, pmy, lTop, lBottom);
				else renderUploadCard(c, x, y, cardW, pmx, pmy, lTop, lBottom, cards.isEmpty());
			}
			c.disableScissor();
			Theme428.drawScrollbar(c, panelX + panelW - 12, lTop, lBottom, contentH, lBottom - lTop, scroll, draggingScrollbar);
		}

		Theme428.drawFooter(c, panelX, panelY + panelH - 36, panelW, panelY + panelH);
		c.text(font, "HUD", panelX + 14, panelY + panelH - 22, Theme428.TEXT_SECONDARY, false);
		searchField.renderBox(c, searchField.boxX(), searchField.boxY(), searchField.getWidth(), 18, mx, my, d);
		super.extractRenderState(c);

		if (menuFor != null) renderMenu(c, mx, my);
		else if (confirmDelete != null) renderConfirm(c, mx, my);
		else renderTooltips(c, mx, my);
	}

	private String subtitle() {
		int active = 0, almost = 0;
		for (MaterialList l : lists) {
			Status s = card(l).status;
			if (s == Status.ACTIVE) active++;
			else if (s == Status.ALMOST) almost++;
		}
		String t = lists.size() + (lists.size() == 1 ? " proyecto" : " proyectos");
		if (active > 0) t += " · " + active + " en obra";
		if (almost > 0) t += " · " + almost + (almost == 1 ? " casi listo" : " casi listos");
		return t;
	}

	private void renderCard(GuiGraphicsExtractor c, Card card, int x, int y, int w, int mx, int my, int lTop, int lBottom) {
		MaterialList l = card.list;
		boolean inList = my >= lTop && my < lBottom;
		boolean hover = inList && mx >= x && mx < x + w && my >= y && my < y + CARD_H;
		Theme428.drawCard(c, x, y, w, CARD_H, hover ? Theme428.CARD_HOVER : Theme428.CARD_BG, hover ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);

		String chip = card.status.label;
		int subs = l.subregions == null ? 0 : l.subregions.size();
		Status st = card.status;
		if (l.hasSchematic && subs > 1 && st != Status.DONE) chip = subs + " SECC.";
		int chipW = font.width(chip) + 10;
		Theme428.drawBadge(c, font, x + w - 8 - chipW, y + 6, chip, st.bg, st.fg);
		c.text(font, Theme428.ellipsize(font, l.name, w - chipW - 26), x + 9, y + 8, Theme428.TEXT_PRIMARY);
		c.text(font, Theme428.ellipsize(font, meta(card), w - 18), x + 9, y + 20, Theme428.TEXT_MUTED, false);

		int labelW = 44;
		int barX = x + 9 + labelW;
		int barW = w - 18 - labelW - 30;
		int matPct = Math.round(card.material * 100f);
		c.text(font, "Material", x + 9, y + 33, Theme428.TEXT_SECONDARY, false);
		Theme428.drawProgressBar(c, barX, y + 35, barW, 4, card.material, Theme428.ACCENT_GREEN);
		drawPct(c, matPct, x + w - 9, y + 33);
		if (card.build >= 0) {
			int buildPct = Math.round(card.build * 100f);
			c.text(font, "Obra", x + 9, y + 44, Theme428.TEXT_SECONDARY, false);
			Theme428.drawProgressBar(c, barX, y + 46, barW, 4, card.build, Theme428.TEXT_PRIMARY);
			drawPct(c, buildPct, x + w - 9, y + 44);
		}

		int by = y + CARD_H - BTN_H - 6;
		int moreW = 18, hudW = 36;
		int moreX = x + w - 8 - moreW;
		int hudX = moreX - 4 - hudW;
		int openW = hudX - 4 - (x + 8);
		boolean shown = MaterialsHudOverlay.showsProject(l.name);
		drawButton(c, x + 8, by, openW, "Abrir", true, false, mx, my, inList);
		drawButton(c, hudX, by, hudW, "HUD", false, shown, mx, my, inList);
		drawButton(c, moreX, by, moreW, "⋯", false, false, mx, my, inList);

		if (inList) {
			hits.add(new Hit(x + 8, by, openW, BTN_H, () -> open(l), "Ver materiales y subregiones"));
			hits.add(new Hit(hudX, by, hudW, BTN_H, () -> MaterialsHudOverlay.toggleProject(l.name),
				shown ? "Sale en tu HUD de materiales · clic para quitarlo" : "No sale en tu HUD · clic para añadirlo"));
			hits.add(new Hit(moreX, by, moreW, BTN_H, () -> {
				menuFor = l;
				menuX = moreX + moreW - 150;
				menuY = by + BTN_H + 2;
			}, "Más acciones"));
			hits.add(new Hit(x, y, w, CARD_H, () -> open(l), null));
		}
	}

	private void drawPct(GuiGraphicsExtractor c, int pct, int right, int y) {
		String s = pct + "%";
		c.text(font, s, right - font.width(s), y, pct >= 100 ? Theme428.ACCENT_GREEN : Theme428.TEXT_PRIMARY, false);
	}

	private void drawButton(GuiGraphicsExtractor c, int x, int y, int w, String label, boolean primary, boolean on, int mx, int my, boolean inList) {
		boolean hover = inList && mx >= x && mx < x + w && my >= y && my < y + BTN_H;
		int bg, border, fg;
		if (primary) {
			bg = hover ? 0xFFFFFFFF : 0xFFE4E4EA;
			border = 0xFFFFFFFF;
			fg = 0xFF101014;
		} else if (on) {
			bg = hover ? 0xFF1F3A2C : 0xFF152920;
			border = Theme428.ACCENT_GREEN;
			fg = Theme428.ACCENT_GREEN;
		} else {
			bg = hover ? 0xFF2E2E38 : 0xFF1D1D24;
			border = hover ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE;
			fg = Theme428.TEXT_PRIMARY;
		}
		Theme428.drawCard(c, x, y, w, BTN_H, bg, border);
		c.text(font, label, x + (w - font.width(label)) / 2, y + 4, fg, false);
	}

	private void renderUploadCard(GuiGraphicsExtractor c, int x, int y, int w, int mx, int my, int lTop, int lBottom, boolean alone) {
		boolean hover = my >= lTop && my < lBottom && mx >= x && mx < x + w && my >= y && my < y + CARD_H;
		c.fill(x, y, x + w, y + CARD_H, hover ? Theme428.withAlpha(0x1D1D24, 0xC0) : 0x40101014);
		int border = hover ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE;
		for (int i = 0; i < w; i += 6) {
			c.fill(x + i, y, Math.min(x + i + 3, x + w), y + 1, border);
			c.fill(x + i, y + CARD_H - 1, Math.min(x + i + 3, x + w), y + CARD_H, border);
		}
		for (int i = 0; i < CARD_H; i += 6) {
			c.fill(x, y + i, x + 1, Math.min(y + i + 3, y + CARD_H), border);
			c.fill(x + w - 1, y + i, x + w, Math.min(y + i + 3, y + CARD_H), border);
		}
		String t = "+ Subir proyecto (.litematic)";
		c.centeredText(font, t, x + w / 2, y + CARD_H / 2 - (alone ? 9 : 4), hover ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY);
		if (alone) c.centeredText(font, lists.isEmpty() ? "Todavía no hay proyectos." : "Ningún proyecto coincide con el filtro.", x + w / 2, y + CARD_H / 2 + 4, Theme428.TEXT_MUTED);
		if (my >= lTop && my < lBottom) {
			hits.add(new Hit(x, y, w, CARD_H, () -> minecraft.gui.setScreen(new LitematicPickerScreen(this)), "Subir desde un placement activo de Litematica"));
		}
	}

	private List<String> menuEntries(MaterialList l) {
		List<String> out = new ArrayList<>();
		out.add("Abrir");
		if (l.hasSchematic) out.add("Cargar en Litematica");
		out.add(MaterialsHudOverlay.showsProject(l.name) ? "Quitar del HUD" : "Mostrar en el HUD");
		if (isOp()) out.add("Eliminar…");
		return out;
	}

	private int[] menuBox() {
		int w = 150, h = menuEntries(menuFor).size() * 16 + 6;
		int x = Math.max(4, Math.min(menuX, width - w - 4));
		int y = menuY + h > height - 4 ? menuY - h - BTN_H - 4 : menuY;
		return new int[] {x, Math.max(4, y), w, h};
	}

	private void renderMenu(GuiGraphicsExtractor c, int mx, int my) {
		List<String> entries = menuEntries(menuFor);
		int[] b = menuBox();
		Theme428.drawCard(c, b[0], b[1], b[2], b[3], Theme428.CARD_BG, Theme428.BORDER_BRIGHT);
		for (int i = 0; i < entries.size(); i++) {
			int ey = b[1] + 3 + i * 16;
			boolean hover = mx >= b[0] && mx < b[0] + b[2] && my >= ey && my < ey + 16;
			if (hover) c.fill(b[0] + 1, ey, b[0] + b[2] - 1, ey + 16, Theme428.CARD_HOVER);
			String e = entries.get(i);
			int color = e.startsWith("Eliminar") ? Theme428.ACCENT_RED : hover ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY;
			c.text(font, e, b[0] + 8, ey + 4, color, false);
		}
	}

	private void menuClick(double mx, double my) {
		MaterialList l = menuFor;
		List<String> entries = menuEntries(l);
		int[] b = menuBox();
		menuFor = null;
		if (mx < b[0] || mx >= b[0] + b[2] || my < b[1] + 3) return;
		int i = (int) ((my - b[1] - 3) / 16);
		if (i < 0 || i >= entries.size()) return;
		String e = entries.get(i);
		if (e.equals("Abrir")) open(l);
		else if (e.equals("Cargar en Litematica")) ClientPlayNetworking.send(new ProjectDownloadRequestPayload(l.name, true));
		else if (e.startsWith("Eliminar")) confirmDelete = l;
		else MaterialsHudOverlay.toggleProject(l.name);
	}

	private int[] confirmBox() {
		int w = 260, h = 84;
		return new int[] {(width - w) / 2, (height - h) / 2, w, h};
	}

	private void renderConfirm(GuiGraphicsExtractor c, int mx, int my) {
		c.fill(panelX, panelY, panelX + panelW, panelY + panelH, 0x80000000);
		int[] b = confirmBox();
		Theme428.drawPanel(c, b[0], b[1], b[2], b[3]);
		c.text(font, "¿Eliminar el proyecto?", b[0] + 12, b[1] + 10, Theme428.TEXT_PRIMARY);
		c.text(font, Theme428.ellipsize(font, "«" + confirmDelete.name + "»", b[2] - 24), b[0] + 12, b[1] + 24, Theme428.TEXT_SECONDARY, false);
		c.text(font, "Se borra para todos y no se puede deshacer.", b[0] + 12, b[1] + 36, Theme428.TEXT_MUTED, false);
		int by = b[1] + b[3] - 26;
		drawButton(c, b[0] + b[2] - 12 - 70 - 6 - 70, by, 70, "Cancelar", false, false, mx, my, true);
		boolean hoverDel = mx >= b[0] + b[2] - 82 && mx < b[0] + b[2] - 12 && my >= by && my < by + BTN_H;
		Theme428.drawCard(c, b[0] + b[2] - 82, by, 70, BTN_H, hoverDel ? 0xFF4A2228 : 0xFF3A1C20, Theme428.ACCENT_RED);
		c.text(font, "Eliminar", b[0] + b[2] - 82 + (70 - font.width("Eliminar")) / 2, by + 4, Theme428.TEXT_PRIMARY, false);
	}

	private void confirmClick(double mx, double my) {
		int[] b = confirmBox();
		int by = b[1] + b[3] - 26;
		if (my >= by && my < by + BTN_H && mx >= b[0] + b[2] - 82 && mx < b[0] + b[2] - 12) {
			ClientPlayNetworking.send(new MaterialsDeletePayload(confirmDelete.name));
			confirmDelete = null;
		} else if (my >= by && my < by + BTN_H && mx >= b[0] + b[2] - 158 && mx < b[0] + b[2] - 88) {
			confirmDelete = null;
		} else if (mx < b[0] || mx >= b[0] + b[2] || my < b[1] || my >= b[1] + b[3]) {
			confirmDelete = null;
		}
	}

	private void renderTooltips(GuiGraphicsExtractor c, int mx, int my) {
		String tip = null;
		if (isCloseButtonHit(mx, my)) tip = "Cerrar";
		else if (refreshButton.isMouseOver(mx, my)) tip = "Recargar proyectos desde el servidor";
		else if (hudToggleButton.isMouseOver(mx, my)) tip = "Mostrar u ocultar el HUD con los materiales que has reclamado";
		else if (hudPosButton.isMouseOver(mx, my)) tip = "Cambiar dónde sale el HUD en pantalla";
		else if (sortButton.isMouseOver(mx, my)) tip = "Cambiar el orden: lista del servidor, progreso o nombre";
		else {
			for (Hit h : hits) {
				if (h.contains(mx, my)) {
					tip = h.tip;
					break;
				}
			}
		}
		if (tip != null) c.setTooltipForNextFrame(font, Component.literal(tip), mx, my);
	}

	private void open(MaterialList l) {
		minecraft.gui.setScreen(new MaterialsDetailScreen(this, l));
	}

	// ---- Entrada ----

	@Override
	public boolean mouseClicked(MouseButtonEvent event428, boolean doubleClick428) {
        double mx = event428.x(), my = event428.y(); int b = MouseButtons428.classic(event428);
		if (menuFor != null) {
			menuClick(mx, my);
			return true;
		}
		if (confirmDelete != null) {
			confirmClick(mx, my);
			return true;
		}
		if (b == 0 && isCloseButtonHit(mx, my)) {
			onClose();
			return true;
		}
		if (super.mouseClicked(event428, doubleClick428)) return true;
		if (b != 0) return false;

		int lTop = listTop(), lBottom = listBottom();
		if (maxScrollPx() > 0 && mx >= panelX + panelW - 16 && mx <= panelX + panelW - 4 && my >= lTop && my <= lBottom) {
			draggingScrollbar = true;
			updateScrollFromMouse(my);
			return true;
		}
		for (Hit h : List.copyOf(hits)) {
			if (h.contains(mx, my)) {
				h.action.run();
				return true;
			}
		}
		return false;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event428, double dx, double dy) {
        double mx = event428.x(), my = event428.y(); int button = MouseButtons428.classic(event428);
		if (draggingScrollbar && button == 0) {
			updateScrollFromMouse(my);
			return true;
		}
		return super.mouseDragged(event428, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event428) {
        double mx = event428.x(), my = event428.y(); int b = MouseButtons428.classic(event428);
		if (b == 0 && draggingScrollbar) {
			draggingScrollbar = false;
			return true;
		}
		return super.mouseReleased(event428);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double h, double v) {
		if (menuFor != null || confirmDelete != null) return true;
		if (v != 0 && maxScrollPx() > 0) {
			targetScroll = Math.max(0, Math.min(maxScrollPx(), targetScroll - v * 28));
			return true;
		}
		return super.mouseScrolled(mx, my, h, v);
	}

	private void updateScrollFromMouse(double my) {
		int top = listTop(), viewH = listBottom() - top, max = maxScrollPx();
		int barH = Math.max(22, viewH * viewH / Math.max(1, contentH));
		double frac = (my - top - barH / 2.0) / Math.max(1.0, viewH - barH);
		targetScroll = Math.max(0, Math.min(1, frac)) * max;
		scroll = targetScroll;
	}

	@Override
	public boolean keyPressed(KeyEvent event428) {
        int keyCode = event428.key(), scanCode = event428.keycode(), modifiers = event428.modifiers();
		if ((menuFor != null || confirmDelete != null) && keyCode == InputConstants.KEY_ESCAPE) {
			menuFor = null;
			confirmDelete = null;
			return true;
		}
		if (confirmDelete != null && (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER)) {
			ClientPlayNetworking.send(new MaterialsDeletePayload(confirmDelete.name));
			confirmDelete = null;
			return true;
		}
		return super.keyPressed(event428);
	}

	@Override
	public void tick() {
		if (refreshButton != null && !refreshButton.active && System.currentTimeMillis() >= refreshEnableAt) {
			refreshButton.active = true;
		}
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(null);
	}

	static List<MaterialList> decodeLists(String json) {
		MaterialList[] arr = GSON.fromJson(json, MaterialList[].class);
		return arr == null ? new ArrayList<>() : new ArrayList<>(List.of(arr));
	}

	private static List<MaterialList> decode(String json) {
		return decodeLists(json);
	}
}

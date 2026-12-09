package smp.carpet428.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.text.Text;
import smp.carpet428.client.ui.Theme428;
import smp.carpet428.client.ui.UiButton;
import smp.carpet428.client.ui.UiScreen;
import smp.carpet428.client.ui.UiTextField;
import smp.carpet428.materials.MaterialEntry;
import smp.carpet428.materials.MaterialList;
import smp.carpet428.network.MaterialsActionPayload;
import smp.carpet428.network.ProjectDownloadRequestPayload;
import smp.carpet428.network.ProjectSubregionActionPayload;

/** Detalle de un proyecto: pestaña Materiales (lo que falta, quién lo trae) y pestaña Subregiones. */
public final class MaterialsDetailScreen extends UiScreen {
	private enum MainTab { MATERIALS, SUBREGIONS }
	private enum MatFilter { ALL, MISSING, MINE, DONE }
	private enum SubFilter { ALL, FREE, CLAIMED, DONE }

	private static final int MAT_ROW_H = 24, MAT_GAP = 3, MAT_STRIDE = MAT_ROW_H + MAT_GAP;
	private static final int SUB_ROW_H = 40, SUB_GAP = 4, SUB_STRIDE = SUB_ROW_H + SUB_GAP;
	private static final int AMBER = 0xFFE8C07A, DONE_GREEN = 0xFF8FD6A0;
	private static final int BTN_W = 60, BTN_H = 16;

	/** Unidad de las cantidades: true = shulkers + stacks, false = solo stacks. Se recuerda mientras dura la partida. */
	private static boolean unitShulkers = true;

	private final Screen parent;
	private MaterialList list;
	private MainTab activeTab;
	private MatFilter matFilter = MatFilter.ALL;
	private SubFilter subFilter = SubFilter.ALL;
	/** Ítems marcados con Shift+clic para reclamar de golpe. */
	private final Set<String> selected = new HashSet<>();
	private String flash;
	private long flashUntil;

	private UiTextField searchField;
	private UiButton tabMatBtn, tabSubBtn, litematicaBtn, backBtn;
	private UiButton f1Btn, f2Btn, f3Btn, f4Btn, unitBtn, copyBtn, claimSelBtn;

	private double scroll;
	private double targetScroll;
	private boolean draggingScrollbar;

	public MaterialsDetailScreen(Screen parent, MaterialList list) {
		super(Text.literal(list.name));
		this.parent = parent;
		this.list = list;
		this.activeTab = list.hasSchematic ? MainTab.SUBREGIONS : MainTab.MATERIALS;
	}

	public void replaceData(MaterialList updated) {
		this.list = updated;
		pruneSelection();
	}

	public void replaceFromJson(String json) {
		var lists = MaterialsScreen.decodeLists(json);
		for (var serverList : lists) {
			if (!serverList.name.equals(this.list.name)) continue;
			this.list = serverList;
			pruneSelection();
			return;
		}
	}

	private void pruneSelection() {
		selected.removeIf(id -> {
			for (MaterialEntry e : entries()) if (id.equals(e.itemId)) return !claimable(e);
			return true;
		});
	}

	private String player() {
		return MinecraftClient.getInstance().player != null ? MinecraftClient.getInstance().player.getName().getString() : "";
	}

	private boolean isOp() { return client != null && client.player != null && client.player.hasPermissionLevel(2); }

	private List<MaterialEntry> entries() { return list.entries != null ? list.entries : List.of(); }

	private static boolean claimed(MaterialEntry e) { return e.claimedBy != null && !e.claimedBy.isEmpty(); }

	private static boolean claimable(MaterialEntry e) { return !claimed(e) && e.missing() > 0; }

	private void layoutPanel() {
		computePanel(Math.min(720, (int) (width * 0.82)), Math.min(440, (int) (height * 0.82)));
	}

	@Override
	protected void init() {
		String prevQuery = searchField != null ? searchField.getText() : "";
		clearChildren();
		layoutPanel();

		backBtn = UiButton.ghost(panelX + 10, panelY + 11, textRenderer.getWidth("\u2190 Proyectos") + 14, 22, "\u2190 Proyectos", b -> close());
		addDrawableChild(backBtn);

		int right = panelX + panelW - 36;
		if (list.hasSchematic) {
			tabMatBtn = UiButton.secondary(right - 82, panelY + 11, 82, 22, "Materiales", b -> switchTab(MainTab.MATERIALS));
			tabSubBtn = UiButton.secondary(right - 82 - 4 - 86, panelY + 11, 86, 22, "Subregiones", b -> switchTab(MainTab.SUBREGIONS));
			tabSubBtn.setVariant(activeTab == MainTab.SUBREGIONS ? UiButton.Variant.PRIMARY : UiButton.Variant.SECONDARY);
			tabMatBtn.setVariant(activeTab == MainTab.MATERIALS ? UiButton.Variant.PRIMARY : UiButton.Variant.SECONDARY);
			addDrawableChild(tabSubBtn);
			addDrawableChild(tabMatBtn);
			litematicaBtn = UiButton.ghost(tabSubBtn.getX() - 4 - 78, panelY + 11, 78, 22, "Litematica",
				b -> ClientPlayNetworking.send(new ProjectDownloadRequestPayload(list.name, true)));
			addDrawableChild(litematicaBtn);
		} else {
			tabSubBtn = null;
			tabMatBtn = null;
			litematicaBtn = null;
		}

		int barY = panelY + 52;
		String ph = activeTab == MainTab.MATERIALS ? "Buscar ítem…" : "Buscar subregión…";
		searchField = new UiTextField(textRenderer, panelX + 12, barY, 140, 20, ph);
		searchField.setMaxLength(80);
		searchField.setText(prevQuery);
		searchField.setChangedListener(s -> { targetScroll = 0; scroll = 0; });
		addDrawableChild(searchField);

		if (activeTab == MainTab.MATERIALS) {
			f1Btn = UiButton.secondary(0, barY, 50, 20, "", b -> setMatFilter(MatFilter.ALL));
			f2Btn = UiButton.secondary(0, barY, 50, 20, "", b -> setMatFilter(MatFilter.MISSING));
			f3Btn = UiButton.secondary(0, barY, 50, 20, "", b -> setMatFilter(MatFilter.MINE));
			f4Btn = UiButton.secondary(0, barY, 50, 20, "", b -> setMatFilter(MatFilter.DONE));
			unitBtn = UiButton.secondary(0, barY, 50, 20, unitLabel(), b -> {
				unitShulkers = !unitShulkers;
				b.setLabel(unitLabel());
			});
			addDrawableChild(unitBtn);

			int footerY = panelY + panelH - 28;
			copyBtn = UiButton.secondary(0, footerY, 110, 20, "Copiar lo que falta", b -> copyMissing());
			claimSelBtn = UiButton.primary(0, footerY, 130, 20, "", b -> claimSelected());
			addDrawableChild(copyBtn);
			addDrawableChild(claimSelBtn);
		} else {
			f1Btn = UiButton.secondary(0, barY, 50, 20, "", b -> setSubFilter(SubFilter.ALL));
			f2Btn = UiButton.secondary(0, barY, 50, 20, "", b -> setSubFilter(SubFilter.FREE));
			f3Btn = UiButton.secondary(0, barY, 50, 20, "", b -> setSubFilter(SubFilter.CLAIMED));
			f4Btn = UiButton.secondary(0, barY, 50, 20, "", b -> setSubFilter(SubFilter.DONE));
			unitBtn = null;
			copyBtn = null;
			claimSelBtn = null;
		}
		addDrawableChild(f1Btn);
		addDrawableChild(f2Btn);
		addDrawableChild(f3Btn);
		addDrawableChild(f4Btn);
		layoutControls();
	}

	private String unitLabel() { return unitShulkers ? "Ver en stacks" : "Ver en SB"; }

	/** Coloca los filtros (con contadores, que cambian con los datos) y el pie; se llama en cada frame. */
	private void layoutControls() {
		if (f1Btn == null) return;
		String[] labels;
		if (activeTab == MainTab.MATERIALS) {
			String me = player();
			int all = 0, missing = 0, mine = 0, done = 0;
			for (MaterialEntry e : entries()) {
				all++;
				if (e.missing() > 0) missing++; else done++;
				if (me.equals(e.claimedBy)) mine++;
			}
			labels = new String[] {"Todos " + all, "Faltan " + missing, "Míos " + mine, "Listos " + done};
		} else {
			int all = 0, free = 0, claimed = 0, done = 0;
			if (list.subregions != null) for (var s : list.subregions) {
				all++;
				switch (s.status) {
					case "DONE" -> done++;
					case "CLAIMED" -> claimed++;
					default -> free++;
				}
			}
			labels = new String[] {"Todas " + all, "Libres " + free, "En obra " + claimed, "Listas " + done};
		}
		UiButton[] fs = {f1Btn, f2Btn, f3Btn, f4Btn};
		int x = panelX + panelW - 12;
		if (unitBtn != null) {
			int w = textRenderer.getWidth(unitBtn.getMessage().getString()) + 14;
			x -= w;
			unitBtn.setX(x);
			unitBtn.setWidth(w);
			x -= 8;
		}
		for (int i = fs.length - 1; i >= 0; i--) {
			fs[i].setLabel(labels[i]);
			int w = textRenderer.getWidth(labels[i]) + 14;
			x -= w;
			fs[i].setX(x);
			fs[i].setWidth(w);
			x -= 4;
		}
		searchField.setWidth(Math.max(80, x - 4 - (panelX + 12)));

		if (claimSelBtn != null) {
			int right = panelX + panelW - 12;
			claimSelBtn.visible = !selected.isEmpty();
			String l = "Reclamar " + selected.size() + (selected.size() == 1 ? " seleccionado" : " seleccionados");
			claimSelBtn.setLabel(l);
			int w = textRenderer.getWidth(l) + 16;
			if (claimSelBtn.visible) {
				right -= w;
				claimSelBtn.setX(right);
				claimSelBtn.setWidth(w);
				right -= 4;
			}
			boolean anyMissing = entries().stream().anyMatch(e -> e.missing() > 0);
			copyBtn.visible = anyMissing;
			int cw = textRenderer.getWidth(copyBtn.getMessage().getString()) + 16;
			copyBtn.setX(right - cw);
			copyBtn.setWidth(cw);
		}
	}

	private void switchTab(MainTab tab) {
		this.activeTab = tab;
		this.scroll = 0;
		this.targetScroll = 0;
		init();
	}

	private void setMatFilter(MatFilter mode) {
		matFilter = mode;
		targetScroll = 0;
		scroll = 0;
		updateFilterStyles();
	}

	private void setSubFilter(SubFilter mode) {
		subFilter = mode;
		targetScroll = 0;
		scroll = 0;
		updateFilterStyles();
	}

	private void updateFilterStyles() {
		if (f1Btn == null) return;
		int sel = activeTab == MainTab.MATERIALS ? matFilter.ordinal() : subFilter.ordinal();
		UiButton[] fs = {f1Btn, f2Btn, f3Btn, f4Btn};
		for (int i = 0; i < fs.length; i++) fs[i].setVariant(i == sel ? UiButton.Variant.PRIMARY : UiButton.Variant.SECONDARY);
	}

	private List<MaterialEntry> filteredMaterials(String player) {
		String q = searchField != null ? searchField.getText().trim().toLowerCase(Locale.ROOT) : "";
		List<MaterialEntry> out = new ArrayList<>();
		for (MaterialEntry e : entries()) {
			if (!q.isEmpty()) {
				String name = e.itemName != null ? e.itemName.toLowerCase(Locale.ROOT) : "";
				String id = e.itemId != null ? e.itemId.toLowerCase(Locale.ROOT) : "";
				if (!name.contains(q) && !id.contains(q)) continue;
			}
			int missing = e.missing();
			switch (matFilter) {
				case MISSING -> { if (missing == 0) continue; }
				case MINE -> { if (!player.equals(e.claimedBy)) continue; }
				case DONE -> { if (missing > 0) continue; }
				default -> {}
			}
			out.add(e);
		}
		out.sort(Comparator
			.comparingInt((MaterialEntry e) -> e.missing() > 0 ? 0 : 1)
			.thenComparing(MaterialEntry::missing, Comparator.reverseOrder())
			.thenComparing(e -> e.total, Comparator.reverseOrder()));
		return out;
	}

	private List<MaterialList.SubregionInfo> filteredSubregions() {
		if (list.subregions == null) return List.of();
		String q = searchField != null ? searchField.getText().trim().toLowerCase(Locale.ROOT) : "";
		List<MaterialList.SubregionInfo> out = new ArrayList<>();
		for (var sub : list.subregions) {
			if (!q.isEmpty() && !sub.name.toLowerCase(Locale.ROOT).contains(q)) continue;
			switch (subFilter) {
				case FREE -> { if (!"NONE".equals(sub.status)) continue; }
				case CLAIMED -> { if (!"CLAIMED".equals(sub.status)) continue; }
				case DONE -> { if (!"DONE".equals(sub.status)) continue; }
				default -> {}
			}
			out.add(sub);
		}
		out.sort(Comparator
			.comparingInt((MaterialList.SubregionInfo s) -> "DONE".equals(s.status) ? 1 : 0)
			.thenComparing(s -> s.name, String.CASE_INSENSITIVE_ORDER));
		return out;
	}

	private int matListTop() { return panelY + 96; }
	private int subListTop() { return panelY + 80; }
	private int listTop() { return activeTab == MainTab.MATERIALS ? matListTop() : subListTop(); }
	private int listBottom() { return activeTab == MainTab.MATERIALS ? panelY + panelH - 40 : panelY + panelH - 14; }

	private int maxScrollPx(int count, int stride, int gap, int top) {
		int contentH = count * stride - gap;
		int viewH = listBottom() - top;
		return Math.max(0, contentH - viewH);
	}

	// ---- Columnas de la pestaña Materiales ----

	private int rowX() { return panelX + 12; }
	private int rowW() { return panelW - 30; }
	private int btnX() { return rowX() + rowW() - 6 - BTN_W; }
	private int whoX() { return btnX() - 8 - 96; }
	private int missX() { return whoX() - 8 - 80; }
	private int progX() { return missX() - 10 - 100; }

	private String subtitle() {
		if (activeTab == MainTab.MATERIALS) {
			long total = 0, have = 0;
			int missingItems = 0;
			for (MaterialEntry e : entries()) {
				int t = Math.max(0, e.total);
				total += t;
				have += Math.max(0, Math.min(t, e.placed + e.available));
				if (e.missing() > 0) missingItems++;
			}
			int pct = total == 0 ? 100 : (int) Math.floor(have * 100.0 / total);
			int n = entries().size();
			return pct + "% material · " + (missingItems == 0 ? "no falta nada" : "faltan " + missingItems + " de " + n + " ítems");
		}
		int n = list.subregions == null ? 0 : list.subregions.size(), claimed = 0, done = 0;
		if (list.subregions != null) for (var s : list.subregions) {
			if ("DONE".equals(s.status)) done++;
			else if ("CLAIMED".equals(s.status)) claimed++;
		}
		return n + " subregiones · " + claimed + " en obra · " + done + (done == 1 ? " lista" : " listas");
	}

	@Override
	public void render(DrawContext c, int mx, int my, float d) {
		layoutPanel();
		layoutControls();
		renderBackground(c, mx, my, d);

		Theme428.drawPanel(c, panelX, panelY, panelW, panelH);
		Theme428.drawHeader(c, panelX, panelY, panelW, 44);

		int titleX = backBtn.getX() + backBtn.getWidth() + 10;
		int titleRight = litematicaBtn != null ? litematicaBtn.getX() - 8 : panelX + panelW - 40;
		c.drawTextWithShadow(textRenderer, Theme428.ellipsize(textRenderer, list.name, titleRight - titleX), titleX, panelY + 10, Theme428.TEXT_PRIMARY);
		c.drawText(textRenderer, Theme428.ellipsize(textRenderer, subtitle(), titleRight - titleX), titleX, panelY + 25, Theme428.TEXT_SECONDARY, false);
		drawCloseButton(c, mx, my);

		if (activeTab == MainTab.MATERIALS) renderMaterialsTab(c, mx, my, d);
		else renderSubregionsTab(c, mx, my, d);

		searchField.renderBox(c, searchField.getX(), panelY + 52, searchField.getWidth(), 20, mx, my, d);
		super.render(c, mx, my, d);

		renderTooltips(c, mx, my);
	}

	private void renderTooltips(DrawContext c, int mx, int my) {
		String tip = null;
		if (isCloseButtonHit(mx, my)) tip = "Cerrar";
		else if (backBtn.isMouseOver(mx, my)) tip = "Volver a la lista de proyectos";
		else if (litematicaBtn != null && litematicaBtn.isMouseOver(mx, my)) tip = "Cargar el plano en Litematica, ya colocado en su sitio";
		else if (unitBtn != null && unitBtn.isMouseOver(mx, my)) tip = "Cambiar entre shulkers (SB) y stacks";
		else if (copyBtn != null && copyBtn.visible && copyBtn.isMouseOver(mx, my)) tip = "Copia al portapapeles la lista de lo que falta";
		else if (claimSelBtn != null && claimSelBtn.visible && claimSelBtn.isMouseOver(mx, my)) tip = "Te apuntas a traer todos los marcados";
		if (tip != null) {
			c.drawTooltip(textRenderer, Text.literal(tip), mx, my);
			return;
		}
		if (activeTab == MainTab.MATERIALS) renderMaterialTooltip(c, mx, my);
	}

	private int materialIndexAt(List<MaterialEntry> entries, double mx, double my) {
		int lTop = matListTop(), lBottom = listBottom();
		if (my < lTop || my >= lBottom || mx < rowX() || mx >= rowX() + rowW()) return -1;
		int relY = (int) (my - lTop + scroll);
		int idx = relY / MAT_STRIDE;
		if (idx < 0 || idx >= entries.size() || (relY % MAT_STRIDE) >= MAT_ROW_H) return -1;
		return idx;
	}

	private int rowY(int idx) { return matListTop() + idx * MAT_STRIDE - (int) Math.round(scroll); }

	private void renderMaterialTooltip(DrawContext c, int mx, int my) {
		String player = player();
		List<MaterialEntry> entries = filteredMaterials(player);
		int idx = materialIndexAt(entries, mx, my);
		if (idx < 0) return;
		MaterialEntry entry = entries.get(idx);
		int by = rowY(idx) + (MAT_ROW_H - BTN_H) / 2;
		if (mx >= btnX() && mx < btnX() + BTN_W && my >= by && my < by + BTN_H) {
			String b = buttonLabel(entry, player);
			if (b != null) {
				c.drawTooltip(textRenderer, Text.literal(b.equals("Lo traigo")
					? "Te apuntas a traerlo: sale en tu HUD hasta que esté"
					: player.equals(entry.claimedBy) ? "Dejar de traerlo" : "Quitar a " + entry.claimedBy + " (OP)"), mx, my);
				return;
			}
		}
		int missing = entry.missing();
		List<Text> tip = new ArrayList<>();
		tip.add(Text.literal("\u00A7f" + entry.itemName + " \u00A78(" + entry.itemId + ")"));
		tip.add(Text.literal("\u00A77Total: \u00A7f" + formatCount(entry.total) + " ítems \u00A78(" + formatVerbose(entry.total) + ")"));
		if (entry.placed > 0 || entry.available > 0) {
			tip.add(Text.literal("\u00A77En obra: \u00A7f" + formatCount(entry.placed) + " \u00A78· \u00A77Almacén: \u00A7f" + formatCount(entry.available)));
		}
		if (missing > 0) {
			tip.add(Text.literal("\u00A77Falta: \u00A7f" + formatCount(missing) + " ítems \u00A78(" + formatVerbose(missing) + ")"));
		} else {
			tip.add(Text.literal("\u00A7a\u2713 Material completo"));
		}
		if (claimable(entry)) tip.add(Text.literal("\u00A78Shift+clic para marcarlo y reclamar varios a la vez"));
		c.drawTooltip(textRenderer, tip, mx, my);
	}

	/** Texto del botón de la fila, o null si no lleva botón. */
	private String buttonLabel(MaterialEntry e, String player) {
		if (claimable(e)) return "Lo traigo";
		if (claimed(e) && (player.equals(e.claimedBy) || isOp())) return "Soltar";
		return null;
	}

	private String formatAmount(int n) {
		if (n <= 0) return "0";
		int stacks = n / 64, singles = n % 64;
		if (unitShulkers && n >= 1728) {
			int sb = n / 1728;
			int st = (n % 1728) / 64;
			return st == 0 ? sb + " SB" : sb + " SB " + st + " st";
		}
		if (stacks == 0) return String.valueOf(singles);
		return singles == 0 ? stacks + " st" : stacks + " st " + singles;
	}

	private void renderMaterialsTab(DrawContext c, int mx, int my, float d) {
		String player = player();
		List<MaterialEntry> entries = filteredMaterials(player);
		int lTop = matListTop();
		int lBottom = listBottom();
		int maxScroll = maxScrollPx(entries.size(), MAT_STRIDE, MAT_GAP, lTop);
		targetScroll = Math.max(0, Math.min(targetScroll, maxScroll));
		scroll += (targetScroll - scroll) * Math.min(1.0, d * 0.45 + 0.25);
		scroll = Math.max(0, Math.min(scroll, maxScroll));

		int rowX = rowX(), rowW = rowW();
		int colY = lTop - 16;
		c.drawText(textRenderer, "ÍTEM", rowX + 28, colY + 3, Theme428.TEXT_MUTED, false);
		c.drawText(textRenderer, "PROGRESO", progX(), colY + 3, Theme428.TEXT_MUTED, false);
		c.drawText(textRenderer, "FALTA", missX(), colY + 3, Theme428.TEXT_MUTED, false);
		c.drawText(textRenderer, "QUIÉN", whoX(), colY + 3, Theme428.TEXT_MUTED, false);

		// Pie: total que falta y ayuda.
		int footerTop = panelY + panelH - 36;
		Theme428.drawFooter(c, panelX, footerTop, panelW, panelY + panelH);
		long missingTotal = 0;
		for (MaterialEntry e : entries()) missingTotal += Math.max(0, e.missing());
		String foot;
		if (flash != null && System.currentTimeMillis() < flashUntil) foot = flash;
		else if (missingTotal == 0) foot = "\u2713 Material completo";
		else foot = "Falta " + formatAmount((int) Math.min(Integer.MAX_VALUE, missingTotal)) + " · Shift+clic marca varios";
		int footRight = copyBtn.visible ? copyBtn.getX() - 8 : panelX + panelW - 12;
		c.drawText(textRenderer, Theme428.ellipsize(textRenderer, foot, footRight - panelX - 14), panelX + 14, panelY + panelH - 22, Theme428.TEXT_SECONDARY, false);

		int viewH = lBottom - lTop;
		if (entries.isEmpty()) {
			String msg = entries().isEmpty() ? "Este proyecto no tiene materiales." : matFilter == MatFilter.MINE && searchField.getText().isBlank()
				? "No te has apuntado a traer nada." : "Sin resultados.";
			c.drawCenteredTextWithShadow(textRenderer, msg, width / 2, lTop + viewH / 2 - 4, Theme428.TEXT_SECONDARY);
			return;
		}

		int bx = btnX(), wx = whoX(), fx = missX(), px = progX();
		c.enableScissor(panelX + 6, lTop, panelX + panelW - 10, lBottom);
		for (int i = 0; i < entries.size(); i++) {
			int rowY = lTop + i * MAT_STRIDE - (int) Math.round(scroll);
			if (rowY + MAT_ROW_H < lTop || rowY > lBottom) continue;

			MaterialEntry entry = entries.get(i);
			int missing = entry.missing();
			boolean done = missing <= 0;
			int have = Math.min(entry.total, entry.placed + entry.available);
			float ratio = entry.total <= 0 ? 1f : Math.min(1f, (float) have / (float) entry.total);
			boolean sel = entry.itemId != null && selected.contains(entry.itemId);
			boolean inList = my >= lTop && my < lBottom;
			boolean hover = inList && mx >= rowX && mx < rowX + rowW && my >= rowY && my < rowY + MAT_ROW_H;

			int bg = sel ? Theme428.CARD_SELECTED : done ? Theme428.CARD_ALT_BG : hover ? Theme428.CARD_HOVER : Theme428.CARD_BG;
			int border = sel || hover ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE;
			Theme428.drawCard(c, rowX, rowY, rowW, MAT_ROW_H, bg, border);
			if (sel) c.fill(rowX, rowY, rowX + 2, rowY + MAT_ROW_H, Theme428.TEXT_PRIMARY);

			int ty = rowY + (MAT_ROW_H - 8) / 2;
			Theme428.drawItemIcon(c, entry.itemId, rowX + 6, rowY + (MAT_ROW_H - 16) / 2);
			c.drawText(textRenderer, Theme428.ellipsize(textRenderer, entry.itemName, px - 10 - (rowX + 28)), rowX + 28, ty,
				done ? Theme428.TEXT_MUTED : Theme428.TEXT_PRIMARY, false);

			Theme428.drawProgressBar(c, px, rowY + MAT_ROW_H / 2 - 2, 100, 4, ratio, done ? DONE_GREEN : AMBER);
			c.drawText(textRenderer, done ? "\u2713 Listo" : formatAmount(missing), fx, ty, done ? DONE_GREEN : AMBER, false);

			if (claimed(entry)) {
				PlayerListEntry online = client.getNetworkHandler() != null ? client.getNetworkHandler().getPlayerListEntry(entry.claimedBy) : null;
				int nx = wx;
				if (online != null) {
					PlayerSkinDrawer.draw(c, online.getSkinTextures(), wx, rowY + (MAT_ROW_H - 10) / 2, 10);
					nx += 14;
				}
				boolean me = player.equals(entry.claimedBy);
				c.drawText(textRenderer, Theme428.ellipsize(textRenderer, me ? "Tú" : entry.claimedBy, wx + 96 - nx), nx, ty,
					me ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
			} else {
				c.drawText(textRenderer, "\u2014", wx, ty, Theme428.TEXT_MUTED, false);
			}

			String label = buttonLabel(entry, player);
			if (label != null) {
				int by = rowY + (MAT_ROW_H - BTN_H) / 2;
				boolean bh = inList && mx >= bx && mx < bx + BTN_W && my >= by && my < by + BTN_H;
				boolean primary = label.equals("Lo traigo");
				int bbg = primary ? (bh ? 0xFFFFFFFF : 0xFFE4E4EA) : (bh ? 0xFF2E2E38 : 0xFF1D1D24);
				int bborder = primary ? 0xFFFFFFFF : (bh ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
				Theme428.drawCard(c, bx, by, BTN_W, BTN_H, bbg, bborder);
				c.drawText(textRenderer, label, bx + (BTN_W - textRenderer.getWidth(label)) / 2, by + 4,
					primary ? 0xFF101014 : Theme428.TEXT_PRIMARY, false);
			}
		}
		c.disableScissor();

		Theme428.drawScrollbar(c, panelX + panelW - 12, lTop, lBottom,
			entries.size() * MAT_STRIDE - MAT_GAP, viewH, scroll, draggingScrollbar);
	}

	private void claim(MaterialEntry e, String player) {
		ClientPlayNetworking.send(new MaterialsActionPayload(list.name, e.itemId, player, true));
		e.claimedBy = player;
	}

	private void claimSelected() {
		String player = player();
		int n = 0;
		for (MaterialEntry e : entries()) {
			if (e.itemId != null && selected.contains(e.itemId) && claimable(e)) {
				claim(e, player);
				n++;
			}
		}
		selected.clear();
		showFlash(n == 1 ? "Te has apuntado a 1 ítem" : "Te has apuntado a " + n + " ítems");
	}

	private void copyMissing() {
		List<MaterialEntry> missing = new ArrayList<>();
		for (MaterialEntry e : entries()) if (e.missing() > 0) missing.add(e);
		missing.sort(Comparator.comparing(MaterialEntry::missing, Comparator.reverseOrder()));
		StringBuilder sb = new StringBuilder("Falta para ").append(list.name).append(":\n");
		for (MaterialEntry e : missing) {
			sb.append("- ").append(e.itemName).append(": ").append(formatAmount(e.missing()))
				.append(" (").append(formatCount(e.missing())).append(")");
			if (claimed(e)) sb.append(" · lo trae ").append(e.claimedBy);
			sb.append('\n');
		}
		client.keyboard.setClipboard(sb.toString());
		showFlash("Copiado: " + missing.size() + (missing.size() == 1 ? " ítem" : " ítems"));
	}

	private void showFlash(String text) {
		flash = text;
		flashUntil = System.currentTimeMillis() + 2500;
	}

	private void renderSubregionsTab(DrawContext c, int mx, int my, float d) {
		List<MaterialList.SubregionInfo> subs = filteredSubregions();
		int lTop = subListTop();
		int lBottom = listBottom();
		int maxScroll = maxScrollPx(subs.size(), SUB_STRIDE, SUB_GAP, lTop);
		targetScroll = Math.max(0, Math.min(targetScroll, maxScroll));
		scroll += (targetScroll - scroll) * Math.min(1.0, d * 0.45 + 0.25);
		scroll = Math.max(0, Math.min(scroll, maxScroll));

		int viewH = lBottom - lTop;
		int rowX = panelX + 12, rowW = panelW - 30;
		if (subs.isEmpty()) {
			c.drawCenteredTextWithShadow(textRenderer, "No hay subregiones que coincidan.", width / 2, lTop + viewH / 2 - 4, Theme428.TEXT_SECONDARY);
			return;
		}

		String player = player();
		boolean isOp = client.player != null && client.player.hasPermissionLevel(2);
		c.enableScissor(panelX + 6, lTop, panelX + panelW - 10, lBottom);
		for (int i = 0; i < subs.size(); i++) {
			int ry = lTop + i * SUB_STRIDE - (int) Math.round(scroll);
			if (ry + SUB_ROW_H < lTop || ry > lBottom) continue;

			MaterialList.SubregionInfo sub = subs.get(i);
			boolean isDone = "DONE".equals(sub.status);
			boolean hasClaimer = sub.claimedBy != null && !sub.claimedBy.isEmpty();
			boolean isMine = player.equals(sub.claimedBy);
			boolean isClaimed = "CLAIMED".equals(sub.status);
			boolean hover = my >= lTop && my < lBottom && mx >= rowX && mx < rowX + rowW && my >= ry && my < ry + SUB_ROW_H;

			int bg = isDone ? 0xFF1D2220 : (isClaimed ? Theme428.CARD_SELECTED : (hover ? Theme428.CARD_HOVER : Theme428.CARD_BG));
			int border = isDone ? Theme428.TEXT_PRIMARY : (isClaimed ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
			Theme428.drawCard(c, rowX, ry, rowW, SUB_ROW_H, bg, border);

			int doneBtnX = rowX + rowW - 64;
			int claimBtnX = doneBtnX - 62;
			int btnY = ry + 10;

			String nameShown = Theme428.ellipsize(textRenderer, sub.name, claimBtnX - rowX - 130);
			c.drawTextWithShadow(textRenderer, nameShown, rowX + 10, ry + 7, Theme428.TEXT_PRIMARY);

			String statusText = switch (sub.status) {
				case "DONE" -> "\u2713 Lista" + (hasClaimer ? " (" + sub.claimedBy + ")" : "");
				case "CLAIMED" -> "Claim: " + (hasClaimer ? sub.claimedBy : "?");
				default -> "Libre";
			};
			Theme428.drawBadge(c, textRenderer, rowX + 16 + textRenderer.getWidth(nameShown), ry + 5,
				statusText, isDone ? 0xFF282830 : 0xFF1A1A20, isDone ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY);

			float ratio = sub.totalBlocks <= 0 ? 1f : Math.min(1f, (float) sub.placedBlocks / (float) sub.totalBlocks);
			String blockLabel = sub.placedBlocks + " / " + sub.totalBlocks + " (" + Math.round(ratio * 100f) + "%)";
			c.drawText(textRenderer, blockLabel, rowX + 10, ry + 24, Theme428.TEXT_MUTED, false);
			int barX = rowX + 18 + textRenderer.getWidth(blockLabel);
			int barW = Math.max(40, claimBtnX - barX - 10);
			Theme428.drawProgressBar(c, barX, ry + 26, barW, 4, ratio, Theme428.ACCENT_CYAN);

			boolean canUnclaim = hasClaimer && (isMine || isOp);
			boolean claimActive = !hasClaimer || canUnclaim;
			String claimLabel = !hasClaimer ? "Claim" : (canUnclaim ? "Soltar" : "Ocupada");
			boolean overClaim = claimActive && my >= lTop && my < lBottom && mx >= claimBtnX && mx < claimBtnX + 56 && my >= btnY && my < btnY + 20;
			int cBg = !claimActive ? 0xFF121216 : (overClaim ? 0xFF2E2E38 : 0xFF1D1D24);
			int cBorder = !claimActive ? Theme428.BORDER_SUBTLE : (hasClaimer ? 0xFF8C8C9A : 0xFFD0D0DC);
			int cFg = !claimActive ? Theme428.TEXT_MUTED : (hasClaimer ? Theme428.TEXT_SECONDARY : Theme428.TEXT_PRIMARY);
			Theme428.drawCard(c, claimBtnX, btnY, 56, 20, cBg, cBorder);
			c.drawTextWithShadow(textRenderer, claimLabel, claimBtnX + (56 - textRenderer.getWidth(claimLabel)) / 2, btnY + 6, cFg);

			String doneLabel = isDone ? "Reabrir" : "Listo \u2713";
			boolean overDone = my >= lTop && my < lBottom && mx >= doneBtnX && mx < doneBtnX + 56 && my >= btnY && my < btnY + 20;
			int dBg = overDone ? 0xFF2E2E38 : (isDone ? 0xFF262630 : 0xFF1D1D24);
			int dBorder = isDone ? Theme428.TEXT_PRIMARY : 0xFFD0D0DC;
			Theme428.drawCard(c, doneBtnX, btnY, 56, 20, dBg, dBorder);
			c.drawTextWithShadow(textRenderer, doneLabel, doneBtnX + (56 - textRenderer.getWidth(doneLabel)) / 2, btnY + 6, Theme428.TEXT_PRIMARY);
		}
		c.disableScissor();

		Theme428.drawScrollbar(c, panelX + panelW - 12, lTop, lBottom,
			subs.size() * SUB_STRIDE - SUB_GAP, viewH, scroll, draggingScrollbar);
	}

	@Override
	public boolean mouseClicked(double mx, double my, int b) {
		if (b == 0 && isCloseButtonHit(mx, my)) {
			client.setScreen(null);
			return true;
		}
		if (super.mouseClicked(mx, my, b)) return true;
		if (b != 0) return false;

		int lTop = listTop();
		int lBottom = listBottom();
		int viewH = lBottom - lTop;
		int rowX = panelX + 12, rowW = panelW - 30;

		if (activeTab == MainTab.MATERIALS) {
			String player = player();
			List<MaterialEntry> entries = filteredMaterials(player);
			int maxScroll = maxScrollPx(entries.size(), MAT_STRIDE, MAT_GAP, lTop);
			if (maxScroll > 0 && mx >= panelX + panelW - 16 && mx <= panelX + panelW - 4 && my >= lTop && my <= lBottom) {
				draggingScrollbar = true;
				updateScrollFromMouse(my, lTop, viewH, maxScroll, entries.size(), MAT_STRIDE, MAT_GAP);
				return true;
			}
			int idx = materialIndexAt(entries, mx, my);
			if (idx >= 0) {
				MaterialEntry entry = entries.get(idx);
				if (hasShiftDown()) {
					if (claimable(entry) && entry.itemId != null && !selected.remove(entry.itemId)) selected.add(entry.itemId);
					return true;
				}
				int by = rowY(idx) + (MAT_ROW_H - BTN_H) / 2;
				String label = buttonLabel(entry, player);
				if (label != null && mx >= btnX() && mx < btnX() + BTN_W && my >= by && my < by + BTN_H) {
					if (label.equals("Lo traigo")) {
						claim(entry, player);
						selected.remove(entry.itemId);
					} else {
						ClientPlayNetworking.send(new MaterialsActionPayload(list.name, entry.itemId, player, false));
						entry.claimedBy = null;
					}
					return true;
				}
			}
		} else {
			List<MaterialList.SubregionInfo> subs = filteredSubregions();
			int maxScroll = maxScrollPx(subs.size(), SUB_STRIDE, SUB_GAP, lTop);
			if (maxScroll > 0 && mx >= panelX + panelW - 16 && mx <= panelX + panelW - 4 && my >= lTop && my <= lBottom) {
				draggingScrollbar = true;
				updateScrollFromMouse(my, lTop, viewH, maxScroll, subs.size(), SUB_STRIDE, SUB_GAP);
				return true;
			}
			if (my >= lTop && my < lBottom && mx >= rowX && mx < rowX + rowW) {
				int relY = (int) (my - lTop + scroll);
				int idx = relY / SUB_STRIDE;
				if (idx >= 0 && idx < subs.size() && (relY % SUB_STRIDE) < SUB_ROW_H) {
					MaterialList.SubregionInfo sub = subs.get(idx);
					int ry = lTop + idx * SUB_STRIDE - (int) Math.round(scroll);
					int doneBtnX = rowX + rowW - 64;
					int claimBtnX = doneBtnX - 62;
					int btnY = ry + 10;
					if (mx >= doneBtnX && mx < doneBtnX + 56 && my >= btnY && my < btnY + 20) {
						String nextAction = "DONE".equals(sub.status) ? "reopen" : "done";
						ClientPlayNetworking.send(new ProjectSubregionActionPayload(list.name, sub.name, nextAction));
						return true;
					}
					if (mx >= claimBtnX && mx < claimBtnX + 56 && my >= btnY && my < btnY + 20) {
						String player = player();
						boolean isOp = client.player != null && client.player.hasPermissionLevel(2);
						boolean hasClaimer = sub.claimedBy != null && !sub.claimedBy.isEmpty();
						if (!hasClaimer) {
							ClientPlayNetworking.send(new ProjectSubregionActionPayload(list.name, sub.name, "claim"));
						} else if (player.equals(sub.claimedBy) || isOp) {
							ClientPlayNetworking.send(new ProjectSubregionActionPayload(list.name, sub.name, "unclaim"));
						}
						return true;
					}
				}
			}
		}
		return false;
	}

	@Override
	public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
		if (draggingScrollbar && button == 0) {
			int lTop = listTop();
			int stride = activeTab == MainTab.MATERIALS ? MAT_STRIDE : SUB_STRIDE;
			int gap = activeTab == MainTab.MATERIALS ? MAT_GAP : SUB_GAP;
			String player = player();
			int count = activeTab == MainTab.MATERIALS ? filteredMaterials(player).size() : filteredSubregions().size();
			updateScrollFromMouse(my, lTop, listBottom() - lTop, maxScrollPx(count, stride, gap, lTop), count, stride, gap);
			return true;
		}
		return super.mouseDragged(mx, my, button, dx, dy);
	}

	@Override
	public boolean mouseReleased(double mx, double my, int b) {
		if (b == 0 && draggingScrollbar) { draggingScrollbar = false; return true; }
		return super.mouseReleased(mx, my, b);
	}

	private void updateScrollFromMouse(double my, int top, int viewH, int maxScroll, int count, int stride, int gap) {
		if (maxScroll == 0) return;
		int totalH = count * stride - gap;
		int barH = Math.max(22, viewH * viewH / Math.max(1, totalH));
		double f = (my - top - barH / 2.0) / Math.max(1.0, viewH - barH);
		targetScroll = Math.max(0, Math.min(1, f)) * maxScroll;
		scroll = targetScroll;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double h, double v) {
		if (v != 0) {
			int lTop = listTop();
			int stride = activeTab == MainTab.MATERIALS ? MAT_STRIDE : SUB_STRIDE;
			int gap = activeTab == MainTab.MATERIALS ? MAT_GAP : SUB_GAP;
			String player = player();
			int count = activeTab == MainTab.MATERIALS ? filteredMaterials(player).size() : filteredSubregions().size();
			int maxScroll = maxScrollPx(count, stride, gap, lTop);
			targetScroll = Math.max(0, Math.min(maxScroll, targetScroll - v * 28));
			return true;
		}
		return super.mouseScrolled(mx, my, h, v);
	}

	@Override
	public void close() {
		client.setScreen(parent);
	}

	private static String formatCount(int n) {
		return String.format(java.util.Locale.GERMAN, "%,d", n);
	}

	private static String formatVerbose(int n) {
		if (n <= 0) return "0";
		int sdc = n / 93312;
		int rem = n % 93312;
		int sb = rem / 1728;
		rem %= 1728;
		int stacks = rem / 64;
		int singles = rem % 64;

		List<String> parts = new ArrayList<>();
		if (sdc > 0) parts.add(sdc + (sdc == 1 ? " cofre doble de shulkers" : " cofres dobles de shulkers"));
		if (sb > 0) parts.add(sb + (sb == 1 ? " shulker" : " shulkers"));
		if (stacks > 0) parts.add(stacks + (stacks == 1 ? " stack" : " stacks"));
		if (singles > 0 || parts.isEmpty()) parts.add(String.valueOf(singles));
		return String.join(", ", parts);
	}
}

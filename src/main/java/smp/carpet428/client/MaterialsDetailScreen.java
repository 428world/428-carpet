package smp.carpet428.client;
import net.minecraft.client.input.MouseButtonEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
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
	private static final int SUB_ROW_H = 22, SUB_GAP = 3, SUB_STRIDE = SUB_ROW_H + SUB_GAP;
	private static final int CELL_GAP = 3, SIDE_W_MAX = 184;
	private static final int DONE_GREEN = 0xFF8FD6A0;
	private static final int CELL_FREE = 0xFF2A2A33, CELL_FREE_BORDER = 0xFF3C3C48;
	private static final int BTN_W = 60, BTN_H = 16;

	/** Unidad de las cantidades: true = shulkers + stacks, false = solo stacks. Se recuerda mientras dura la partida. */
	private static boolean unitShulkers = true;
	/** Vista de subregiones elegida a mano (null = automática: cuadrícula si hay muchas). */
	private static Boolean subGridPref;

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
	private UiButton tabMatBtn, tabSubBtn, litematicaBtn, backBtn, storageBtn;
	private boolean storageReplaces;
	private UiButton f1Btn, f2Btn, f3Btn, f4Btn, unitBtn, copyBtn, claimSelBtn;
	private UiButton viewBtn, actClaimBtn, actUnclaimBtn, actDoneBtn, actReopenBtn, nextFreeBtn;

	/** Subregiones seleccionadas (por nombre), en el orden de la cuadrícula. */
	private final Set<String> subSel = new java.util.LinkedHashSet<>();
	private int dragAnchor = -1;
	private boolean draggingSel;

	private double scroll;
	private double targetScroll;
	private boolean draggingScrollbar;

	public MaterialsDetailScreen(Screen parent, MaterialList list) {
		super(Component.literal(list.name));
		this.parent = parent;
		this.list = list;
		this.activeTab = list.hasSchematic ? MainTab.SUBREGIONS : MainTab.MATERIALS;
	}

	public void replaceData(MaterialList updated) {
		this.list = updated;
		pruneSelection();
	}

	public void replaceFromJson(String json) {
		// La pantalla de Proyectos guarda cada estado, aunque este proyecto ya no exista, para no enseñar cambios rechazados al volver.
		if (parent instanceof MaterialsScreen projects) projects.replaceData(json);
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
		subSel.removeIf(name -> findSub(name) == null);
	}

	private MaterialList.SubregionInfo findSub(String name) {
		if (list.subregions != null) for (var s : list.subregions) if (s.name.equals(name)) return s;
		return null;
	}

	private static boolean subClaimed(MaterialList.SubregionInfo s) { return s.claimedBy != null && !s.claimedBy.isEmpty(); }

	private static boolean subDone(MaterialList.SubregionInfo s) { return "DONE".equals(s.status); }

	private static boolean subFree(MaterialList.SubregionInfo s) { return !subDone(s) && !subClaimed(s); }

	private String player() {
		return Minecraft.getInstance().player != null ? Minecraft.getInstance().player.getName().getString() : "";
	}

	private boolean isOp() { return minecraft != null && minecraft.player != null && minecraft.player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER); }

	private List<MaterialEntry> entries() { return list.entries != null ? list.entries : List.of(); }

	private static boolean claimed(MaterialEntry e) { return e.claimedBy != null && !e.claimedBy.isEmpty(); }

	private static boolean claimable(MaterialEntry e) { return !claimed(e) && e.missing() > 0; }

	private void layoutPanel() {
		computeStandardPanel();
	}

	@Override
	protected void init() {
		String prevQuery = searchField != null ? searchField.getValue() : "";
		clearWidgets();
		layoutPanel();

		backBtn = UiButton.ghost(panelX + 10, panelY + 11, font.width("\u2190 Proyectos") + 14, 22, "\u2190 Proyectos", b -> onClose());
		addRenderableWidget(backBtn);

		int right = panelX + panelW - 36;
		if (list.hasSchematic) {
			tabMatBtn = UiButton.secondary(right - 82, panelY + 11, 82, 22, "Materiales", b -> switchTab(MainTab.MATERIALS));
			tabSubBtn = UiButton.secondary(right - 82 - 4 - 86, panelY + 11, 86, 22, "Subregiones", b -> switchTab(MainTab.SUBREGIONS));
			tabSubBtn.setVariant(activeTab == MainTab.SUBREGIONS ? UiButton.Variant.PRIMARY : UiButton.Variant.SECONDARY);
			tabMatBtn.setVariant(activeTab == MainTab.MATERIALS ? UiButton.Variant.PRIMARY : UiButton.Variant.SECONDARY);
			addRenderableWidget(tabSubBtn);
			addRenderableWidget(tabMatBtn);
			litematicaBtn = UiButton.ghost(tabSubBtn.getX() - 4 - 78, panelY + 11, 78, 22, "Litematica",
				b -> ClientPlayNetworking.send(new ProjectDownloadRequestPayload(list.name, true)));
			addRenderableWidget(litematicaBtn);
		} else {
			tabSubBtn = null;
			tabMatBtn = null;
			litematicaBtn = null;
		}
		List<String> withStorage = DockOverlay428.state().projectsWithStorage;
		boolean hasStorage = withStorage != null && withStorage.contains(list.name);
		if (smp.carpet428.materials.StorageRules.canAssign(hasStorage, isOp()) && DockOverlay428.state().projects && DockOverlay428.state().exploration) {
			int sx = (litematicaBtn != null ? litematicaBtn.getX() : right) - 4 - 104;
			storageReplaces = hasStorage;
			storageBtn = UiButton.ghost(sx, panelY + 11, 104, 22, "Almacén en mapa",
				b -> ExplorationMapScreen.openPicker(ExplorationMapScreen.Kind.STORAGE, list.name, this, null));
			addRenderableWidget(storageBtn);
		} else {
			storageBtn = null;
		}

		int barY = panelY + 52;
		String ph = activeTab == MainTab.MATERIALS ? "Buscar ítem…" : "Buscar subregión…";
		searchField = new UiTextField(font, panelX + 12, barY, 140, 20, ph);
		searchField.setMaxLength(80);
		searchField.setValue(prevQuery);
		searchField.setResponder(s -> { targetScroll = 0; scroll = 0; });
		addRenderableWidget(searchField);

		if (activeTab == MainTab.MATERIALS) {
			f1Btn = UiButton.secondary(0, barY, 50, 20, "", b -> setMatFilter(MatFilter.ALL));
			f2Btn = UiButton.secondary(0, barY, 50, 20, "", b -> setMatFilter(MatFilter.MISSING));
			f3Btn = UiButton.secondary(0, barY, 50, 20, "", b -> setMatFilter(MatFilter.MINE));
			f4Btn = UiButton.secondary(0, barY, 50, 20, "", b -> setMatFilter(MatFilter.DONE));
			unitBtn = UiButton.secondary(0, barY, 50, 20, unitLabel(), b -> {
				unitShulkers = !unitShulkers;
				b.setLabel(unitLabel());
			});
			addRenderableWidget(unitBtn);

			int footerY = panelY + panelH - 28;
			copyBtn = UiButton.secondary(0, footerY, 110, 20, "Copiar lo que falta", b -> copyMissing());
			claimSelBtn = UiButton.primary(0, footerY, 130, 20, "", b -> claimSelected());
			addRenderableWidget(copyBtn);
			addRenderableWidget(claimSelBtn);
		} else {
			f1Btn = UiButton.secondary(0, barY, 50, 20, "", b -> setSubFilter(SubFilter.ALL));
			f2Btn = UiButton.secondary(0, barY, 50, 20, "", b -> setSubFilter(SubFilter.FREE));
			f3Btn = UiButton.secondary(0, barY, 50, 20, "", b -> setSubFilter(SubFilter.CLAIMED));
			f4Btn = UiButton.secondary(0, barY, 50, 20, "", b -> setSubFilter(SubFilter.DONE));
			unitBtn = null;
			copyBtn = null;
			claimSelBtn = null;
			viewBtn = UiButton.secondary(0, barY, 50, 20, viewLabel(), b -> {
				subGridPref = !gridView();
				b.setLabel(viewLabel());
				targetScroll = 0;
				scroll = 0;
			});
			addRenderableWidget(viewBtn);
			actClaimBtn = UiButton.primary(0, 0, 100, 20, "", b -> subAction("claim"));
			actUnclaimBtn = UiButton.secondary(0, 0, 100, 20, "", b -> subAction("unclaim"));
			actDoneBtn = UiButton.secondary(0, 0, 100, 20, "", b -> subAction("done"));
			actReopenBtn = UiButton.secondary(0, 0, 100, 20, "", b -> subAction("reopen"));
			nextFreeBtn = UiButton.secondary(0, 0, 100, 20, "» Reclamar la siguiente libre", b -> claimNextFree());
			addRenderableWidget(actClaimBtn);
			addRenderableWidget(actUnclaimBtn);
			addRenderableWidget(actDoneBtn);
			addRenderableWidget(actReopenBtn);
			addRenderableWidget(nextFreeBtn);
		}
		if (activeTab == MainTab.MATERIALS) viewBtn = actClaimBtn = actUnclaimBtn = actDoneBtn = actReopenBtn = nextFreeBtn = null;
		addRenderableWidget(f1Btn);
		addRenderableWidget(f2Btn);
		addRenderableWidget(f3Btn);
		addRenderableWidget(f4Btn);
		layoutControls();
	}

	private String unitLabel() { return unitShulkers ? "Ver en stacks" : "Ver en SB"; }

	private boolean gridView() {
		if (subGridPref != null) return subGridPref;
		return list.subregions != null && list.subregions.size() >= 16;
	}

	private String viewLabel() { return gridView() ? "Ver lista" : "Ver cuadrícula"; }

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
		UiButton extra = unitBtn != null ? unitBtn : viewBtn;
		if (extra != null) {
			int w = font.width(extra.getMessage().getString()) + 14;
			x -= w;
			extra.setX(x);
			extra.setWidth(w);
			x -= 8;
		}
		for (int i = fs.length - 1; i >= 0; i--) {
			fs[i].setLabel(labels[i]);
			int w = font.width(labels[i]) + 14;
			x -= w;
			fs[i].setX(x);
			fs[i].setWidth(w);
			x -= 4;
		}
		searchField.setWidth(Math.max(80, x - 4 - (panelX + 12)));

		if (claimSelBtn != null) {
			int right = panelX + panelW - 12;
			claimSelBtn.setVisible(!selected.isEmpty());
			String l = "Reclamar " + selected.size() + (selected.size() == 1 ? " seleccionado" : " seleccionados");
			claimSelBtn.setLabel(l);
			int w = font.width(l) + 16;
			if (claimSelBtn.isVisible()) {
				right -= w;
				claimSelBtn.setX(right);
				claimSelBtn.setWidth(w);
				right -= 4;
			}
			boolean anyMissing = entries().stream().anyMatch(e -> e.missing() > 0);
			copyBtn.setVisible(anyMissing);
			int cw = font.width(copyBtn.getMessage().getString()) + 16;
			copyBtn.setX(right - cw);
			copyBtn.setWidth(cw);
		}
		if (actClaimBtn != null) layoutSideButtons();
	}

	/** Botones del panel lateral: solo los que sirven para lo seleccionado, apilados. */
	private void layoutSideButtons() {
		List<MaterialList.SubregionInfo> sel = selectedSubs();
		String me = player();
		boolean op = isOp();
		int free = 0, mine = 0, notDone = 0, done = 0;
		for (var s : sel) {
			if (subFree(s)) free++;
			if (subClaimed(s) && (me.equals(s.claimedBy) || op)) mine++;
			if (subDone(s)) done++; else notDone++;
		}
		boolean one = sel.size() == 1;
		actClaimBtn.setLabel(one ? "Reclamar" : "Reclamar " + free + (free == 1 ? " libre" : " libres"));
		actUnclaimBtn.setLabel(one ? "Soltar" : "Soltar " + mine);
		actDoneBtn.setLabel(one ? "Marcar lista ✓" : "Marcar " + notDone + (notDone == 1 ? " lista" : " listas"));
		actReopenBtn.setLabel(one ? "Reabrir" : "Reabrir " + done);
		actClaimBtn.setVisible(free > 0);
		actUnclaimBtn.setVisible(mine > 0);
		actDoneBtn.setVisible(notDone > 0);
		actReopenBtn.setVisible(done > 0);

		int sx = sideX() + 8, sw = sideW() - 16;
		int y = sideTop() + (one ? 88 : 64);
		for (UiButton b : new UiButton[] {actClaimBtn, actUnclaimBtn, actDoneBtn, actReopenBtn}) {
			b.setX(sx);
			b.setY(y);
			b.setWidth(sw);
			if (b.isVisible()) y += 24;
		}
		boolean anyFree = false;
		if (list.subregions != null) for (var s : list.subregions) if (subFree(s)) { anyFree = true; break; }
		nextFreeBtn.setVisible(anyFree);
		nextFreeBtn.setX(sx);
		nextFreeBtn.setY(listBottom() - 28);
		nextFreeBtn.setWidth(sw);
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
		String q = searchField != null ? searchField.getValue().trim().toLowerCase(Locale.ROOT) : "";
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
		String q = searchField != null ? searchField.getValue().trim().toLowerCase(Locale.ROOT) : "";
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
		// Orden natural y fijo (r2 antes que r10): así cada subregión no cambia de celda al actualizarse.
		out.sort((a, b) -> naturalCompare(a.name, b.name));
		return out;
	}

	private static int naturalCompare(String a, String b) {
		int i = 0, j = 0;
		while (i < a.length() && j < b.length()) {
			char ca = a.charAt(i), cb = b.charAt(j);
			if (Character.isDigit(ca) && Character.isDigit(cb)) {
				int si = i, sj = j;
				while (i < a.length() && Character.isDigit(a.charAt(i))) i++;
				while (j < b.length() && Character.isDigit(b.charAt(j))) j++;
				String na = a.substring(si, i).replaceFirst("^0+(?=.)", ""), nb = b.substring(sj, j).replaceFirst("^0+(?=.)", "");
				if (na.length() != nb.length()) return na.length() - nb.length();
				int cmp = na.compareTo(nb);
				if (cmp != 0) return cmp;
			} else {
				int cmp = Character.compare(Character.toLowerCase(ca), Character.toLowerCase(cb));
				if (cmp != 0) return cmp;
				i++;
				j++;
			}
		}
		return (a.length() - i) - (b.length() - j);
	}

	/** Seleccionadas que siguen existiendo, en orden de cuadrícula. */
	private List<MaterialList.SubregionInfo> selectedSubs() {
		List<MaterialList.SubregionInfo> out = new ArrayList<>();
		if (subSel.isEmpty() || list.subregions == null) return out;
		for (var s : list.subregions) if (subSel.contains(s.name)) out.add(s);
		out.sort((a, b) -> naturalCompare(a.name, b.name));
		return out;
	}

	private int matListTop() { return panelY + 96; }
	private int subListTop() { return panelY + 96; }
	private int listTop() { return activeTab == MainTab.MATERIALS ? matListTop() : subListTop(); }
	private int listBottom() { return panelY + panelH - 40; }

	// ---- Geometría de la pestaña Subregiones ----

	private int subLeftX() { return panelX + 12; }
	private int sideW() { return Math.max(130, Math.min(SIDE_W_MAX, panelW / 3)); }
	private int sideX() { return panelX + panelW - 12 - sideW(); }
	private int sideTop() { return panelY + 80; }
	/** Ancho útil del área izquierda (sin la barra de scroll). */
	private int subContentW() { return sideX() - 10 - subLeftX() - 10; }
	private int gridCols() { return Math.max(4, Math.min(15, (subContentW() + CELL_GAP) / (14 + CELL_GAP))); }
	private int cellSize() { return Math.min(30, (subContentW() - (gridCols() - 1) * CELL_GAP) / gridCols()); }
	private int subStride() { return gridView() ? cellSize() + CELL_GAP : SUB_STRIDE; }

	private int subContentH(int n) {
		if (n == 0) return 0;
		if (!gridView()) return n * SUB_STRIDE - SUB_GAP;
		int rows = (n + gridCols() - 1) / gridCols();
		return rows * subStride() - CELL_GAP;
	}

	private int scrollbarX() { return activeTab == MainTab.MATERIALS ? panelX + panelW - 12 : sideX() - 14; }

	private int contentH() {
		if (activeTab == MainTab.MATERIALS) return filteredMaterials(player()).size() * MAT_STRIDE - MAT_GAP;
		return subContentH(filteredSubregions().size());
	}

	private int maxScroll() { return Math.max(0, contentH() - (listBottom() - listTop())); }

	/** Índice de la subregión bajo el ratón, o -1. Con {@code loose} acepta huecos y bordes (para arrastrar). */
	private int subIndexAt(int n, double mx, double my, boolean loose) {
		int lTop = subListTop(), lBottom = listBottom(), x0 = subLeftX(), x1 = x0 + subContentW();
		if (n == 0) return -1;
		if (!loose && (my < lTop || my >= lBottom || mx < x0 || mx >= x1)) return -1;
		double cy = Math.max(lTop, Math.min(lBottom - 1, my));
		double cx = Math.max(x0, Math.min(x1 - 1, mx));
		int relY = (int) (cy - lTop + scroll);
		if (gridView()) {
			int stride = subStride(), cols = gridCols();
			int col = Math.min(cols - 1, (int) (cx - x0) / stride), row = relY / stride;
			if (!loose && ((int) (cx - x0) % stride >= cellSize() || relY % stride >= cellSize())) return -1;
			int idx = row * cols + col;
			return loose ? Math.min(n - 1, idx) : (idx < n ? idx : -1);
		}
		int idx = relY / SUB_STRIDE;
		if (!loose && (idx >= n || relY % SUB_STRIDE >= SUB_ROW_H)) return -1;
		return Math.max(0, Math.min(n - 1, idx));
	}

	/** Posición en pantalla (x, y) de la subregión {@code i} en la vista actual. */
	private int[] subPos(int i) {
		int lTop = subListTop(), sc = (int) Math.round(scroll);
		if (gridView()) {
			int stride = subStride(), cols = gridCols();
			return new int[] {subLeftX() + (i % cols) * stride, lTop + (i / cols) * stride - sc};
		}
		return new int[] {subLeftX(), lTop + i * SUB_STRIDE - sc};
	}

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
	public void extractRenderState(GuiGraphicsExtractor c) {
		int mx = c.mouseX();
		int my = c.mouseY();
		float d = c.partialTicks();
		layoutPanel();
		layoutControls();
		extractBackground(c);

		Theme428.drawPanel(c, panelX, panelY, panelW, panelH);
		Theme428.drawHeader(c, panelX, panelY, panelW, 44);

		int titleX = backBtn.getX() + backBtn.getWidth() + 10;
		int titleRight = storageBtn != null ? storageBtn.getX() - 8 : litematicaBtn != null ? litematicaBtn.getX() - 8 : panelX + panelW - 40;
		c.text(font, Theme428.ellipsize(font, list.name, titleRight - titleX), titleX, panelY + 10, Theme428.TEXT_PRIMARY);
		c.text(font, Theme428.ellipsize(font, subtitle(), titleRight - titleX), titleX, panelY + 25, Theme428.TEXT_SECONDARY, false);
		drawCloseButton(c, mx, my);

		if (activeTab == MainTab.MATERIALS) renderMaterialsTab(c, mx, my, d);
		else renderSubregionsTab(c, mx, my, d);

		searchField.renderBox(c, searchField.getX(), panelY + 52, searchField.getWidth(), 20, mx, my, d);
		super.extractRenderState(c);

		renderTooltips(c, mx, my);
	}

	private void renderTooltips(GuiGraphicsExtractor c, int mx, int my) {
		String tip = null;
		if (isCloseButtonHit(mx, my)) tip = "Cerrar";
		else if (backBtn.isMouseOver(mx, my)) tip = "Volver a la lista de proyectos";
		else if (storageBtn != null && storageBtn.isMouseOver(mx, my)) tip = "Marcar en el mapa los cofres de este proyecto" + (storageReplaces ? " (sustituye el almacén actual)" : "");
		else if (litematicaBtn != null && litematicaBtn.isMouseOver(mx, my)) tip = "Cargar el plano en Litematica, ya colocado en su sitio";
		else if (unitBtn != null && unitBtn.isMouseOver(mx, my)) tip = "Cambiar entre shulkers (SB) y stacks";
		else if (copyBtn != null && copyBtn.isVisible() && copyBtn.isMouseOver(mx, my)) tip = "Copia al portapapeles la lista de lo que falta";
		else if (claimSelBtn != null && claimSelBtn.isVisible() && claimSelBtn.isMouseOver(mx, my)) tip = "Te apuntas a traer todos los marcados";
		else if (viewBtn != null && viewBtn.isMouseOver(mx, my)) tip = "Cambiar entre cuadrícula y lista";
		else if (nextFreeBtn != null && nextFreeBtn.isVisible() && nextFreeBtn.isMouseOver(mx, my)) tip = "Te quedas la primera subregión libre y la selecciona";
		else if (actUnclaimBtn != null && actUnclaimBtn.isVisible() && actUnclaimBtn.isMouseOver(mx, my)) {
			String me = player();
			boolean others = selectedSubs().stream().anyMatch(s -> subClaimed(s) && !me.equals(s.claimedBy));
			tip = others ? "Quitar quién la lleva (OP)" : "Dejar de llevarla";
		}
		if (tip != null) {
			c.setTooltipForNextFrame(font, Component.literal(tip), mx, my);
			return;
		}
		if (activeTab == MainTab.MATERIALS) renderMaterialTooltip(c, mx, my);
		else if (!draggingSel) renderSubTooltip(c, mx, my);
	}

	private void renderSubTooltip(GuiGraphicsExtractor c, int mx, int my) {
		if (!gridView()) return; // en la lista ya se ve todo
		List<MaterialList.SubregionInfo> subs = filteredSubregions();
		int idx = subIndexAt(subs.size(), mx, my, false);
		if (idx < 0) return;
		var s = subs.get(idx);
		List<Component> tip = new ArrayList<>();
		tip.add(Component.literal("§f" + s.name));
		tip.add(Component.literal("§7" + statusLabel(s) + (subClaimed(s) ? " §8· §f" + whoLabel(s) : "")));
		tip.add(Component.literal("§7" + formatCount(s.placedBlocks) + " / " + formatCount(s.totalBlocks) + " bloques §8(" + pct(s) + "%)"));
		c.setComponentTooltipForNextFrame(font, tip, mx, my);
	}

	private static int pct(MaterialList.SubregionInfo s) {
		return s.totalBlocks <= 0 ? 100 : (int) Math.floor(Math.min(1.0, s.placedBlocks / (double) s.totalBlocks) * 100);
	}

	private static String statusLabel(MaterialList.SubregionInfo s) {
		return subDone(s) ? "Lista" : subClaimed(s) ? "En obra" : "Libre";
	}

	private String whoLabel(MaterialList.SubregionInfo s) {
		return player().equals(s.claimedBy) ? "Tú" : s.claimedBy;
	}

	private int subColor(MaterialList.SubregionInfo s) {
		return subDone(s) ? DONE_GREEN : subClaimed(s) ? Theme428.BRAND : Theme428.TEXT_SECONDARY;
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

	private void renderMaterialTooltip(GuiGraphicsExtractor c, int mx, int my) {
		String player = player();
		List<MaterialEntry> entries = filteredMaterials(player);
		int idx = materialIndexAt(entries, mx, my);
		if (idx < 0) return;
		MaterialEntry entry = entries.get(idx);
		int by = rowY(idx) + (MAT_ROW_H - BTN_H) / 2;
		if (mx >= btnX() && mx < btnX() + BTN_W && my >= by && my < by + BTN_H) {
			String b = buttonLabel(entry, player);
			if (b != null) {
				c.setTooltipForNextFrame(font, Component.literal(b.equals("Lo traigo")
					? "Te apuntas a traerlo: sale en tu HUD hasta que esté"
					: player.equals(entry.claimedBy) ? "Dejar de traerlo" : "Quitar a " + entry.claimedBy + " (OP)"), mx, my);
				return;
			}
		}
		int missing = entry.missing();
		List<Component> tip = new ArrayList<>();
		tip.add(Component.literal("\u00A7f" + entry.itemName + " \u00A78(" + entry.itemId + ")"));
		tip.add(Component.literal("\u00A77Total: \u00A7f" + formatCount(entry.total) + " ítems \u00A78(" + formatVerbose(entry.total) + ")"));
		if (entry.placed > 0 || entry.available > 0) {
			tip.add(Component.literal("\u00A77En obra: \u00A7f" + formatCount(entry.placed) + " \u00A78· \u00A77Almacén: \u00A7f" + formatCount(entry.available)));
		}
		if (missing > 0) {
			tip.add(Component.literal("\u00A77Falta: \u00A7f" + formatCount(missing) + " ítems \u00A78(" + formatVerbose(missing) + ")"));
		} else {
			tip.add(Component.literal("\u00A7a\u2713 Material completo"));
		}
		if (claimable(entry)) tip.add(Component.literal("\u00A78Shift+clic para marcarlo y reclamar varios a la vez"));
		c.setComponentTooltipForNextFrame(font, tip, mx, my);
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

	private void renderMaterialsTab(GuiGraphicsExtractor c, int mx, int my, float d) {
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
		c.text(font, "ÍTEM", rowX + 28, colY + 3, Theme428.TEXT_MUTED, false);
		c.text(font, "PROGRESO", progX(), colY + 3, Theme428.TEXT_MUTED, false);
		c.text(font, "FALTA", missX(), colY + 3, Theme428.TEXT_MUTED, false);
		c.text(font, "QUIÉN", whoX(), colY + 3, Theme428.TEXT_MUTED, false);

		// Pie: total que falta y ayuda.
		int footerTop = panelY + panelH - 36;
		Theme428.drawFooter(c, panelX, footerTop, panelW, panelY + panelH);
		long missingTotal = 0;
		for (MaterialEntry e : entries()) missingTotal += Math.max(0, e.missing());
		String foot;
		if (flash != null && System.currentTimeMillis() < flashUntil) foot = flash;
		else if (missingTotal == 0) foot = "\u2713 Material completo";
		else foot = "Falta " + formatAmount((int) Math.min(Integer.MAX_VALUE, missingTotal)) + " · Shift+clic marca varios";
		int footRight = copyBtn.isVisible() ? copyBtn.getX() - 8 : panelX + panelW - 12;
		c.text(font, Theme428.ellipsize(font, foot, footRight - panelX - 14), panelX + 14, panelY + panelH - 22, Theme428.TEXT_SECONDARY, false);

		int viewH = lBottom - lTop;
		if (entries.isEmpty()) {
			String msg = entries().isEmpty() ? "Este proyecto no tiene materiales." : matFilter == MatFilter.MINE && searchField.getValue().isBlank()
				? "No te has apuntado a traer nada." : "Sin resultados.";
			c.centeredText(font, msg, width / 2, lTop + viewH / 2 - 4, Theme428.TEXT_SECONDARY);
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
			c.text(font, Theme428.ellipsize(font, entry.itemName, px - 10 - (rowX + 28)), rowX + 28, ty,
				done ? Theme428.TEXT_MUTED : Theme428.TEXT_PRIMARY, false);

			Theme428.drawProgressBar(c, px, rowY + MAT_ROW_H / 2 - 2, 100, 4, ratio, done ? DONE_GREEN : Theme428.BRAND);
			c.text(font, done ? "\u2713 Listo" : formatAmount(missing), fx, ty, done ? DONE_GREEN : Theme428.BRAND, false);

			if (claimed(entry)) {
				PlayerInfo online = minecraft.getConnection() != null ? minecraft.getConnection().getPlayerInfo(entry.claimedBy) : null;
				int nx = wx;
				if (online != null) {
					PlayerFaceExtractor.extractRenderState(c, online.getSkin(), wx, rowY + (MAT_ROW_H - 10) / 2, 10);
					nx += 14;
				}
				boolean me = player.equals(entry.claimedBy);
				c.text(font, Theme428.ellipsize(font, me ? "Tú" : entry.claimedBy, wx + 96 - nx), nx, ty,
					me ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
			} else {
				c.text(font, "\u2014", wx, ty, Theme428.TEXT_MUTED, false);
			}

			String label = buttonLabel(entry, player);
			if (label != null) {
				int by = rowY + (MAT_ROW_H - BTN_H) / 2;
				boolean bh = inList && mx >= bx && mx < bx + BTN_W && my >= by && my < by + BTN_H;
				boolean primary = label.equals("Lo traigo");
				int bbg = primary ? (bh ? 0xFFFFFFFF : 0xFFE4E4EA) : (bh ? 0xFF2E2E38 : 0xFF1D1D24);
				int bborder = primary ? 0xFFFFFFFF : (bh ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
				Theme428.drawCard(c, bx, by, BTN_W, BTN_H, bbg, bborder);
				c.text(font, label, bx + (BTN_W - font.width(label)) / 2, by + 4,
					primary ? 0xFF101014 : Theme428.TEXT_PRIMARY, false);
			}
		}
		c.disableScissor();

		Theme428.drawScrollbar(c, scrollbarX(), lTop, lBottom,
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
		minecraft.keyboardHandler.setClipboard(sb.toString());
		showFlash("Copiado: " + missing.size() + (missing.size() == 1 ? " ítem" : " ítems"));
	}

	private void showFlash(String text) {
		flash = text;
		flashUntil = System.currentTimeMillis() + 2500;
	}

	private void renderSubregionsTab(GuiGraphicsExtractor c, int mx, int my, float d) {
		List<MaterialList.SubregionInfo> subs = filteredSubregions();
		int lTop = subListTop();
		int lBottom = listBottom();
		int maxScroll = Math.max(0, subContentH(subs.size()) - (lBottom - lTop));
		targetScroll = Math.max(0, Math.min(targetScroll, maxScroll));
		scroll += (targetScroll - scroll) * Math.min(1.0, d * 0.45 + 0.25);
		scroll = Math.max(0, Math.min(scroll, maxScroll));

		String player = player();
		int x0 = subLeftX(), cw = subContentW();

		// Leyenda
		int ly = lTop - 14;
		int lx = x0;
		lx = legend(c, lx, ly, CELL_FREE, CELL_FREE_BORDER, "libre");
		lx = legend(c, lx, ly, Theme428.BRAND, Theme428.BRAND, "en obra");
		lx = legend(c, lx, ly, Theme428.BRAND, Theme428.TEXT_PRIMARY, "tuya");
		legend(c, lx, ly, DONE_GREEN, DONE_GREEN, "lista");

		// Pie
		int footerTop = panelY + panelH - 36;
		Theme428.drawFooter(c, panelX, footerTop, panelW, panelY + panelH);
		String foot;
		if (flash != null && System.currentTimeMillis() < flashUntil) foot = flash;
		else foot = (gridView() ? "Clic en una celda para seleccionarla" : "Clic en una fila para seleccionarla")
			+ " · arrastra o Shift+clic para elegir varias";
		c.text(font, Theme428.ellipsize(font, foot, panelW - 28), panelX + 14, panelY + panelH - 22, Theme428.TEXT_SECONDARY, false);

		renderSidePanel(c);

		int viewH = lBottom - lTop;
		if (subs.isEmpty()) {
			String msg = list.subregions == null || list.subregions.isEmpty() ? "Este proyecto no tiene subregiones." : "Sin resultados.";
			c.centeredText(font, msg, x0 + cw / 2, lTop + viewH / 2 - 4, Theme428.TEXT_SECONDARY);
			return;
		}

		boolean inArea = my >= lTop && my < lBottom;
		int hoverIdx = draggingSel ? -1 : subIndexAt(subs.size(), mx, my, false);
		c.enableScissor(x0 - 2, lTop, x0 + cw + 2, lBottom);
		if (gridView()) {
			int cell = cellSize();
			for (int i = 0; i < subs.size(); i++) {
				int[] p = subPos(i);
				if (p[1] + cell < lTop || p[1] > lBottom) continue;
				var s = subs.get(i);
				boolean mine = player.equals(s.claimedBy);
				boolean sel = subSel.contains(s.name);
				int fill = subDone(s) ? DONE_GREEN : subClaimed(s) ? Theme428.BRAND : CELL_FREE;
				int border = sel ? Theme428.TEXT_PRIMARY : mine && !subDone(s) ? Theme428.TEXT_PRIMARY
					: i == hoverIdx ? Theme428.BORDER_BRIGHT : subFree(s) ? CELL_FREE_BORDER : fill;
				c.fill(p[0], p[1], p[0] + cell, p[1] + cell, fill);
				// Progreso de bloques: franja inferior en las que aún no están listas.
				if (!subDone(s) && s.totalBlocks > 0 && s.placedBlocks > 0 && cell >= 10) {
					int w = Math.max(1, (int) ((cell - 2) * Math.min(1.0, s.placedBlocks / (double) s.totalBlocks)));
					c.fill(p[0] + 1, p[1] + cell - 3, p[0] + 1 + w, p[1] + cell - 1, subClaimed(s) ? Theme428.BRAND_BORDER : 0xFF6A6A78);
				}
				c.outline(p[0], p[1], cell, cell, border);
				if (sel) c.outline(p[0] + 1, p[1] + 1, cell - 2, cell - 2, 0xFF101014);
				else if (i == hoverIdx) c.fill(p[0], p[1], p[0] + cell, p[1] + cell, 0x22FFFFFF);
			}
		} else {
			boolean compact = cw < 320; // sin sitio: fuera las columnas Quién y barra
			int statusX = compact ? x0 + cw - 6 - 34 - 58 : x0 + cw - 6 - 34 - 60 - 8 - 90 - 8 - 58;
			int whoX = statusX + 58;
			int barX = whoX + 90 + 8;
			for (int i = 0; i < subs.size(); i++) {
				int[] p = subPos(i);
				if (p[1] + SUB_ROW_H < lTop || p[1] > lBottom) continue;
				var s = subs.get(i);
				boolean sel = subSel.contains(s.name);
				boolean hover = inArea && i == hoverIdx;
				int bg = sel ? Theme428.CARD_SELECTED : subDone(s) ? Theme428.CARD_ALT_BG : hover ? Theme428.CARD_HOVER : Theme428.CARD_BG;
				Theme428.drawCard(c, x0, p[1], cw, SUB_ROW_H, bg, sel || hover ? Theme428.BORDER_BRIGHT : Theme428.BORDER_SUBTLE);
				if (sel) c.fill(x0, p[1], x0 + 2, p[1] + SUB_ROW_H, Theme428.TEXT_PRIMARY);
				int ty = p[1] + (SUB_ROW_H - 8) / 2;
				c.fill(x0 + 8, p[1] + SUB_ROW_H / 2 - 3, x0 + 14, p[1] + SUB_ROW_H / 2 + 3, subDone(s) ? DONE_GREEN : subClaimed(s) ? Theme428.BRAND : CELL_FREE_BORDER);
				c.text(font, Theme428.ellipsize(font, s.name, statusX - 10 - (x0 + 20)), x0 + 20, ty,
					subDone(s) ? Theme428.TEXT_MUTED : Theme428.TEXT_PRIMARY, false);
				c.text(font, statusLabel(s), statusX, ty, subColor(s), false);
				if (compact) {
					// nada
				} else if (subClaimed(s)) {
					PlayerInfo online = minecraft.getConnection() != null ? minecraft.getConnection().getPlayerInfo(s.claimedBy) : null;
					int nx = whoX;
					if (online != null) {
						PlayerFaceExtractor.extractRenderState(c, online.getSkin(), whoX, p[1] + (SUB_ROW_H - 10) / 2, 10);
						nx += 14;
					}
					boolean me = player.equals(s.claimedBy);
					c.text(font, Theme428.ellipsize(font, whoLabel(s), whoX + 90 - nx), nx, ty,
						me ? Theme428.TEXT_PRIMARY : Theme428.TEXT_SECONDARY, false);
				} else {
					c.text(font, "—", whoX, ty, Theme428.TEXT_MUTED, false);
				}
				float ratio = s.totalBlocks <= 0 ? 1f : Math.min(1f, s.placedBlocks / (float) s.totalBlocks);
				if (!compact) Theme428.drawProgressBar(c, barX, p[1] + SUB_ROW_H / 2 - 2, 60, 4, ratio, subDone(s) ? DONE_GREEN : subClaimed(s) ? Theme428.BRAND : Theme428.TEXT_SECONDARY);
				String pc = pct(s) + "%";
				c.text(font, pc, x0 + cw - 6 - font.width(pc), ty, Theme428.TEXT_MUTED, false);
			}
		}
		c.disableScissor();

		Theme428.drawScrollbar(c, scrollbarX(), lTop, lBottom, subContentH(subs.size()), viewH, scroll, draggingScrollbar);
	}

	private int legend(GuiGraphicsExtractor c, int x, int y, int fill, int border, String label) {
		c.fill(x, y, x + 8, y + 8, fill);
		c.outline(x, y, 8, 8, border);
		c.text(font, label, x + 12, y, Theme428.TEXT_MUTED, false);
		return x + 12 + font.width(label) + 12;
	}

	/** Panel de la derecha: lo seleccionado y sus acciones (los botones los coloca layoutSideButtons). */
	private void renderSidePanel(GuiGraphicsExtractor c) {
		int sx = sideX(), top = sideTop(), bottom = listBottom();
		Theme428.drawCard(c, sx, top, sideW(), bottom - top, Theme428.CARD_ALT_BG, Theme428.BORDER_SUBTLE);
		int tx = sx + 8, tw = sideW() - 16;
		List<MaterialList.SubregionInfo> sel = selectedSubs();
		if (sel.isEmpty()) {
			c.text(font, "SELECCIONADA", tx, top + 8, Theme428.TEXT_MUTED, false);
			int y = top + 24;
			for (var line : font.split(Component.literal(gridView()
				? "Elige una celda para ver quién la lleva y reclamarla. Arrastra para elegir varias."
				: "Elige una fila para ver quién la lleva y reclamarla. Arrastra para elegir varias."), tw)) {
				c.text(font, line, tx, y, Theme428.TEXT_SECONDARY, false);
				y += 10;
			}
			return;
		}
		if (sel.size() == 1) {
			var s = sel.get(0);
			c.text(font, "SELECCIONADA", tx, top + 8, Theme428.TEXT_MUTED, false);
			c.text(font, Theme428.ellipsize(font, s.name, tw), tx, top + 22, Theme428.TEXT_PRIMARY);
			String chip = statusLabel(s).toUpperCase(Locale.ROOT);
			Theme428.drawBadge(c, font, tx, top + 35, chip, 0xFF1A1A20, subColor(s));
			c.text(font, formatCount(s.placedBlocks) + " / " + formatCount(s.totalBlocks) + " bloques · " + pct(s) + "%",
				tx, top + 54, Theme428.TEXT_SECONDARY, false);
			float ratio = s.totalBlocks <= 0 ? 1f : Math.min(1f, s.placedBlocks / (float) s.totalBlocks);
			Theme428.drawProgressBar(c, tx, top + 66, tw, 4, ratio, subDone(s) ? DONE_GREEN : subClaimed(s) ? Theme428.BRAND : Theme428.TEXT_SECONDARY);
			String who = subClaimed(s) ? "La lleva: " + whoLabel(s) : "Nadie la lleva";
			c.text(font, Theme428.ellipsize(font, who, tw), tx, top + 75, subClaimed(s) ? Theme428.TEXT_PRIMARY : Theme428.TEXT_MUTED, false);
			return;
		}
		int free = 0, work = 0, done = 0;
		long placed = 0, total = 0;
		for (var s : sel) {
			if (subDone(s)) done++; else if (subClaimed(s)) work++; else free++;
			placed += Math.max(0, Math.min(s.placedBlocks, s.totalBlocks));
			total += Math.max(0, s.totalBlocks);
		}
		c.text(font, sel.size() + " SELECCIONADAS", tx, top + 8, Theme428.TEXT_MUTED, false);
		c.text(font, Theme428.ellipsize(font, free + " libres · " + work + " en obra · " + done + " listas", tw),
			tx, top + 22, Theme428.TEXT_SECONDARY, false);
		float ratio = total == 0 ? 1f : (float) placed / total;
		c.text(font, Math.round(ratio * 100) + "% de los bloques", tx, top + 36, Theme428.TEXT_SECONDARY, false);
		Theme428.drawProgressBar(c, tx, top + 48, tw, 4, ratio, Theme428.TEXT_SECONDARY);
	}

	private void subAction(String action) {
		String me = player();
		boolean op = isOp();
		int n = 0;
		for (var s : selectedSubs()) {
			boolean ok = switch (action) {
				case "claim" -> subFree(s);
				case "unclaim" -> subClaimed(s) && (me.equals(s.claimedBy) || op);
				case "done" -> !subDone(s);
				case "reopen" -> subDone(s);
				default -> false;
			};
			if (!ok) continue;
			ClientPlayNetworking.send(new ProjectSubregionActionPayload(list.name, s.name, action));
			applyLocal(s, action, me);
			n++;
		}
		if (n > 1) {
			String what = switch (action) {
				case "claim" -> "Reclamadas";
				case "unclaim" -> "Soltadas";
				case "done" -> "Marcadas como listas";
				default -> "Reabiertas";
			};
			showFlash(what + " " + n + " subregiones");
		}
	}

	/** Lo mismo que hará el servidor, para que se vea al momento (si lo rechaza, manda el estado real). */
	private static void applyLocal(MaterialList.SubregionInfo s, String action, String me) {
		switch (action) {
			case "claim" -> {
				s.claimedBy = me;
				if ("NONE".equals(s.status)) s.status = "CLAIMED";
			}
			case "unclaim" -> {
				s.claimedBy = null;
				if ("CLAIMED".equals(s.status)) s.status = "NONE";
			}
			case "done" -> {
				s.status = "DONE";
				if (!subClaimed(s)) s.claimedBy = me;
			}
			case "reopen" -> s.status = subClaimed(s) ? "CLAIMED" : "NONE";
			default -> {}
		}
	}

	private void claimNextFree() {
		List<MaterialList.SubregionInfo> pool = filteredSubregions();
		MaterialList.SubregionInfo next = pool.stream().filter(MaterialsDetailScreen::subFree).findFirst().orElse(null);
		if (next == null) {
			List<MaterialList.SubregionInfo> all = new ArrayList<>(list.subregions != null ? list.subregions : List.of());
			all.sort((a, b) -> naturalCompare(a.name, b.name));
			next = all.stream().filter(MaterialsDetailScreen::subFree).findFirst().orElse(null);
		}
		if (next == null) return;
		ClientPlayNetworking.send(new ProjectSubregionActionPayload(list.name, next.name, "claim"));
		applyLocal(next, "claim", player());
		subSel.clear();
		subSel.add(next.name);
		showFlash("Te quedas " + next.name);
		// Que se vea en pantalla
		List<MaterialList.SubregionInfo> shown = filteredSubregions();
		int idx = shown.indexOf(next);
		if (idx >= 0) {
			int y = subPos(idx)[1] + (int) Math.round(scroll) - subListTop();
			int h = gridView() ? cellSize() : SUB_ROW_H, viewH = listBottom() - subListTop();
			if (y < targetScroll) targetScroll = y;
			else if (y + h > targetScroll + viewH) targetScroll = y + h - viewH;
		}
	}

	/** Selecciona del ancla al índice dado: rectángulo en la cuadrícula, tramo en la lista. */
	private void selectRange(List<MaterialList.SubregionInfo> subs, int a, int b) {
		subSel.clear();
		if (a < 0 || b < 0) return;
		if (gridView()) {
			int cols = gridCols();
			int r0 = Math.min(a / cols, b / cols), r1 = Math.max(a / cols, b / cols);
			int c0 = Math.min(a % cols, b % cols), c1 = Math.max(a % cols, b % cols);
			for (int r = r0; r <= r1; r++) for (int col = c0; col <= c1; col++) {
				int i = r * cols + col;
				if (i < subs.size()) subSel.add(subs.get(i).name);
			}
		} else {
			for (int i = Math.min(a, b); i <= Math.max(a, b); i++) subSel.add(subs.get(i).name);
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event428, boolean doubleClick428) {
        double mx = event428.x(), my = event428.y(); int b = MouseButtons428.classic(event428);
		if (b == 0 && isCloseButtonHit(mx, my)) {
			minecraft.gui.setScreen(null);
			return true;
		}
		if (super.mouseClicked(event428, doubleClick428)) return true;
		if (b != 0) return false;

		if (activeTab == MainTab.MATERIALS) {
			String player = player();
			List<MaterialEntry> entries = filteredMaterials(player);
			if (scrollbarHit(mx, my)) return true;
			int idx = materialIndexAt(entries, mx, my);
			if (idx >= 0) {
				MaterialEntry entry = entries.get(idx);
				if (net.minecraft.client.Minecraft.getInstance().hasShiftDown()) {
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
			if (scrollbarHit(mx, my)) return true;
			List<MaterialList.SubregionInfo> subs = filteredSubregions();
			int idx = subIndexAt(subs.size(), mx, my, false);
			if (idx >= 0) {
				String name = subs.get(idx).name;
				if (net.minecraft.client.Minecraft.getInstance().hasShiftDown()) {
					if (!subSel.remove(name)) subSel.add(name);
				} else {
					subSel.clear();
					subSel.add(name);
					dragAnchor = idx;
					draggingSel = true;
				}
				return true;
			}
			// Clic en un hueco del área: deselecciona
			if (my >= subListTop() && my < listBottom() && mx >= subLeftX() && mx < subLeftX() + subContentW()) {
				subSel.clear();
				return true;
			}
		}
		return false;
	}

	private boolean scrollbarHit(double mx, double my) {
		int lTop = listTop(), lBottom = listBottom(), sbx = scrollbarX();
		if (maxScroll() <= 0 || mx < sbx - 4 || mx > sbx + 8 || my < lTop || my > lBottom) return false;
		draggingScrollbar = true;
		updateScrollFromMouse(my);
		return true;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event428, double dx, double dy) {
        double mx = event428.x(), my = event428.y(); int button = MouseButtons428.classic(event428);
		if (draggingScrollbar && button == 0) {
			updateScrollFromMouse(my);
			return true;
		}
		if (draggingSel && button == 0 && activeTab == MainTab.SUBREGIONS) {
			// Arrastrar fuera del área desplaza la vista
			if (my < subListTop()) targetScroll = Math.max(0, targetScroll - 8);
			else if (my > listBottom()) targetScroll = Math.min(maxScroll(), targetScroll + 8);
			List<MaterialList.SubregionInfo> subs = filteredSubregions();
			selectRange(subs, Math.min(dragAnchor, subs.size() - 1), subIndexAt(subs.size(), mx, my, true));
			return true;
		}
		return super.mouseDragged(event428, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event428) {
        double mx = event428.x(), my = event428.y(); int b = MouseButtons428.classic(event428);
		if (b == 0 && draggingScrollbar) { draggingScrollbar = false; return true; }
		if (b == 0 && draggingSel) { draggingSel = false; dragAnchor = -1; return true; }
		return super.mouseReleased(event428);
	}

	private void updateScrollFromMouse(double my) {
		int top = listTop(), viewH = listBottom() - top, max = maxScroll();
		if (max == 0) return;
		int totalH = contentH();
		int barH = Math.max(22, viewH * viewH / Math.max(1, totalH));
		double f = (my - top - barH / 2.0) / Math.max(1.0, viewH - barH);
		targetScroll = Math.max(0, Math.min(1, f)) * max;
		scroll = targetScroll;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double h, double v) {
		if (v != 0) {
			targetScroll = Math.max(0, Math.min(maxScroll(), targetScroll - v * 28));
			return true;
		}
		return super.mouseScrolled(mx, my, h, v);
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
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

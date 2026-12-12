package smp.carpet428.guides;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import smp.carpet428.Carpet428;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Guías del servidor en {@code <mundo>/data/carpet428_guides/<idioma>/}.
 * Cada guía es un {@code .md}; las carpetas son subcarpetas de un nivel. El orden se guarda en
 * {@code .carpet428_guide_order} (dentro de cada carpeta) y {@code .carpet428_folder_order} (en la raíz).
 * Lo que se borra va a {@code .papelera/} en vez de desaparecer.
 */
public final class GuideStore {
	public static final int MAX_MARKDOWN = 100_000;
	private static final Pattern NAME = Pattern.compile("[\\p{L}\\p{N} _'(),.!¡&+\\-]{1,64}");
	private static final Pattern RESERVED = Pattern.compile("(?i)(con|prn|aux|nul|com\\d|lpt\\d)");
	private static final String GUIDE_ORDER = ".carpet428_guide_order";
	private static final String FOLDER_ORDER = ".carpet428_folder_order";
	private static final String TRASH = ".papelera";
	private static final List<String> LANGS = List.of("en", "es");
	private static Path baseDir;
	private static final Map<String, LangStore> stores = new LinkedHashMap<>();

	private GuideStore() {}

	public static void load(MinecraftServer server) {
		loadFrom(server.getWorldPath(LevelResource.ROOT).resolve("data").resolve("carpet428_guides"));
	}

	/** Carga las guías de {@code base} (una carpeta por idioma). */
	static void loadFrom(Path base) {
		baseDir = base;
		stores.clear();
		for (String lang : LANGS) stores.put(lang, new LangStore(baseDir.resolve(lang)));
		reload();
	}

	public static GuideLibrary library(String lang) {
		LangStore s = stores.get(lang);
		return s == null ? new GuideLibrary() : new GuideLibrary(new ArrayList<>(s.folders), new ArrayList<>(s.guides));
	}

	public static String defaultLang() { return "es"; }

	public static void reload() { for (LangStore s : stores.values()) s.reload(); }

	/** Nombre válido para guía o carpeta (también como nombre de archivo en Windows). */
	public static boolean valid(String name) {
		return name != null && NAME.matcher(name).matches() && !name.startsWith(".") && !name.startsWith(" ")
			&& !name.endsWith(".") && !name.endsWith(" ") && !RESERVED.matcher(name).matches();
	}

	// ---- Guías ----

	public static boolean save(String lang, String folder, String title, String markdown) {
		LangStore s = stores.get(lang);
		if (s == null || !validFolder(s, folder) || !valid(title) || markdown == null || markdown.length() > MAX_MARKDOWN) return false;
		try {
			write(s.guidePath(folder, title), markdown);
			s.reload();
			return true;
		} catch (Exception e) {
			Carpet428.LOGGER.error("Could not save guide {}/{} in {}", folder, title, lang, e);
			return false;
		}
	}

	/** Crea una guía nueva; si el título ya existe le añade " 2", " 3"… */
	public static boolean create(String lang, String folder, String title, String markdown) {
		LangStore s = stores.get(lang);
		if (s == null || !validFolder(s, folder) || !valid(title)) return false;
		String unique = s.freeTitle(folder, title);
		if (unique == null) return false;
		String body = markdown == null || markdown.isEmpty() ? "# " + unique + "\n\n" : markdown;
		if (!save(lang, folder, unique, body)) return false;
		s.appendToOrder(folder, unique);
		return true;
	}

	public static boolean rename(String lang, String folder, String oldTitle, String newTitle) {
		LangStore s = stores.get(lang);
		if (s == null || !validFolder(s, folder) || !valid(oldTitle) || !valid(newTitle) || oldTitle.equals(newTitle)) return false;
		Path from = s.guidePath(folder, oldTitle), to = s.guidePath(folder, newTitle);
		if (!Files.isRegularFile(from) || (Files.exists(to) && !oldTitle.equalsIgnoreCase(newTitle))) return false;
		try {
			Files.move(from, to);
			List<String> order = new ArrayList<>(s.order(folder));
			int i = order.indexOf(oldTitle);
			if (i >= 0) order.set(i, newTitle);
			s.writeGuideOrder(folder, order);
			s.reload();
			return true;
		} catch (Exception e) {
			return false;
		}
	}

	public static boolean delete(String lang, String folder, String title) {
		LangStore s = stores.get(lang);
		if (s == null || !validFolder(s, folder) || !valid(title)) return false;
		Path path = s.guidePath(folder, title);
		if (!Files.isRegularFile(path)) return false;
		try {
			s.trash(path, (folder.isEmpty() ? "" : folder + " - ") + title + ".md");
			List<String> order = new ArrayList<>(s.order(folder));
			order.remove(title);
			s.writeGuideOrder(folder, order);
			s.reload();
			return true;
		} catch (Exception e) {
			Carpet428.LOGGER.error("Could not delete guide {}/{}", folder, title, e);
			return false;
		}
	}

	public static boolean move(String lang, String folder, String title, int direction) {
		LangStore s = stores.get(lang);
		if (s == null || !validFolder(s, folder)) return false;
		List<String> order = new ArrayList<>(s.order(folder));
		int index = order.indexOf(title), target = index + direction;
		if (index < 0 || target < 0 || target >= order.size()) return false;
		Collections.swap(order, index, target);
		try { s.writeGuideOrder(folder, order); s.reload(); return true; } catch (Exception e) { return false; }
	}

	public static boolean moveTo(String lang, String folder, String title, int targetIndex) {
		LangStore s = stores.get(lang);
		if (s == null || !validFolder(s, folder)) return false;
		List<String> order = new ArrayList<>(s.order(folder));
		int index = order.indexOf(title);
		if (index < 0 || targetIndex < 0 || targetIndex >= order.size() || index == targetIndex) return false;
		order.remove(index);
		order.add(targetIndex, title);
		try { s.writeGuideOrder(folder, order); s.reload(); return true; } catch (Exception e) { return false; }
	}

	/** Mueve una guía a otra carpeta ("" = raíz). Si allí ya hay una con ese título, la renombra. */
	public static boolean setFolder(String lang, String folder, String title, String newFolder) {
		LangStore s = stores.get(lang);
		if (s == null || !validFolder(s, folder) || !validFolder(s, newFolder) || !valid(title) || folder.equals(newFolder)) return false;
		Path from = s.guidePath(folder, title);
		String unique = s.freeTitle(newFolder, title);
		if (!Files.isRegularFile(from) || unique == null) return false;
		try {
			Files.createDirectories(s.folderDir(newFolder));
			Files.move(from, s.guidePath(newFolder, unique));
			List<String> old = new ArrayList<>(s.order(folder));
			old.remove(title);
			s.writeGuideOrder(folder, old);
			s.reload();
			s.appendToOrder(newFolder, unique);
			return true;
		} catch (Exception e) {
			Carpet428.LOGGER.error("Could not move guide {}/{} to {}", folder, title, newFolder, e);
			return false;
		}
	}

	// ---- Carpetas ----

	public static boolean createFolder(String lang, String name) {
		LangStore s = stores.get(lang);
		if (s == null || !valid(name)) return false;
		String unique = name;
		for (int n = 2; s.folders.stream().anyMatch(unique::equalsIgnoreCase); n++) {
			unique = name + " " + n;
			if (!valid(unique)) return false;
		}
		try {
			Files.createDirectories(s.folderDir(unique));
			List<String> order = new ArrayList<>(s.folders);
			order.add(unique);
			s.writeFolderOrder(order);
			s.reload();
			return true;
		} catch (Exception e) {
			return false;
		}
	}

	public static boolean renameFolder(String lang, String oldName, String newName) {
		LangStore s = stores.get(lang);
		if (s == null || !s.folders.contains(oldName) || !valid(newName) || oldName.equals(newName)) return false;
		if (!oldName.equalsIgnoreCase(newName) && s.folders.stream().anyMatch(newName::equalsIgnoreCase)) return false;
		try {
			Files.move(s.folderDir(oldName), s.folderDir(newName));
			List<String> order = new ArrayList<>(s.folders);
			order.set(order.indexOf(oldName), newName);
			s.writeFolderOrder(order);
			s.reload();
			return true;
		} catch (Exception e) {
			return false;
		}
	}

	/** Manda la carpeta entera (con sus guías) a la papelera. */
	public static boolean deleteFolder(String lang, String name) {
		LangStore s = stores.get(lang);
		if (s == null || !s.folders.contains(name)) return false;
		try {
			s.trash(s.folderDir(name), name);
			List<String> order = new ArrayList<>(s.folders);
			order.remove(name);
			s.writeFolderOrder(order);
			s.reload();
			return true;
		} catch (Exception e) {
			Carpet428.LOGGER.error("Could not delete guide folder {}", name, e);
			return false;
		}
	}

	public static boolean moveFolder(String lang, String name, int direction) {
		LangStore s = stores.get(lang);
		if (s == null) return false;
		List<String> order = new ArrayList<>(s.folders);
		int index = order.indexOf(name), target = index + direction;
		if (index < 0 || target < 0 || target >= order.size()) return false;
		Collections.swap(order, index, target);
		try { s.writeFolderOrder(order); s.reload(); return true; } catch (Exception e) { return false; }
	}

	private static boolean validFolder(LangStore s, String folder) {
		return folder != null && (folder.isEmpty() || s.folders.contains(folder));
	}

	private static void write(Path target, String content) throws IOException {
		Files.createDirectories(target.getParent());
		Path temp = target.resolveSibling("." + target.getFileName() + ".tmp");
		Files.writeString(temp, content);
		Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
	}

	private static final class LangStore {
		final Path dir;
		List<String> folders = List.of();
		List<GuideDocument> guides = List.of();
		final Map<String, List<String>> orders = new LinkedHashMap<>();

		LangStore(Path dir) { this.dir = dir; }

		Path folderDir(String folder) { return folder.isEmpty() ? dir : dir.resolve(folder); }
		Path guidePath(String folder, String title) { return folderDir(folder).resolve(title + ".md"); }
		List<String> order(String folder) { return orders.getOrDefault(folder, List.of()); }

		@org.jetbrains.annotations.Nullable String freeTitle(String folder, String title) {
			String unique = title;
			for (int n = 2; Files.exists(guidePath(folder, unique)); n++) {
				unique = title + " " + n;
				if (!valid(unique)) return null;
			}
			return unique;
		}

		void reload() {
			orders.clear();
			List<GuideDocument> all = new ArrayList<>();
			List<String> found = new ArrayList<>();
			try {
				Files.createDirectories(dir);
				try (var entries = Files.list(dir)) {
					entries.filter(Files::isDirectory).map(p -> p.getFileName().toString()).filter(GuideStore::valid).forEach(found::add);
				}
			} catch (Exception e) {
				Carpet428.LOGGER.error("Could not list guide folders in {}", dir, e);
			}
			folders = arrange(found, readLines(dir.resolve(FOLDER_ORDER)));
			all.addAll(loadFolder(""));
			for (String folder : folders) all.addAll(loadFolder(folder));
			guides = List.copyOf(all);
		}

		private List<GuideDocument> loadFolder(String folder) {
			Path folderDir = folderDir(folder);
			Map<String, GuideDocument> byTitle = new LinkedHashMap<>();
			try (var files = Files.list(folderDir)) {
				files.filter(p -> Files.isRegularFile(p) && p.getFileName().toString().toLowerCase().endsWith(".md")).forEach(p -> {
					String name = p.getFileName().toString();
					String title = name.substring(0, name.length() - 3);
					if (!valid(title)) return;
					try {
						byTitle.put(title, new GuideDocument(folder, title, Files.readString(p)));
					} catch (Exception e) {
						Carpet428.LOGGER.warn("Could not read guide {}", p, e);
					}
				});
			} catch (Exception e) {
				Carpet428.LOGGER.error("Could not reload guides from {}", folderDir, e);
			}
			List<String> order = arrange(new ArrayList<>(byTitle.keySet()), readLines(folderDir.resolve(GUIDE_ORDER)));
			orders.put(folder, order);
			return order.stream().map(byTitle::get).toList();
		}

		/** Primero lo que está en el archivo de orden; lo demás detrás, por orden alfabético. */
		private static List<String> arrange(List<String> present, List<String> requested) {
			List<String> out = new ArrayList<>();
			for (String name : requested) if (present.contains(name) && !out.contains(name)) out.add(name);
			List<String> rest = new ArrayList<>(present);
			rest.removeAll(out);
			rest.sort(Comparator.comparing(n -> n, String.CASE_INSENSITIVE_ORDER));
			out.addAll(rest);
			return List.copyOf(out);
		}

		void appendToOrder(String folder, String title) {
			List<String> order = new ArrayList<>(order(folder));
			order.remove(title);
			order.add(title);
			try { writeGuideOrder(folder, order); reload(); } catch (Exception ignored) { }
		}

		void writeGuideOrder(String folder, List<String> value) throws IOException {
			Files.createDirectories(folderDir(folder));
			Files.write(folderDir(folder).resolve(GUIDE_ORDER), value);
		}

		void writeFolderOrder(List<String> value) throws IOException {
			Files.createDirectories(dir);
			Files.write(dir.resolve(FOLDER_ORDER), value);
		}

		void trash(Path source, String label) throws IOException {
			Path trash = dir.resolve(TRASH);
			Files.createDirectories(trash);
			String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
			Files.move(source, trash.resolve(stamp + " " + label));
		}

		private static List<String> readLines(Path file) {
			try { return Files.isRegularFile(file) ? Files.readAllLines(file) : List.of(); } catch (Exception e) { return List.of(); }
		}
	}
}

package dev.flowza.launcher.core;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.flowza.shared.Daily;
import dev.flowza.shared.Market;
import dev.flowza.shared.Purse;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** The shop, your coins and what you own and wear, in the same files the game uses. */
public final class Wardrobe {
	private static final Path FILE = Settings.HOME.resolve("wardrobe.json");

	/** What the owner posted, as the game last heard it from the server. */
	private static final Path BOARD = Settings.HOME.resolve("board.json");

	public record News(String title, String text, long time) {
	}

	private static final class Board {
		Market market = new Market();
		List<News> news = List.of();
	}

	private final Map<String, Cosmetic> shop = new LinkedHashMap<>();
	private final Map<String, Cosmetic> own = new LinkedHashMap<>();
	/** The ones that came with Flow. The server adds more to the shop later. */
	private final Set<String> bundled = new HashSet<>();
	private Purse saved = new Purse();
	private Board board = new Board();

	public Wardrobe() {
		// The mod inside the launcher carries Flow's cosmetics.
		try (InputStream jar = Wardrobe.class.getResourceAsStream("/flow-client.jar"); ZipInputStream zip = new ZipInputStream(jar)) {
			for (ZipEntry e = zip.getNextEntry(); e != null; e = zip.getNextEntry()) {
				if (e.getName().equals("assets/flow/cosmetics.json")) {
					JsonObject all = JsonParser.parseString(new String(zip.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
					all.entrySet().forEach(c -> shop.put(c.getKey(), new Cosmetic(c.getKey(), c.getValue().toString())));
					break;
				}
			}
		} catch (IOException | RuntimeException e) {
			System.err.println("Could not read Flow's cosmetics: " + e);
		}
		bundled.addAll(shop.keySet());
		folder(Settings.HOME.resolve("shop"), shop);
		reload();
	}

	private static void folder(Path folder, Map<String, Cosmetic> into) {
		if (!Files.isDirectory(folder)) {
			return;
		}
		try (Stream<Path> files = Files.list(folder)) {
			for (Path file : files.filter(f -> f.toString().endsWith(".json")).sorted().toList()) {
				String name = file.getFileName().toString();
				try {
					into.putIfAbsent(name.substring(0, name.length() - 5), new Cosmetic(name.substring(0, name.length() - 5), Files.readString(file)));
				} catch (IOException | RuntimeException e) {
					System.err.println("Skipped " + file + ": " + e);
				}
			}
		} catch (IOException e) {
			System.err.println("Could not look in " + folder + ": " + e);
		}
	}

	/** Reads the files again, because the game changes them too. */
	public void reload() {
		own.clear();
		folder(Settings.HOME.resolve("cosmetics"), own);
		if (Files.exists(FILE)) {
			try {
				Purse read = Net.GSON.fromJson(Files.readString(FILE), Purse.class);
				if (read != null && read.whole()) {
					saved = read;
				}
			} catch (IOException | RuntimeException e) {
				System.err.println("Could not read " + FILE + ": " + e);
			}
		}
		if (Files.exists(BOARD)) {
			try {
				Board read = Net.GSON.fromJson(Files.readString(BOARD), Board.class);
				if (read != null && read.market != null && read.news != null) {
					board = read;
				}
			} catch (IOException | RuntimeException e) {
				System.err.println("Could not read " + BOARD + ": " + e);
			}
		}
	}

	private void save() throws IOException {
		Files.createDirectories(FILE.getParent());
		Path tmp = FILE.resolveSibling("wardrobe.json.new");
		Files.writeString(tmp, Net.GSON.toJson(saved));
		Files.move(tmp, FILE, StandardCopyOption.REPLACE_EXISTING);
	}

	public int coins() {
		return saved.coins;
	}

	/** What can be bought now, with the things that are only here for a season first. */
	public Collection<Cosmetic> shop() {
		return shop.values().stream().filter(this::sold).sorted(Comparator.comparing(c -> c.season == null)).toList();
	}

	public List<News> news() {
		return board.news;
	}

	private boolean sold(Cosmetic c) {
		return !board.market.hidden.contains(c.id) && (c.season == null || c.season.on(Daily.today(), board.market.seasons));
	}

	/** Everything you can put on, your own creations first. */
	public List<Cosmetic> mine() {
		List<Cosmetic> all = new ArrayList<>(own.values());
		shop.values().stream().filter(this::owns).forEach(all::add);
		return all;
	}

	public boolean owns(Cosmetic c) {
		return c.data.price == 0 || saved.owned.contains(c.id) || own.containsKey(c.id);
	}

	/** The same three as in the game. */
	public List<Cosmetic> today() {
		List<String> always = bundled.stream().filter(id -> shop.get(id).data.price > 0 && shop.get(id).season == null).toList();
		return Daily.deals(always, Daily.today()).stream().map(shop::get).toList();
	}

	public int price(Cosmetic c) {
		return board.market.price(c.id, c.data.price, today().contains(c), System.currentTimeMillis());
	}

	public boolean buy(Cosmetic c) throws IOException {
		reload();
		int price = price(c);
		if (owns(c) || !sold(c) || saved.coins < price) {
			return false;
		}
		saved.coins -= price;
		saved.owned.add(c.id);
		// The game tells the server about it the next time it is online.
		saved.pending.add(c.id);
		save();
		return true;
	}

	public boolean wears(Cosmetic c) {
		return c.id.equals(saved.worn.get(c.type.name()));
	}

	public void wear(Cosmetic c, boolean on) throws IOException {
		reload();
		if (on) {
			saved.worn.put(c.type.name(), c.id);
		} else {
			saved.worn.remove(c.type.name(), c.id);
		}
		save();
	}

	public List<Cosmetic> worn() {
		return saved.worn.values().stream().map(id -> own.containsKey(id) ? own.get(id) : shop.get(id)).filter(c -> c != null && owns(c)).toList();
	}

	/** What you wear, but with this one on instead. */
	public List<Cosmetic> trying(Cosmetic c) {
		List<Cosmetic> all = new ArrayList<>(worn());
		if (c != null) {
			all.removeIf(w -> w.type == c.type);
			all.add(c);
		}
		return all;
	}
}

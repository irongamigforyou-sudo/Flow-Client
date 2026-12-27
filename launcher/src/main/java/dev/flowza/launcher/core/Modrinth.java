package dev.flowza.launcher.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Finds and installs content from modrinth.com. */
public final class Modrinth {
	private static final String API = "https://api.modrinth.com/v2";

	/** Tuned for frame rate and a lean network path. Each one is picked for the profile's exact version. */
	public static final List<String> SPEED_PACK = List.of("fabric-api", "sodium", "lithium", "ferrite-core", "immediatelyfast",
		"entityculling", "moreculling", "badoptimizations", "krypton", "dynamic-fps", "modmenu");

	public enum Kind {
		MOD("mod", "mods"), RESOURCE_PACK("resourcepack", "resourcepacks"), SHADER("shader", "shaderpacks");

		final String type;
		public final String folder;

		Kind(String type, String folder) {
			this.type = type;
			this.folder = folder;
		}
	}

	/** How search results are sorted, with the names the page shows. */
	public enum Sort {
		RELEVANCE("Best match"), DOWNLOADS("Most downloads"), FOLLOWS("Most followed"), UPDATED("Recently updated"), NEWEST("Newest");

		private final String title;

		Sort(String title) {
			this.title = title;
		}

		@Override
		public String toString() {
			return title;
		}
	}

	public record Hit(String id, String title, String description, String icon, String author, long downloads, long follows, Instant updated,
		String page, List<String> tags) {
	}

	/** One page of a search, and how many results there are in all. */
	public record Found(List<Hit> hits, int total) {
	}

	/** What a look for updates found: the version numbers in use, and the newer build of each project that has one. */
	public record Updates(Map<String, String> numbers, Map<String, JsonObject> builds) {
		public String number(String project) {
			return text(builds.get(project), "version_number");
		}
	}

	private Modrinth() {
	}

	public static List<Hit> search(String query, Kind kind, String minecraft, int offset) throws IOException, InterruptedException {
		return search(query, kind, minecraft, query.isBlank() ? Sort.DOWNLOADS : Sort.RELEVANCE, List.of(), offset).hits;
	}

	/** Every tag has to fit, so more of them give fewer results. */
	public static Found search(String query, Kind kind, String minecraft, Sort sort, Collection<String> tags, int offset) throws IOException, InterruptedException {
		StringBuilder facets = new StringBuilder("[[\"project_type:" + kind.type + "\"],[\"versions:" + minecraft + "\"]"
			+ (kind == Kind.MOD ? ",[\"categories:fabric\"],[\"client_side:required\",\"client_side:optional\"]" : ""));
		tags.forEach(t -> facets.append(",[\"categories:").append(t).append("\"]"));
		facets.append("]");
		JsonObject r = Net.get(API + "/search?limit=20&offset=" + offset + "&index=" + sort.name().toLowerCase(Locale.ROOT)
			+ "&query=" + enc(query) + "&facets=" + enc(facets.toString())).getAsJsonObject();
		List<Hit> hits = new ArrayList<>();
		for (JsonElement e : r.getAsJsonArray("hits")) {
			JsonObject o = e.getAsJsonObject();
			hits.add(new Hit(text(o, "project_id"), text(o, "title"), text(o, "description"), text(o, "icon_url"), text(o, "author"),
				o.get("downloads").getAsLong(), o.get("follows").getAsLong(), Instant.parse(text(o, "date_modified")),
				"https://modrinth.com/" + kind.type + "/" + enc(text(o, "slug")), strings(o.getAsJsonArray("display_categories"))));
		}
		return new Found(hits, r.get("total_hits").getAsInt());
	}

	private static List<String> strings(JsonArray a) {
		return a == null ? List.of() : a.asList().stream().map(JsonElement::getAsString).toList();
	}

	/** The best version for this profile: newest release, or newest of anything when there is no release. */
	private static JsonObject pick(String project, Kind kind, String minecraft) throws IOException, InterruptedException {
		String loaders = kind == Kind.MOD ? "&loaders=" + enc("[\"fabric\"]") : "";
		JsonArray versions = Net.get(API + "/project/" + enc(project) + "/version?game_versions=" + enc("[\"" + minecraft + "\"]") + loaders).getAsJsonArray();
		for (JsonElement v : versions) {
			if ("release".equals(text(v.getAsJsonObject(), "version_type"))) {
				return v.getAsJsonObject();
			}
		}
		return versions.isEmpty() ? null : versions.get(0).getAsJsonObject();
	}

	/** Installs a project and whatever it needs. Returns false when it has no build for this Minecraft version. */
	public static boolean install(Profile profile, String project, Kind kind) throws IOException, InterruptedException {
		boolean ok = install(profile, project, kind, false, new HashSet<>());
		profile.save();
		return ok;
	}

	private static boolean install(Profile profile, String project, Kind kind, boolean dependency, Set<String> seen)
		throws IOException, InterruptedException {
		JsonObject version = pick(project, kind, profile.minecraft);
		return version != null && installVersion(profile, version, kind, dependency, seen);
	}

	static boolean installVersion(Profile profile, JsonObject version, Kind kind, boolean dependency, Set<String> seen)
		throws IOException, InterruptedException {
		String project = text(version, "project_id");
		if (!seen.add(project)) {
			return true;
		}
		Profile.Item old = profile.find(project);
		if (old == null || !old.version.equals(text(version, "id"))) {
			boolean wasOff = old != null && !profile.enabled(old);
			JsonObject file = primaryFile(version);
			String name = safeName(text(file, "filename"));
			Path to = profile.folder(kind.folder).resolve(name);
			Net.download(new Net.Download(fromModrinth(text(file, "url")), to, text(file.getAsJsonObject("hashes"), "sha512"), 0));
			if (old != null) {
				if (!old.file.equals(name)) {
					profile.remove(old);
				} else {
					profile.items.remove(old);
				}
			}
			JsonObject info = Net.get(API + "/project/" + project).getAsJsonObject();
			Profile.Item item = new Profile.Item();
			item.project = project;
			item.version = text(version, "id");
			item.number = text(version, "version_number");
			item.file = name;
			item.title = text(info, "title");
			item.icon = text(info, "icon_url");
			item.folder = kind.folder;
			item.dependency = dependency && (old == null || old.dependency);
			profile.items.add(item);
			if (wasOff) {
				profile.setEnabled(item, false);
			}
		} else if (!dependency) {
			old.dependency = false;
		}
		for (JsonElement e : version.getAsJsonArray("dependencies")) {
			JsonObject d = e.getAsJsonObject();
			if ("required".equals(text(d, "dependency_type")) && !text(d, "project_id").isEmpty() && profile.find(text(d, "project_id")) == null) {
				install(profile, text(d, "project_id"), Kind.MOD, true, seen);
			}
		}
		return true;
	}

	/** Returns the names of the pack's mods that don't support this Minecraft version yet. */
	public static List<String> installSpeedPack(Profile profile, Net.Progress progress) throws IOException, InterruptedException {
		List<String> missing = new ArrayList<>();
		int i = 0;
		for (String slug : SPEED_PACK) {
			progress.update("Adding speed mods", i++ / (double) SPEED_PACK.size());
			if (!install(profile, slug, Kind.MOD)) {
				missing.add(slug);
			}
		}
		profile.speedPackInstalled = true;
		profile.save();
		return missing;
	}

	/** Moves every Modrinth item in the profile to its newest build. Returns how many changed. */
	public static int updateAll(Profile profile, Net.Progress progress) throws IOException, InterruptedException {
		progress.update("Looking for updates", -1);
		Updates updates = check(List.copyOf(profile.items), profile.minecraft);
		return update(profile, updates, updates.builds.keySet(), progress);
	}

	/** Looks everything up at once, so it is quick no matter how many mods there are. Changes nothing. */
	public static Updates check(List<Profile.Item> items, String minecraft) throws IOException, InterruptedException {
		Map<String, String> numbers = new HashMap<>();
		Map<String, JsonObject> builds = new HashMap<>();
		Map<String, JsonObject> now = Importer.versionsById(items.stream().map(i -> i.version).toList());
		for (Kind kind : Kind.values()) {
			Map<String, Profile.Item> byHash = new HashMap<>();
			for (Profile.Item item : items) {
				JsonObject version = now.get(item.version);
				if (version != null && kindOf(item.folder) == kind) {
					numbers.put(item.project, text(version, "version_number"));
					byHash.put(text(primaryFile(version).getAsJsonObject("hashes"), "sha512"), item);
				}
			}
			if (byHash.isEmpty()) {
				continue;
			}
			Map<String, Object> ask = new HashMap<>(Map.of("hashes", byHash.keySet(), "algorithm", "sha512", "game_versions", List.of(minecraft)));
			if (kind == Kind.MOD) {
				ask.put("loaders", List.of("fabric"));
			}
			JsonObject newest = Net.post(API + "/version_files/update", ask).getAsJsonObject();
			for (Map.Entry<String, Profile.Item> e : byHash.entrySet()) {
				Profile.Item item = e.getValue();
				JsonObject best = newest.has(e.getKey()) ? newest.getAsJsonObject(e.getKey()) : null;
				if (best != null && !text(best, "id").equals(item.version) && !"release".equals(text(best, "version_type"))) {
					// The newest build is a test build. Only a finished one counts, if there is any.
					best = pick(item.project, kind, minecraft);
				}
				if (best != null && !text(best, "id").equals(item.version)
					&& Instant.parse(text(best, "date_published")).isAfter(Instant.parse(text(now.get(item.version), "date_published")))) {
					builds.put(item.project, best);
				}
			}
		}
		return new Updates(numbers, builds);
	}

	/** Installs the updates of these projects. The ones that worked stay, even if a later one fails. */
	public static int update(Profile profile, Updates updates, Collection<String> projects, Net.Progress progress) throws IOException, InterruptedException {
		int changed = 0;
		try {
			for (String project : projects) {
				Profile.Item item = profile.find(project);
				JsonObject build = updates.builds.get(project);
				if (item != null && build != null) {
					progress.update("Updating " + item.title, changed / (double) projects.size());
					installVersion(profile, build, kindOf(item.folder), item.dependency, new HashSet<>());
					changed++;
				}
			}
		} finally {
			profile.save();
		}
		return changed;
	}

	/** For each sha512 of a mod file, the matching build for another Minecraft version, where one exists. */
	static JsonObject buildsFor(List<String> hashes, String minecraft) throws IOException, InterruptedException {
		return Net.post(API + "/version_files/update", Map.of("hashes", hashes, "algorithm", "sha512",
			"loaders", List.of("fabric"), "game_versions", List.of(minecraft))).getAsJsonObject();
	}

	static JsonArray versions(List<String> ids) throws IOException, InterruptedException {
		JsonArray all = new JsonArray();
		// A hundred at a time keeps the address short enough.
		for (int i = 0; i < ids.size(); i += 100) {
			all.addAll(Net.get(API + "/versions?ids=" + enc(Net.GSON.toJson(ids.subList(i, Math.min(ids.size(), i + 100))))).getAsJsonArray());
		}
		return all;
	}

	static JsonObject primaryFile(JsonObject version) throws IOException {
		JsonArray files = version.getAsJsonArray("files");
		for (JsonElement f : files) {
			if (f.getAsJsonObject().get("primary").getAsBoolean()) {
				return f.getAsJsonObject();
			}
		}
		if (files.isEmpty()) {
			throw new IOException("That version has no files");
		}
		return files.get(0).getAsJsonObject();
	}

	private static Kind kindOf(String folder) {
		for (Kind k : Kind.values()) {
			if (k.folder.equals(folder)) {
				return k;
			}
		}
		return Kind.MOD;
	}

	private static String fromModrinth(String url) throws IOException {
		if (!"cdn.modrinth.com".equals(URI.create(url).getHost())) {
			throw new IOException("Unexpected download address: " + url);
		}
		return url;
	}

	/** File names come from the internet, so they may not point outside the folder. */
	static String safeName(String name) throws IOException {
		if (name.isBlank() || name.matches(".*[\\\\/:*?\"<>|\\x00-\\x1f].*") || name.startsWith(".")) {
			throw new IOException("Refusing an odd file name: " + name);
		}
		return name;
	}

	static String text(JsonObject o, String key) {
		JsonElement e = o.get(key);
		return e == null || e.isJsonNull() ? "" : e.getAsString();
	}

	private static String enc(String s) {
		return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
	}
}
package dev.flowza.launcher.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.jna.platform.win32.Crypt32Util;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Signs in with Microsoft. The player types a short code on Microsoft's own page, so the launcher never
 * sees a password. Only the refresh token is stored, locked to this Windows account.
 */
public final class Account {
	private static final String AUTH = "https://login.microsoftonline.com/consumers/oauth2/v2.0/";
	private static final Path FILE = Settings.HOME.resolve("account.dat");

	/** What to show while waiting: open the page and type the code. */
	public record Code(String page, String code) {
	}

	public interface ShowCode {
		void show(Code code);
	}

	private Account() {
	}

	public static boolean saved() {
		return Files.exists(FILE);
	}

	public static void signOut() throws IOException {
		Files.deleteIfExists(FILE);
		Skin.forget();
	}

	public static Game.Session signIn(String appId, ShowCode show) throws IOException, InterruptedException {
		if (appId.isBlank()) {
			throw new IOException("Flow doesn't have its Microsoft app ID yet. Add it in Settings once Mojang approves it.");
		}
		if (!appId.matches("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")) {
			throw new IOException("The Microsoft app ID in Settings isn't right. It is a long code with dashes, not the app's name.");
		}
		JsonObject start = form("devicecode", Map.of("client_id", appId, "scope", "XboxLive.signin offline_access"));
		if (!start.has("device_code")) {
			throw new IOException(problem(start));
		}
		show.show(new Code(start.get("verification_uri").getAsString(), start.get("user_code").getAsString()));
		long wait = start.get("interval").getAsLong();
		long end = System.currentTimeMillis() + start.get("expires_in").getAsLong() * 1000;
		while (System.currentTimeMillis() < end) {
			Thread.sleep(wait * 1000);
			JsonObject r = form("token", Map.of("client_id", appId, "grant_type", "urn:ietf:params:oauth:grant-type:device_code",
				"device_code", start.get("device_code").getAsString()));
			if (r.has("access_token")) {
				return finish(r);
			}
			String error = Modrinth.text(r, "error");
			if (error.equals("slow_down")) {
				wait += 5;
			} else if (!error.equals("authorization_pending")) {
				throw new IOException(problem(r));
			}
		}
		throw new IOException("The code ran out. Try signing in again.");
	}

	/** Uses the stored sign-in, or returns null when the player has to sign in again. */
	public static Game.Session resume(String appId) throws IOException, InterruptedException {
		if (!saved() || appId.isBlank()) {
			return null;
		}
		String token;
		try {
			token = new String(Crypt32Util.cryptUnprotectData(Files.readAllBytes(FILE)), StandardCharsets.UTF_8);
		} catch (RuntimeException e) {
			signOut();
			return null;
		}
		JsonObject r = form("token", Map.of("client_id", appId, "grant_type", "refresh_token", "refresh_token", token,
			"scope", "XboxLive.signin offline_access"));
		if ("invalid_grant".equals(Modrinth.text(r, "error"))) {
			signOut();
			return null;
		}
		if (!r.has("access_token")) {
			throw new IOException(problem(r));
		}
		return finish(r);
	}

	private static Game.Session finish(JsonObject microsoft) throws IOException, InterruptedException {
		JsonObject xbox = json("https://user.auth.xboxlive.com/user/authenticate", Map.of(
			"Properties", Map.of("AuthMethod", "RPS", "SiteName", "user.auth.xboxlive.com",
				"RpsTicket", "d=" + microsoft.get("access_token").getAsString()),
			"RelyingParty", "http://auth.xboxlive.com", "TokenType", "JWT"), "Xbox sign-in");
		JsonObject xsts = json("https://xsts.auth.xboxlive.com/xsts/authorize", Map.of(
			"Properties", Map.of("SandboxId", "RETAIL", "UserTokens", List.of(xbox.get("Token").getAsString())),
			"RelyingParty", "rp://api.minecraftservices.com/", "TokenType", "JWT"), "Xbox sign-in");
		JsonArray claims = xsts.getAsJsonObject("DisplayClaims").getAsJsonArray("xui");
		String userHash = claims.get(0).getAsJsonObject().get("uhs").getAsString();
		JsonObject minecraft = json("https://api.minecraftservices.com/authentication/login_with_xbox",
			Map.of("identityToken", "XBL3.0 x=" + userHash + ";" + xsts.get("Token").getAsString()), "Minecraft sign-in");
		String token = minecraft.get("access_token").getAsString();
		HttpResponse<String> r = Net.raw(HttpRequest.newBuilder(URI.create("https://api.minecraftservices.com/minecraft/profile"))
			.header("Authorization", "Bearer " + token).GET());
		if (r.statusCode() == 404) {
			throw new IOException("This Microsoft account doesn't own Minecraft: Java Edition.");
		}
		if (r.statusCode() != 200) {
			throw new IOException("Minecraft's profile service answered " + r.statusCode());
		}
		JsonObject profile = JsonParser.parseString(r.body()).getAsJsonObject();
		// Only a sign-in that got all the way to Minecraft is kept.
		if (microsoft.has("refresh_token")) {
			Files.createDirectories(FILE.getParent());
			Files.write(FILE, Crypt32Util.cryptProtectData(microsoft.get("refresh_token").getAsString().getBytes(StandardCharsets.UTF_8)));
		}
		Skin.keep(profile);
		return new Game.Session(profile.get("name").getAsString(), profile.get("id").getAsString(), token,
			Modrinth.text(claims.get(0).getAsJsonObject(), "xid"));
	}

	private static JsonObject form(String path, Map<String, String> fields) throws IOException, InterruptedException {
		String body = fields.entrySet().stream()
			.map(e -> e.getKey() + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8)).collect(Collectors.joining("&"));
		return JsonParser.parseString(Net.raw(HttpRequest.newBuilder(URI.create(AUTH + path))
			.header("Content-Type", "application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString(body))).body()).getAsJsonObject();
	}

	private static JsonObject json(String url, Object body, String step) throws IOException, InterruptedException {
		HttpResponse<String> r = Net.raw(HttpRequest.newBuilder(URI.create(url)).header("Content-Type", "application/json")
			.POST(HttpRequest.BodyPublishers.ofString(Net.GSON.toJson(body))));
		if (r.statusCode() / 100 == 2) {
			return JsonParser.parseString(r.body()).getAsJsonObject();
		}
		if (r.body().contains("Invalid app registration")) {
			throw new IOException("Mojang hasn't approved Flow's app ID yet, so Minecraft sign-in is still blocked.");
		}
		if (r.body().contains("2148916233")) {
			throw new IOException("This Microsoft account has no Xbox profile yet. Make one at xbox.com, then try again.");
		}
		if (r.body().contains("2148916238")) {
			throw new IOException("This is a child account. A parent has to add it to a Microsoft family first.");
		}
		throw new IOException(step + " failed (" + r.statusCode() + ")");
	}

	private static String problem(JsonObject r) {
		String text = Modrinth.text(r, "error_description");
		if (text.contains("AADSTS700016")) {
			return "Microsoft doesn't know the app ID in Settings. Copy the Application (client) ID again.";
		}
		if (text.contains("AADSTS7000218") || text.contains("AADSTS70002")) {
			return "Turn on Allow public client flows for your app in Microsoft Entra, under Authentication.";
		}
		text = text.replaceAll("\\s*(Trace|Correlation) ID:.*", "").replaceFirst("^AADSTS\\d+: ", "");
		return text.isEmpty() ? "Microsoft sign-in failed" : text.lines().findFirst().orElse(text);
	}
}
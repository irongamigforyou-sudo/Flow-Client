package dev.flowza.launcher.core;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicLong;

/** Web requests and verified downloads. */
public final class Net {
	public static final Gson GSON = new Gson();
	private static final String AGENT = "flow-client/0.1.0";
	static final HttpClient HTTP = HttpClient.newBuilder()
		.connectTimeout(Duration.ofSeconds(15)).followRedirects(HttpClient.Redirect.NORMAL).build();

	public interface Progress {
		/** @param share 0 to 1, or negative when unknown */
		void update(String what, double share);
	}

	/** A file to fetch. The hash is sha1 or sha512, told apart by its length. */
	public record Download(String url, Path to, String hash, long size) {
	}

	private Net() {
	}

	public static JsonElement get(String url) throws IOException, InterruptedException {
		return send(HttpRequest.newBuilder(https(url)).GET());
	}

	public static JsonElement post(String url, Object body) throws IOException, InterruptedException {
		return send(HttpRequest.newBuilder(https(url)).header("Content-Type", "application/json")
			.POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(body))));
	}

	static JsonElement send(HttpRequest.Builder request) throws IOException, InterruptedException {
		HttpResponse<String> r = raw(request);
		if (r.statusCode() / 100 != 2) {
			throw new IOException(r.uri().getHost() + " answered " + r.statusCode());
		}
		return JsonParser.parseString(r.body());
	}

	static HttpResponse<String> raw(HttpRequest.Builder request) throws IOException, InterruptedException {
		return HTTP.send(request.header("User-Agent", AGENT).header("Accept", "application/json").timeout(Duration.ofSeconds(30)).build(),
			HttpResponse.BodyHandlers.ofString());
	}

	private static URI https(String url) throws IOException {
		URI uri = URI.create(url);
		if (!"https".equals(uri.getScheme())) {
			throw new IOException("Refusing a link that isn't https: " + url);
		}
		return uri;
	}

	public static String hash(Path file, String algorithm) throws IOException {
		try (InputStream in = Files.newInputStream(file); DigestInputStream d = new DigestInputStream(in, MessageDigest.getInstance(algorithm))) {
			d.transferTo(java.io.OutputStream.nullOutputStream());
			return HexFormat.of().formatHex(d.getMessageDigest().digest());
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	private static boolean good(Path file, String hash) throws IOException {
		return hash == null || hash(file, hash.length() == 40 ? "SHA-1" : "SHA-512").equalsIgnoreCase(hash);
	}

	public static void download(Download d) throws IOException, InterruptedException {
		// Size is enough for files we already verified once; a full rehash of every asset would slow each launch.
		if (Files.isRegularFile(d.to) && (d.size > 0 ? Files.size(d.to) == d.size : good(d.to, d.hash))) {
			return;
		}
		Files.createDirectories(d.to.getParent());
		IOException last = null;
		for (int attempt = 0; attempt < 3; attempt++) {
			Path part = Files.createTempFile(d.to.getParent(), "flow", ".part");
			try {
				HttpResponse<Path> r = HTTP.send(HttpRequest.newBuilder(https(d.url)).header("User-Agent", AGENT)
					.timeout(Duration.ofMinutes(5)).build(), HttpResponse.BodyHandlers.ofFile(part));
				if (r.statusCode() != 200) {
					throw new IOException("Could not download " + d.url + " (" + r.statusCode() + ")");
				}
				if (!good(part, d.hash)) {
					throw new IOException("The download of " + d.to.getFileName() + " was damaged");
				}
				Files.move(part, d.to, StandardCopyOption.REPLACE_EXISTING);
				return;
			} catch (IOException e) {
				last = e;
				Thread.sleep(400L << attempt);
			} finally {
				Files.deleteIfExists(part);
			}
		}
		throw last;
	}

	public static void downloadAll(String what, List<Download> files, Progress progress) throws IOException, InterruptedException {
		long total = Math.max(1, files.stream().mapToLong(f -> Math.max(1, f.size)).sum());
		AtomicLong done = new AtomicLong();
		Semaphore slots = new Semaphore(24);
		try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
			List<Future<?>> jobs = new ArrayList<>();
			for (Download f : files) {
				jobs.add(pool.submit(() -> {
					slots.acquire();
					try {
						download(f);
					} finally {
						slots.release();
					}
					progress.update(what, done.addAndGet(Math.max(1, f.size)) / (double) total);
					return null;
				}));
			}
			for (Future<?> job : jobs) {
				try {
					job.get();
				} catch (ExecutionException e) {
					pool.shutdownNow();
					throw e.getCause() instanceof IOException io ? io : new IOException(e.getCause());
				}
			}
		}
	}
}
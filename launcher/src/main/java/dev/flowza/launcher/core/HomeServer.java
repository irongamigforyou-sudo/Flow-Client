package dev.flowza.launcher.core;

import dev.flowza.relay.Relay;
import java.net.InetSocketAddress;
import java.nio.file.Path;

/** The Flow server running inside the launcher. Only this PC can reach it, so it is for trying things before there is a real one. */
public final class HomeServer {
	/** Tests use another one, so they never meet the server of a launcher that is open. */
	private static final int PORT = Integer.getInteger("flow.port", 8765);
	public static final String ADDRESS = "ws://127.0.0.1:" + PORT;
	private static Relay running;

	private HomeServer() {
	}

	/** Starts or stops it, whichever the settings ask for. */
	public static synchronized void apply(Settings settings, Runnable failed) {
		stop();
		if (settings.homeServer) {
			Path folder = Settings.HOME.resolve("server");
			folder.toFile().mkdirs();
			running = new Relay(new InetSocketAddress("127.0.0.1", PORT), folder.resolve("data.json"), folder.resolve("shop"), settings.minecraftName, false);
			running.onFailure(failed);
			running.setDaemon(true);
			running.start();
		}
	}

	public static synchronized void stop() {
		if (running != null) {
			running.close();
			running = null;
		}
	}
}

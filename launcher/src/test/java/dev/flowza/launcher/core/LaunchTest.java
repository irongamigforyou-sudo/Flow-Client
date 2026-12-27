package dev.flowza.launcher.core;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Installs the game exactly as the Play button does and checks that it reaches the title screen. There is
 * no account here, so it starts with a placeholder session that can't join servers.
 */
class LaunchTest {
	@Test
	void gameReachesTheTitleScreen() throws Exception {
		Profile p = Profile.all().stream().filter(x -> x.name.equals("launch test")).findFirst().orElse(null);
		if (p == null) {
			p = Profile.create("launch test", Profile.FLOW_VERSION);
		}
		Files.writeString(p.dir().resolve("options.txt"), "onboardAccessibility:false\nsoundCategory_master:0.0\n");
		long start = System.currentTimeMillis();
		String[] last = {""};
		List<String> command = Game.prepare(p, new Settings(), new Game.Session("FlowTest", "0".repeat(32), "none", ""), null, (what, share) -> {
			if (!what.equals(last[0])) {
				last[0] = what;
				System.out.println(what);
			}
		});
		System.out.println("Ready after " + (System.currentTimeMillis() - start) / 1000 + "s");
		Process game = Game.start(p, command);
		Path log = p.dir().resolve("logs/launcher.log");
		try {
			String text = "";
			for (int i = 0; i < 80 && game.isAlive() && !text.contains("Created: 1024x1024x0 minecraft:textures/atlas/gui.png-atlas")
				&& !text.contains("minecraft:textures/atlas/gui.png"); i++) {
				Thread.sleep(500);
				text = Files.readString(log);
			}
			Thread.sleep(4000);
			text = Files.readString(log);
			text.lines().filter(l -> l.matches("\\s+- (flow|sodium|lithium|krypton|fabric-api|modmenu) .*") || l.contains("/ERROR]")).forEach(System.out::println);
			assertTrue(game.isAlive(), "The game closed early:\n" + text.substring(Math.max(0, text.length() - 6000)));
			assertTrue(text.contains("- flow ") && text.contains("- sodium "), "Mods missing from the log");
		} finally {
			game.destroy();
		}
	}
}
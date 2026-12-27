package dev.flowza.shared;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** What changes every day. The game, the launcher and the server all work it out here, so they always agree. */
public final class Daily {
	/** Something to do for coins. */
	public record Quest(String id, String text, int goal, int reward) {
	}

	private static final List<Quest> QUESTS = List.of(
		new Quest("play", "Play for 30 minutes", 30, 60),
		new Quest("walk", "Travel 2,000 blocks", 2000, 50),
		new Quest("mine", "Break 150 blocks", 150, 50),
		new Quest("hit", "Land 60 hits", 60, 50),
		new Quest("jump", "Jump 200 times", 200, 30),
		new Quest("snake", "Score 12 in Snake", 12, 60),
		new Quest("emote", "Do 3 emotes", 3, 30),
		new Quest("text", "Text a friend 5 times", 5, 40),
		new Quest("call", "Talk on the phone for 5 minutes", 5, 80),
		new Quest("outfit", "Try 5 cosmetics on", 5, 30),
		new Quest("waypoint", "Mark a new waypoint", 1, 30),
		new Quest("together", "Play 15 minutes with a friend", 15, 80));
	/** Extra for finishing all three. */
	public static final int ALL_DONE = 60;
	public static final int START_COINS = 500;

	private Daily() {
	}

	/** Days change at the same moment everywhere, at midnight UTC. */
	public static LocalDate today() {
		return LocalDate.now(ZoneOffset.UTC);
	}

	public static List<Quest> quests(LocalDate day) {
		List<Quest> all = new ArrayList<>(QUESTS);
		Collections.shuffle(all, new Random(day.toEpochDay() * 6271));
		return all.subList(0, 3);
	}

	/** Three things from Flow's own shop that cost a quarter less today. */
	public static List<String> deals(Collection<String> ids, LocalDate day) {
		List<String> all = new ArrayList<>(ids);
		Collections.sort(all);
		Collections.shuffle(all, new Random(day.toEpochDay() * 7919));
		return all.subList(0, Math.min(3, all.size()));
	}
}

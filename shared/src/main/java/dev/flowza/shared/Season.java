package dev.flowza.shared;

import java.time.LocalDate;
import java.time.MonthDay;
import java.util.Collection;
import java.util.Locale;

/** Times of the year with their own cosmetics. They can only be bought then, and are yours forever. */
public enum Season {
	NEW_YEAR("New Year", 12, 26, 1, 10), VALENTINE("Valentine's Day", 2, 7, 2, 16), EASTER("Easter", 3, 20, 4, 25),
	SUMMER("Summer", 6, 20, 8, 31), HALLOWEEN("Halloween", 10, 8, 11, 2), CHRISTMAS("Christmas", 12, 1, 1, 3);

	public final String title;
	private final MonthDay from;
	private final MonthDay to;

	Season(String title, int fromMonth, int fromDay, int toMonth, int toDay) {
		this.title = title;
		from = MonthDay.of(fromMonth, fromDay);
		to = MonthDay.of(toMonth, toDay);
	}

	/** Reads the season of a cosmetic's file. Null means it is sold all year. */
	public static Season of(String name) {
		return name == null || name.isBlank() ? null : valueOf(name.toUpperCase(Locale.ROOT));
	}

	public boolean on(LocalDate day) {
		MonthDay now = MonthDay.from(day);
		boolean started = !now.isBefore(from);
		boolean notOver = !now.isAfter(to);
		return from.isAfter(to) ? started || notOver : started && notOver;
	}

	public boolean on(LocalDate day, Collection<String> opened) {
		return opened.contains(name()) || on(day);
	}
}

package dev.flowza.shared;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** What the owner changed about the shop for everybody. */
public final class Market {
	/** Percent off everything, until this moment. */
	public int sale;
	public long saleUntil;
	/** Quests pay this many times as much, until this moment. */
	public int questBoost = 1;
	public long questBoostUntil;
	/** Seasons that are open outside their own time of the year. */
	public Set<String> seasons = new LinkedHashSet<>();
	/** Things that can't be bought right now. */
	public Set<String> hidden = new LinkedHashSet<>();
	public Map<String, Integer> prices = new LinkedHashMap<>();

	public int price(String id, int normal, boolean deal, long now) {
		int price = prices.getOrDefault(id, normal);
		int off = Math.max(deal ? 25 : 0, now < saleUntil ? Math.clamp(sale, 0, 90) : 0);
		return price * (100 - off) / 100;
	}

	public int reward(int normal, long now) {
		return now < questBoostUntil ? normal * Math.clamp(questBoost, 1, 5) : normal;
	}
}

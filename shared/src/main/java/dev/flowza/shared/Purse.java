package dev.flowza.shared;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The file with your coins and cosmetics. Once you are online, the server's copy is the one that counts. */
public final class Purse {
	public int coins = Daily.START_COINS;
	public Set<String> owned = new LinkedHashSet<>();
	/** What is worn, by the name of its type. */
	public Map<String, String> worn = new LinkedHashMap<>();
	/** Bought while offline and not yet known to the server. */
	public List<String> pending = new ArrayList<>();
	/** The day the quest progress below belongs to. */
	public long questDay;
	public Map<String, Integer> progress = new LinkedHashMap<>();
	public Set<String> claimed = new LinkedHashSet<>();

	/** True when nothing is missing, which an older or hand-edited file can cause. */
	public boolean whole() {
		return owned != null && worn != null && pending != null && progress != null && claimed != null;
	}
}

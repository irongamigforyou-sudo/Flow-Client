package dev.flowza.flow.social;

import com.google.gson.JsonObject;
import dev.flowza.flow.FlowClient;
import dev.flowza.flow.cosmetics.Wardrobe;
import dev.flowza.shared.Daily;
import dev.flowza.shared.Purse;
import java.util.List;
import net.fabricmc.fabric.api.event.client.player.ClientPlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.Vec3;

/** Counts what you do toward today's three quests. */
public final class Quests {
	private static Vec3 last;
	private static double walked;
	private static boolean grounded;
	private static int playTicks;

	private Quests() {
	}

	public static void setup() {
		ClientPlayerBlockBreakEvents.AFTER.register((level, player, pos, state) -> count("mine", 1));
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (level.isClientSide()) {
				count("hit", 1);
			}
			return InteractionResult.PASS;
		});
	}

	public static List<Daily.Quest> today() {
		Purse p = Wardrobe.purse();
		long day = Daily.today().toEpochDay();
		if (p.questDay != day) {
			p.questDay = day;
			p.progress.clear();
			p.claimed.clear();
		}
		return Daily.quests(Daily.today());
	}

	private static Daily.Quest find(String id) {
		return today().stream().filter(q -> q.id().equals(id)).findFirst().orElse(null);
	}

	public static int progress(Daily.Quest q) {
		return Math.min(q.goal(), Wardrobe.purse().progress.getOrDefault(q.id(), 0));
	}

	public static boolean claimed(Daily.Quest q) {
		return Wardrobe.purse().claimed.contains(q.id());
	}

	public static void count(String id, int more) {
		reach(id, Wardrobe.purse().progress.getOrDefault(id, 0) + more);
	}

	/** For quests about one good try, like a score. */
	public static void best(String id, int score) {
		reach(id, Math.max(score, Wardrobe.purse().progress.getOrDefault(id, 0)));
	}

	private static void reach(String id, int now) {
		Daily.Quest q = find(id);
		if (q == null) {
			return;
		}
		int before = progress(q);
		Wardrobe.purse().progress.put(id, Math.min(now, q.goal()));
		if (before < q.goal() && now >= q.goal()) {
			Wardrobe.save();
			FlowClient.phone().say("Quest done: " + q.text() + ". Collect it in the Flow menu.");
		}
	}

	/** Collects the coins for a finished quest. */
	public static void claim(Daily.Quest q) {
		Purse p = Wardrobe.purse();
		if (progress(q) < q.goal() || !p.claimed.add(q.id())) {
			return;
		}
		if (FlowClient.phone().online()) {
			FlowClient.phone().send("quest", "id", q.id());
		} else {
			boolean all = today().stream().allMatch(Quests::claimed);
			p.coins += Board.market().reward(q.reward() + (all ? Daily.ALL_DONE : 0), System.currentTimeMillis());
		}
		Wardrobe.save();
	}

	/** How many quests are done and waiting to be collected. */
	public static int waiting() {
		return (int) today().stream().filter(q -> progress(q) >= q.goal() && !claimed(q)).count();
	}

	public static void receive(JsonObject wallet) {
		Purse p = Wardrobe.purse();
		if (p.questDay != wallet.get("day").getAsLong()) {
			p.progress.clear();
		}
		p.questDay = wallet.get("day").getAsLong();
		p.claimed.clear();
		wallet.getAsJsonArray("claimed").forEach(id -> p.claimed.add(id.getAsString()));
	}

	static void tick(Minecraft mc) {
		if (mc.player == null || mc.isPaused()) {
			last = null;
			return;
		}
		Vec3 now = mc.player.position();
		if (last != null) {
			double moved = Math.hypot(now.x - last.x, now.z - last.z);
			// Anything faster is a teleport.
			walked += moved < 8 ? moved : 0;
			if (walked >= 10) {
				count("walk", 10);
				walked -= 10;
			}
		}
		last = now;
		boolean ground = mc.player.onGround();
		if (grounded && !ground && mc.player.getDeltaMovement().y > 0.3) {
			count("jump", 1);
		}
		grounded = ground;
		if (mc.isWindowActive() && ++playTicks % 1200 == 0) {
			count("play", 1);
			if (FlowClient.phone().friends().stream().anyMatch(f -> f.here())) {
				count("together", 1);
			}
			if (FlowClient.phone().firstPeer() != null) {
				count("call", 1);
			}
			Wardrobe.save();
		}
	}
}

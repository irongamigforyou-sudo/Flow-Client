package dev.flowza.flow.rec;

import dev.flowza.flow.FlowConfig;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.player.Player;

/** Notices kills and deaths, so they are clipped without pressing anything. */
public final class Highlights {
	private static final Map<LivingEntity, Long> HIT = new HashMap<>();
	private static boolean dead;
	private static String waiting;
	private static int kills;
	private static long firstAt;
	private static long saveAt;

	private Highlights() {
	}

	static void setup() {
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (level.isClientSide() && player == Minecraft.getInstance().player) {
				attacked(entity);
			}
			return InteractionResult.PASS;
		});
	}

	/** Remembers who the player is fighting. */
	public static void attacked(Object entity) {
		if (entity instanceof Player p && p != Minecraft.getInstance().player || entity instanceof WitherBoss || entity instanceof EnderDragon) {
			HIT.put((LivingEntity) entity, Util.getMillis());
		}
	}

	static void tick(Minecraft mc) {
		FlowConfig.Rec c = Recorder.settings();
		long now = Util.getMillis();
		if (mc.player == null) {
			HIT.clear();
			waiting = null;
			return;
		}
		HIT.entrySet().removeIf(e -> {
			if (e.getKey().isDeadOrDying()) {
				if (c.clipKills) {
					kills = waiting != null && kills > 0 ? kills + 1 : 1;
					happened(kills == 1 ? "Kill" : kills == 2 ? "Double kill" : kills == 3 ? "Triple kill" : kills + " kills", now);
				}
				return true;
			}
			return now - e.getValue() > 12_000;
		});
		boolean isDead = mc.player.isDeadOrDying();
		if (isDead && !dead && c.clipDeaths) {
			happened(waiting != null && kills > 0 ? waiting + " and death" : "Death", now);
		}
		dead = isDead;
		if (waiting != null && now >= saveAt) {
			if (Recorder.replaying()) {
				Recorder.saveReplay(waiting, Math.min(c.replaySeconds, (int) ((now - firstAt) / 1000) + 12));
			}
			waiting = null;
			kills = 0;
		}
	}

	private static void happened(String what, long now) {
		Recorder.mark(what);
		if (waiting == null) {
			firstAt = now;
		}
		waiting = what;
		// A little longer, so the clip shows what came of it. Another kill right after joins the same clip.
		saveAt = now + 3500;
	}
}

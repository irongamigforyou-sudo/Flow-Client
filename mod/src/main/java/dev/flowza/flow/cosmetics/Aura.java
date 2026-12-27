package dev.flowza.flow.cosmetics;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;

/** Particles around a player, made only on this PC. */
final class Aura {
	private Aura() {
	}

	private static ParticleOptions particle(String name) {
		return switch (name == null ? "" : name) {
			case "heart" -> ParticleTypes.HEART;
			case "flame" -> ParticleTypes.SMALL_FLAME;
			case "soul" -> ParticleTypes.SOUL_FIRE_FLAME;
			case "snow" -> ParticleTypes.SNOWFLAKE;
			case "note" -> ParticleTypes.NOTE;
			case "star" -> ParticleTypes.END_ROD;
			case "cherry" -> ParticleTypes.CHERRY_LEAVES;
			case "firefly" -> ParticleTypes.FIREFLY;
			case "spark" -> ParticleTypes.ELECTRIC_SPARK;
			case "portal" -> ParticleTypes.REVERSE_PORTAL;
			case "enchant" -> ParticleTypes.ENCHANT;
			default -> ParticleTypes.HAPPY_VILLAGER;
		};
	}

	static void tick(ClientLevel level, AbstractClientPlayer p, Cosmetic c, int ticks) {
		ParticleOptions kind = particle(c.data.particle);
		RandomSource random = p.getRandom();
		double x = p.getX();
		double y = p.getY();
		double z = p.getZ();
		switch (c.data.pattern == null ? "" : c.data.pattern) {
			case "ring" -> {
				if (ticks % 2 == 0) {
					double a = ticks * 0.16;
					level.addParticle(kind, x + Math.cos(a) * 0.8, y + 1, z + Math.sin(a) * 0.8, 0, 0, 0);
				}
			}
			case "helix" -> {
				if (ticks % 2 == 0) {
					double a = ticks * 0.22;
					double up = ticks % 44 / 44.0 * 2;
					level.addParticle(kind, x + Math.cos(a) * 0.7, y + up, z + Math.sin(a) * 0.7, 0, 0, 0);
					level.addParticle(kind, x - Math.cos(a) * 0.7, y + up, z - Math.sin(a) * 0.7, 0, 0, 0);
				}
			}
			case "above" -> {
				if (ticks % 14 == 0) {
					level.addParticle(kind, x + (random.nextDouble() - 0.5) * 0.7, y + 2.2, z + (random.nextDouble() - 0.5) * 0.7, random.nextDouble(), 0, 0);
				}
			}
			case "steps" -> {
				double dx = x - p.xo;
				double dz = z - p.zo;
				if (dx * dx + dz * dz > 0.002) {
					level.addParticle(kind, x + (random.nextDouble() - 0.5) * 0.4, y + 0.1, z + (random.nextDouble() - 0.5) * 0.4, 0, 0.01, 0);
				}
			}
			default -> {
				if (ticks % 5 == 0) {
					level.addParticle(kind, x + (random.nextDouble() - 0.5) * 1.5, y + random.nextDouble() * 2.1, z + (random.nextDouble() - 0.5) * 1.5, 0, 0, 0);
				}
			}
		}
	}
}
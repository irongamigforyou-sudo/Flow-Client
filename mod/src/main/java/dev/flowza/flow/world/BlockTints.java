package dev.flowza.flow.world;

import com.mojang.blaze3d.platform.NativeImage;
import dev.flowza.flow.mixin.SpriteContentsAccessor;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

/** What color a block is from above: the average of its real texture, tinted by the biome like in the world. */
final class BlockTints {
	private record Look(int color, int tint) {
	}

	private static final Map<BlockState, Look> LOOKS = new IdentityHashMap<>();
	private static Object models;

	private BlockTints() {
	}

	static int color(Minecraft mc, ClientLevel level, BlockState state, BlockPos pos) {
		Object now = mc.getModelManager().getBlockStateModelSet();
		if (now != models) {
			// Another resource pack means other colors.
			models = now;
			LOOKS.clear();
		}
		Look look = LOOKS.computeIfAbsent(state, s -> look(mc, s));
		if (look.tint < 0) {
			return look.color;
		}
		BlockTintSource source = mc.getBlockColors().getTintSource(state, look.tint);
		if (source == null) {
			return look.color;
		}
		int tint = source.colorInWorld(state, level, pos);
		return 0xFF000000 | times(look.color, tint, 16) | times(look.color, tint, 8) | times(look.color, tint, 0);
	}

	private static int times(int a, int b, int shift) {
		return (a >> shift & 255) * (b >> shift & 255) / 255 << shift;
	}

	private static Look look(Minecraft mc, BlockState state) {
		BlockStateModel model = mc.getModelManager().getBlockStateModelSet().get(state);
		if (state.getFluidState().isEmpty()) {
			List<BlockStateModelPart> parts = new ArrayList<>();
			model.collectParts(RandomSource.create(0), parts);
			for (Direction side : new Direction[] {Direction.UP, null}) {
				for (BlockStateModelPart part : parts) {
					for (BakedQuad quad : part.getQuads(side)) {
						if (quad.direction() == Direction.UP || side == null) {
							return new Look(average(quad.materialInfo().sprite()), quad.materialInfo().tintIndex());
						}
					}
				}
			}
		}
		return new Look(average(model.particleMaterial().sprite()), 0);
	}

	private static int average(TextureAtlasSprite sprite) {
		NativeImage image = ((SpriteContentsAccessor) sprite.contents()).getOriginalImage();
		long r = 0;
		long g = 0;
		long b = 0;
		long all = 0;
		for (int y = 0; y < sprite.contents().height(); y++) {
			for (int x = 0; x < sprite.contents().width(); x++) {
				int c = image.getPixel(x, y);
				int a = c >>> 24;
				r += (long) (c >> 16 & 255) * a;
				g += (long) (c >> 8 & 255) * a;
				b += (long) (c & 255) * a;
				all += a;
			}
		}
		return all == 0 ? 0xFF808080 : 0xFF000000 | (int) (r / all) << 16 | (int) (g / all) << 8 | (int) (b / all);
	}
}

package dev.flowza.flow.ui;

import dev.flowza.flow.FlowClient;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;

/** The shapes, text and pictures every Flow screen is made of. */
public final class Draw {
	private static final Map<String, Identifier> SIZED = new HashMap<>();
	private static final Identifier CORNERS = gui("corners");
	private static final Identifier ICONS = gui("icons");
	private static final Identifier COIN = gui("coin");
	private static final Identifier WAVE = gui("wave");

	private Draw() {
	}

	private static Identifier gui(String name) {
		return FlowClient.id("textures/gui/" + name + ".png");
	}

	private static Identifier sized(String name, int size) {
		return SIZED.computeIfAbsent(name + "_" + size, Draw::gui);
	}

	// ---- screen pixels ----
	// Text and the logo are drawn pixel for pixel. That is what keeps them crisp.

	private static float guiScale() {
		return Math.max(1, Minecraft.getInstance().getWindow().getGuiScale());
	}

	/** How many screen pixels one unit is where things are being drawn now. */
	private static float pixels(GuiGraphicsExtractor g) {
		return (float) Math.hypot(g.pose().m00(), g.pose().m01()) * guiScale();
	}

	/** Moves to a point, or to the whole screen pixel next to it, and makes one unit there as big as one screen pixel. */
	private static void toPixels(GuiGraphicsExtractor g, float x, float y, float pixels, float baseline) {
		g.pose().translate(x, y);
		if (Math.abs(g.pose().m01()) < 1e-4f) {
			float gui = guiScale();
			float px = g.pose().m20() * gui;
			float py = g.pose().m21() * gui + baseline;
			g.pose().translate((Math.round(px) - px) / pixels, (Math.round(py) - py) / pixels);
		}
		g.pose().scale(1 / pixels, 1 / pixels);
	}

	// ---- colors ----

	public static int alpha(int color, float a) {
		return color & 0xFFFFFF | Math.round((color >>> 24) * Math.clamp(a, 0, 1)) << 24;
	}

	/** Makes a color darker (below 1) or lighter (above 1). */
	public static int shade(int color, float by) {
		int r = Math.clamp(Math.round((color >> 16 & 255) * by), 0, 255);
		int g = Math.clamp(Math.round((color >> 8 & 255) * by), 0, 255);
		int b = Math.clamp(Math.round((color & 255) * by), 0, 255);
		return color & 0xFF000000 | r << 16 | g << 8 | b;
	}

	public static int mix(int a, int b, float share) {
		int r = Math.round((a >> 16 & 255) * (1 - share) + (b >> 16 & 255) * share);
		int g = Math.round((a >> 8 & 255) * (1 - share) + (b >> 8 & 255) * share);
		int l = Math.round((a & 255) * (1 - share) + (b & 255) * share);
		return a & 0xFF000000 | r << 16 | g << 8 | l;
	}

	/** How a surface looks while the pointer is on it. */
	public static int hot(int color, float share) {
		return mix(color, Theme.on(color), 0.12f * share);
	}

	// ---- shapes ----

	/** A filled rectangle. Bigger ones lose a pixel at each corner, and only the phone is truly round. */
	public static void round(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int color) {
		if (w <= 0 || h <= 0) {
			return;
		}
		if (r < 4 || w < 8 || h < 8) {
			g.fill(x, y, x + w, y + h, color);
		} else if (r < 12) {
			g.fill(x + 1, y, x + w - 1, y + 1, color);
			g.fill(x, y + 1, x + w, y + h - 1, color);
			g.fill(x + 1, y + h - 1, x + w - 1, y + h, color);
		} else {
			smooth(g, x, y, w, h, Math.min(r, Math.min(w, h) / 2), color);
		}
	}

	private static void smooth(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int color) {
		int p = Math.clamp(Math.round(r * pixels(g)), 1, 64);
		int u = (p - 1) % 8 * 66 + 1;
		int v = (p - 1) / 8 * 66 + 1;
		corner(g, x, y, r, u, v, p, p, color);
		corner(g, x + w - r, y, r, u + p, v, -p, p, color);
		corner(g, x, y + h - r, r, u, v + p, p, -p, color);
		corner(g, x + w - r, y + h - r, r, u + p, v + p, -p, -p, color);
		g.fill(x + r, y, x + w - r, y + r, color);
		g.fill(x + r, y + h - r, x + w - r, y + h, color);
		g.fill(x, y + r, x + w, y + h - r, color);
	}

	private static void corner(GuiGraphicsExtractor g, int x, int y, int r, int u, int v, int across, int down, int color) {
		g.blit(RenderPipelines.GUI_TEXTURED, CORNERS, x, y, u, v, r, r, across, down, 528, 528, color);
	}

	/** An outline, drawn as a bigger shape behind the one that belongs inside it. */
	public static void frame(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int color) {
		round(g, x - 1, y - 1, w + 2, h + 2, r, color);
	}

	/** A window: a dark edge, a light line inside it and a solid face. */
	public static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h, int face, int line) {
		g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF000000);
		g.fill(x, y, x + w, y + h, line);
		g.fill(x + 1, y + 1, x + w - 1, y + h - 1, face);
	}

	/** The face of a button, lighter along the top and darker along the bottom like Minecraft's own. */
	public static void button(GuiGraphicsExtractor g, int x, int y, int w, int h, int color, boolean hot) {
		int face = hot ? hot(color, 1) : color;
		g.fill(x, y, x + w, y + h, face);
		g.fill(x, y, x + w, y + 1, mix(face, 0xFFFFFFFF, 0.18f));
		g.fill(x, y + h - 1, x + w, y + h, shade(face, 0.68f));
	}

	/** A small square around a point. */
	public static void block(GuiGraphicsExtractor g, float cx, float cy, float size, int color) {
		int s = Math.max(1, Math.round(size));
		round(g, Math.round(cx - s / 2f), Math.round(cy - s / 2f), s, s, 5, color);
	}

	/** Icons are ten pixels wide and only ever drawn at whole multiples of that, so every pixel stays square. */
	public static void icon(GuiGraphicsExtractor g, Icon icon, float cx, float cy, float size, int color) {
		int unit = Math.max(1, Math.round(size / 12));
		pixels(g, ICONS, icon.ordinal() % 8 * 10, icon.ordinal() / 8 * 10, 80, 60, Math.round(cx - unit * 5), Math.round(cy - unit * 5), unit, color);
	}

	/** Flow's coin, ten units wide. */
	public static void coin(GuiGraphicsExtractor g, int x, int y, int unit) {
		pixels(g, COIN, 0, 0, 10, 10, x, y, unit, 0xFFFFFFFF);
	}

	private static void pixels(GuiGraphicsExtractor g, Identifier texture, int u, int v, int w, int h, int x, int y, int unit, int color) {
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(unit, unit);
		if (shadowed(color)) {
			g.pose().translate(1, 1);
			g.blit(RenderPipelines.GUI_TEXTURED, texture, 0, 0, u, v, 10, 10, w, h, shade(color, 0.22f));
			g.pose().translate(-1, -1);
		}
		g.blit(RenderPipelines.GUI_TEXTURED, texture, 0, 0, u, v, 10, 10, w, h, color);
		g.pose().popMatrix();
	}
	/** The Flow wordmark. Its width is about two and a half times its height. */
	public static void logo(GuiGraphicsExtractor g, float x, float y, float height, int ink, int wave) {
		float pixels = pixels(g);
		int h = Math.clamp(Math.round(height * pixels / 12) * 12, 24, 240);
		int w = Math.round(h * 1012 / 412f);
		g.pose().pushMatrix();
		toPixels(g, x, y, pixels, 0);
		g.blit(RenderPipelines.GUI_TEXTURED, sized("logo", h), 0, 0, 0, 0, w, h, w, h, ink);
		g.blit(RenderPipelines.GUI_TEXTURED, sized("logo_wave", h), 0, 0, 0, 0, w, h, w, h, wave);
		g.pose().popMatrix();
	}

	/** Water along the bottom of an area, with two waves passing each other. */
	public static void waves(GuiGraphicsExtractor g, int x, int bottom, int w, int h, int back, int front) {
		double time = Util.getMillis() / 1000.0 ;
		g.enableScissor(x, bottom - h, x + w, bottom);
		layer(g, x, bottom - h, Math.max(w * 0.8f, 160), h, time * 5, back);
		layer(g, x, bottom - h * 0.74f, Math.max(w * 1.15f, 220), h * 0.8f, -time * 8 + 60, front);
		g.disableScissor();
	}

	private static void layer(GuiGraphicsExtractor g, int x, float y, float length, float h, double moved, int color) {
		float at = (float) (((moved % length) + length) % length) - length;
		int w = Minecraft.getInstance().getWindow().getGuiScaledWidth();
		for (; at < w; at += length) {
			g.pose().pushMatrix();
			g.pose().translate(x + at, y);
			g.pose().scale(length / 512, h / 128);
			g.blit(RenderPipelines.GUI_TEXTURED, WAVE, 0, 0, 0, 0, 512, 128, 512, 128, color);
			g.pose().popMatrix();
		}
	}

	// ---- text ----

	private static Font font() {
		return Minecraft.getInstance().font;
	}

	/** Light writing gets Minecraft's shadow. Dark writing would only look smudged by it. */
	private static boolean shadowed(int color) {
		return (color >> 16 & 255) * 299 + (color >> 8 & 255) * 587 + (color & 255) * 114 > 95_000;
	}

	/** Writes with whole screen pixels for every pixel of the font, whatever size was asked for. */
	private static void write(GuiGraphicsExtractor g, String s, float x, float y, float scale, int color) {
		float pixels = pixels(g);
		float size = Math.max(1, Math.round(scale * pixels));
		g.pose().pushMatrix();
		toPixels(g, x, y, pixels, 0);
		g.pose().scale(size, size);
		g.text(font(), s, 0, 0, color, shadowed(color));
		g.pose().popMatrix();
	}

	public static void text(GuiGraphicsExtractor g, String s, int x, int y, int color) {
		write(g, s, x, y, 1, color);
	}

	public static void text(GuiGraphicsExtractor g, FormattedCharSequence s, int x, int y, int color) {
		g.text(font(), s, x, y, color, shadowed(color));
	}

	public static void center(GuiGraphicsExtractor g, String s, int cx, int y, int color) {
		write(g, s, cx - width(s) / 2f, y, 1, color);
	}

	/** Bigger writing, for titles. */
	public static void big(GuiGraphicsExtractor g, String s, float x, float y, float scale, int color) {
		write(g, s, x, y, scale, color);
	}

	public static void bigCenter(GuiGraphicsExtractor g, String s, float cx, float y, float scale, int color) {
		write(g, s, cx - bigWidth(s, scale) / 2, y, scale, color);
	}

	public static float bigWidth(String s, float scale) {
		return font().width(s) * Math.max(1, Math.round(scale * guiScale())) / guiScale();
	}

	public static int width(String s) {
		return font().width(s);
	}
	/** Cuts text to fit, ending in "..." when it had to be shortened. */
	public static String fit(String s, int width) {
		if (width(s) <= width) {
			return s;
		}
		int end = s.length();
		while (end > 0 && width(s.substring(0, end) + "...") > width) {
			end--;
		}
		return s.substring(0, end).stripTrailing() + "...";
	}

	public static List<FormattedCharSequence> lines(String s, int width) {
		return font().split(Component.literal(s), Math.max(10, width));
	}

	/** Text over several lines. Returns where the next thing can go. */
	public static int wrap(GuiGraphicsExtractor g, String s, int x, int y, int width, int color) {
		for (FormattedCharSequence line : lines(s, width)) {
			text(g, line, x, y, color);
			y += 11;
		}
		return y;
	}

	/** An item to show as a picture. Until a world has been opened items know nothing about themselves, so this names the model. */
	public static net.minecraft.world.item.ItemStack stack(net.minecraft.world.item.Item item) {
		if (item.builtInRegistryHolder().areComponentsBound()) {
			return new net.minecraft.world.item.ItemStack(item);
		}
		return new net.minecraft.world.item.ItemStack(net.minecraft.core.Holder.direct(item, net.minecraft.core.component.DataComponentMap.builder()
			.set(net.minecraft.core.component.DataComponents.ITEM_MODEL, net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item)).build()));
	}
}

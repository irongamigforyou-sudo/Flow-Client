import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.Random;
import java.util.function.Consumer;

/** Capes are drawn as if they were 40 wide and 64 high, with two by two pixels for every step. */
final class Capes {
	interface Face {
		int at(double x, double y, double t);
	}

	/** Pixels for each unit of Minecraft's own cape. */
	private static final int S = 8;

	private Capes() {
	}

	private static void cape(String id, String name, int tier, int frames, int ticks, int edge, Face face) throws Exception {
		BufferedImage all = new BufferedImage(64 * S, 32 * S * frames, BufferedImage.TYPE_INT_ARGB);
		for (int f = 0; f < frames; f++) {
			int top = f * 32 * S;
			double t = f / (double) frames;
			for (int y = 0; y < 17 * S; y++) {
				for (int x = 0; x < 22 * S; x++) {
					all.setRGB(x, top + y, 0xFF000000 | Cosmetics.tone(edge, (x / 2 + y / 2) % 2 * 0.3));
				}
			}
			for (int py = 0; py < 16 * S; py++) {
				for (int px = 0; px < 10 * S; px++) {
					all.setRGB(S + px, top + S + py, cloth(face.at((px + 0.5) / 2, (py + 0.5) / 2, t), px, py, 10 * S, 16 * S, edge));
				}
			}
			// The wings of an elytra, from the same picture.
			for (int py = 0; py < 22 * S; py++) {
				for (int px = 22 * S; px < 46 * S; px++) {
					double u = Math.clamp((px - 36 * S + 0.5) * 4.0 / S, 0, 39.9);
					double v = Math.clamp((py - 2 * S + 0.5) * 3.2 / S, 0, 63.9);
					all.setRGB(px, top + py, 0xFF000000 | (px < 36 * S ? edge : face.at(u, v, t)));
				}
			}
		}
		Cosmetics.add(id, name, "cape", tier, "\"frames\":" + frames + ",\"frameTicks\":" + ticks + ",\"image\":\"" + Cosmetics.png(all) + "\"");
	}

	/** Folds that start under the collar and open up on the way down, a woven surface and a stitched hem. */
	private static int cloth(int color, int px, int py, int wide, int high, int edge) {
		double down = py / (double) high;
		double x = (px - wide / 2.0) / (0.72 + down * 0.28);
		double l = (Math.sin(x * 0.21 + 0.6) * 0.62 + Math.sin(x * 0.47 + down * 1.3) * 0.28) * Math.min(1, 0.25 + down * 1.4);
		l += py < 8 ? -1.5 + py * 0.19 : 0;
		l += (px + py) % 2 == 0 ? 0.07 : -0.07;
		int in = Math.min(Math.min(px, wide - 1 - px), high - 1 - py);
		if (in < 2) {
			color = Cosmetics.mix(color, edge, 0.8);
			l += in == 0 ? -0.7 : 0.3;
		} else if (in == 2) {
			l -= 0.9;
		} else if (in == 4) {
			l += (px == in || px == wide - 1 - in ? py : px) % 4 < 2 ? 0.75 : -0.35;
		}
		return 0xFF000000 | Cosmetics.tone(color, Math.rint(l * 5) / 5);
	}

	private static Face drawn(Consumer<Graphics2D> paint) {
		BufferedImage i = new BufferedImage(80, 128, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = i.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		g.scale(2, 2);
		paint.accept(g);
		g.dispose();
		return (x, y, t) -> i.getRGB((int) Math.clamp(x * 2, 0, 79), (int) Math.clamp(y * 2, 0, 127)) & 0xFFFFFF;
	}

	/** A gradient from top to bottom. */
	private static void sky(Graphics2D g, int... colors) {
		for (int y = 0; y < 128; y++) {
			g.setColor(new Color(Cosmetics.ramp(y / 128.0, colors)));
			g.fill(new java.awt.geom.Rectangle2D.Double(0, y / 2.0, 40, 0.5));
		}
	}

	private static void disc(Graphics2D g, double x, double y, double r, int color) {
		g.setColor(new Color(color, color >>> 24 != 0));
		g.fill(new Ellipse2D.Double(x - r, y - r, r * 2, r * 2));
	}

	private static void shape(Graphics2D g, int color, double... at) {
		Path2D p = new Path2D.Double();
		p.moveTo(at[0], at[1]);
		for (int i = 2; i < at.length; i += 2) {
			p.lineTo(at[i], at[i + 1]);
		}
		p.closePath();
		g.setColor(new Color(color));
		g.fill(p);
	}

	private static void line(Graphics2D g, int color, double wide, double... at) {
		Path2D p = new Path2D.Double();
		p.moveTo(at[0], at[1]);
		for (int i = 2; i < at.length; i += 2) {
			p.lineTo(at[i], at[i + 1]);
		}
		g.setColor(new Color(color));
		g.setStroke(new BasicStroke((float) wide, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(p);
	}

	/** Smooth noise that joins up with itself as t goes from 0 to 1. */
	private static double swirl(double x, double y, double t) {
		double a = t * Math.PI * 2;
		return (Math.sin(x * 0.16 + Math.sin(y * 0.09 + a) * 1.8) + Math.sin(y * 0.13 - a + Math.sin(x * 0.11) * 2)
			+ Math.sin((x + y) * 0.08 + Math.cos(a) * 1.2)) / 6 + 0.5;
	}

	/** Steps instead of a smooth change, which keeps the look of pixel art. */
	private static double steps(double v, int n) {
		return Math.floor(v * n) / (n - 1.0);
	}

	private static int spark(double x, double y) {
		int a = (int) Math.floor(x * 2);
		int b = (int) Math.floor(y * 2);
		int h = a * 374761393 + b * 668265263;
		h = (h ^ h >>> 13) * 1274126177;
		return (h ^ h >>> 16) & 0xFFFF;
	}

	static void all() throws Exception {
		cape("flow-cape", "Flow", 0, 1, 1, 0x123A8C, (x, y, t) -> {
			int[] c = {0xF4F8FF, 0xCFE0FF, 0x9CC2FF, 0x5F97FF, 0x3F7BFF, 0x2459D8, 0x173FA6, 0x102C78};
			double w = y + Math.sin(x * 0.16) * 5 + Math.sin(x * 0.33 + y * 0.05) * 1.6 - 4;
			int i = Math.clamp((int) Math.floor(w / 7.6), 0, 7);
			double in = w / 7.6 - i;
			// Every wave has a bright crest and gets deeper below it.
			return i > 0 && in >= 0 && in < 0.1 ? Cosmetics.mix(c[i], 0xFFFFFF, 0.7) : Cosmetics.mix(c[i], c[Math.min(7, i + 1)], Math.clamp(in, 0, 1) * 0.45);
		});
		cape("sunset-cape", "Sunset", 1, 1, 1, 0x2A1638, drawn(g -> {
			sky(g, 0x2E1D55, 0x63306E, 0xA94070, 0xE8685F, 0xFF9E5E, 0xFFC97A, 0xFFC97A, 0xFFC97A);
			for (int i = 4; i > 0; i--) {
				disc(g, 20, 30, 8 + i * 2.2, 0x22FFE9A8);
			}
			disc(g, 20, 30, 8, 0xFFF3C4);
			for (int i = 0; i < 4; i++) {
				g.setColor(new Color(0xF7A766));
				g.fill(new java.awt.geom.Rectangle2D.Double(10, 31 + i * 1.9, 20, 0.35 + i * 0.22));
			}
			double[][] clouds = {{5, 13, 9}, {30, 9, 11}, {33, 21, 8}, {3, 25, 6}};
			for (double[] c : clouds) {
				g.setColor(new Color(0xF08A7A));
				g.fill(new java.awt.geom.RoundRectangle2D.Double(c[0] - c[2] / 2, c[1], c[2], 1.5, 1.5, 1.5));
				g.fill(new java.awt.geom.RoundRectangle2D.Double(c[0] - c[2] / 4, c[1] - 1, c[2] * 0.6, 1.5, 1.5, 1.5));
				g.setColor(new Color(0xFFC39A));
				g.fill(new java.awt.geom.RoundRectangle2D.Double(c[0] - c[2] / 2 + 0.5, c[1] + 1, c[2] - 1, 0.5, 0.5, 0.5));
			}
			shape(g, 0x8A3A66, -1, 46, 6, 37, 9, 40, 15, 33, 20, 41, 26, 35, 31, 40, 36, 34, 41, 40, 41, 64, -1, 64);
			shape(g, 0xB35068, 15, 33, 20, 41, 17, 41, 14.5, 37);
			shape(g, 0xB35068, 36, 34, 41, 40, 38, 41, 35.6, 38);
			shape(g, 0x5A2550, -1, 50, 5, 45, 12, 51, 19, 45, 26, 51, 33, 45, 41, 51, 41, 64, -1, 64);
			shape(g, 0x331637, -1, 56, 9, 53, 20, 56, 30, 53, 41, 56, 41, 64, -1, 64);
			Random r = new Random(3);
			for (int i = 0; i < 15; i++) {
				double x = i * 2.9 - 0.5;
				double h = 4 + r.nextDouble() * 4;
				for (int k = 0; k < 3; k++) {
					shape(g, 0x200D26, x - 1.6 + k * 0.35, 57 - k * h / 4, x + 1.6 - k * 0.35, 57 - k * h / 4, x, 57 - k * h / 4 - h / 2.2);
				}
			}
			g.setColor(new Color(0x200D26));
			g.fillRect(0, 56, 40, 8);
		}));
		cape("midnight-cape", "Midnight", 1, 1, 1, 0x0A1030, drawn(g -> {
			sky(g, 0x080D2E, 0x111B55, 0x233180, 0x3D4CA0);
			Random r = new Random(4);
			for (int i = 0; i < 70; i++) {
				g.setColor(new Color(i % 5 == 0 ? 0xFFFFFF : i % 2 == 0 ? 0x9FB0EE : 0x5F70BE));
				g.fill(new java.awt.geom.Rectangle2D.Double(r.nextInt(80) / 2.0, r.nextInt(100) / 2.0, 0.5, 0.5));
			}
			for (double[] s : new double[][] {{7, 8, 2.2}, {33, 34, 2.6}, {9, 38, 1.7}, {32, 7, 1.4}}) {
				shape(g, 0xE8EEFF, s[0], s[1] - s[2], s[0] + 0.4, s[1] - 0.4, s[0] + s[2], s[1], s[0] + 0.4, s[1] + 0.4, s[0], s[1] + s[2], s[0] - 0.4, s[1] + 0.4, s[0] - s[2], s[1], s[0] - 0.4, s[1] - 0.4);
			}
			for (int i = 4; i > 0; i--) {
				disc(g, 20, 21, 8.5 + i * 1.5, 0x14DDE6FF);
			}
			java.awt.geom.Area moon = new java.awt.geom.Area(new Ellipse2D.Double(11.5, 12.5, 17, 17));
			moon.subtract(new java.awt.geom.Area(new Ellipse2D.Double(17, 9.5, 15, 15)));
			g.setColor(new Color(0xF8F1CF));
			g.fill(moon);
			g.setColor(new Color(0xDCCF9C));
			for (double[] c : new double[][] {{14, 23, 1.1}, {17.5, 26.6, 0.8}, {13.4, 19.2, 0.6}, {21.5, 27.2, 0.6}}) {
				g.fill(new Ellipse2D.Double(c[0] - c[2], c[1] - c[2], c[2] * 2, c[2] * 2));
			}
			for (int k = 0; k < 3; k++) {
				g.setColor(new Color(new int[] {0x4A59AE, 0x33418F, 0x1B2560}[k]));
				for (int i = 0; i < 7; i++) {
					double w = 5.5 + (i * 7 + k * 5) % 4;
					g.fill(new Ellipse2D.Double(i * 6.6 - 5 + k * 2, 51 + k * 4 - w / 3, w * 1.7, w * 1.6));
				}
				g.fill(new java.awt.geom.Rectangle2D.Double(0, 56 + k * 4, 40, 9));
			}
		}));
		cape("blossom-cape", "Blossom", 1, 1, 1, 0xB85C86, drawn(g -> {
			sky(g, 0xFFEDF4, 0xFFD3E3, 0xFFB3CF, 0xF293B8);
			for (double[] c : new double[][] {{8, 48, 9}, {31, 42, 11}, {20, 60, 12}}) {
				disc(g, c[0], c[1], c[2], 0x30FFFFFF);
			}
			line(g, 0x53292F, 3, 42, 3, 33, 10, 25, 15, 20, 20);
			line(g, 0x53292F, 2, 33, 10, 22, 9, 10, 13);
			line(g, 0x53292F, 1.7, 22, 18, 17, 25, 16, 33);
			line(g, 0x53292F, 1.2, 14, 11.5, 8, 7);
			line(g, 0x8A4C4C, 0.7, 41, 2.6, 33, 9.2, 25, 14.2, 20.6, 18.6);
			line(g, 0x8A4C4C, 0.5, 31, 9.2, 22, 8.4, 12, 11.8);
			Random r = new Random(9);
			for (double[] f : new double[][] {{9, 13, 3.6}, {17, 8, 3.2}, {26, 8, 3.7}, {16, 33, 3.7}, {20, 23, 3.3}, {33, 14, 3.4}, {8, 6, 2.5}, {27, 17, 2.7}, {12, 26, 2.3}}) {
				flower(g, f[0], f[1], f[2], r.nextDouble() * 72);
			}
			for (int i = 0; i < 18; i++) {
				AffineTransform was = g.getTransform();
				g.translate(3 + r.nextDouble() * 34, 38 + r.nextDouble() * 22);
				g.rotate(r.nextDouble() * 6);
				g.setColor(new Color(i % 3 == 0 ? 0xFFFFFF : 0xFFDCE8));
				g.fill(new Ellipse2D.Double(-1.3, -0.7, 2.6, 1.4));
				g.setColor(new Color(0xF7A3C2));
				g.fill(new Ellipse2D.Double(0.4, -0.3, 0.8, 0.6));
				g.setTransform(was);
			}
		}));
		cape("ember-cape", "Ember", 1, 1, 1, 0x1B0C0C, (x, y, t) -> {
			double tongue = 11 * Math.abs(Math.sin(x * 0.2 + 0.5 + Math.sin(y * 0.14) * 0.35)) + 6 * Math.abs(Math.sin(x * 0.47 + Math.sin(y * 0.2) * 0.6));
			double d = y - 47 + tongue;
			if (d < 0) {
				int h = spark(x, y);
				boolean ember = h < 900 && y > 8;
				return ember ? h < 300 ? 0xFFD27A : 0xF0641E : Cosmetics.mix(Cosmetics.ramp(steps(y / 48, 9), 0x150B0E, 0x2A1013, 0x4E1815), 0xC4301C, Math.max(0, 0.3 + d * 0.08));
			}
			double in = d + Math.sin(x * 0.9 + y * 0.3) * 0.7;
			return in < 1 ? 0xE2431F : in < 5 ? 0xC4301C : in < 6 ? 0xFF7F33 : in < 11 ? 0xF0641E : in < 12 ? 0xFFC04D : in < 17 ? 0xFFA32B : in < 18 ? 0xFFF0A8 : 0xFFDC6B;
		});
		cape("frost-cape", "Frost", 1, 1, 1, 0x2D6C9E, drawn(g -> {
			sky(g, 0xF0FAFF, 0xC4E9FB, 0x86C6EC, 0x4A97CC);
			Random r = new Random(6);
			for (int i = 0; i < 26; i++) {
				double x = r.nextDouble() * 40;
				double y = 6 + r.nextDouble() * 54;
				line(g, 0xF7FCFF, 0.4, x - 0.7, y, x + 0.7, y);
				line(g, 0xF7FCFF, 0.4, x, y - 0.7, x, y + 0.7);
			}
			// Ice growing in from the edges.
			for (int i = 0; i < 11; i++) {
				double x = i * 4 - 1;
				double h = 5 + (i * 5 % 7);
				shape(g, 0xD9F1FD, x, 64, x + 1.8, 64 - h, x + 4, 64);
				shape(g, 0xFFFFFF, x, 64, x + 1.8, 64 - h, x + 1.9, 64);
			}
			snowflake(g, 20, 28, 15, 0x3F86BC, 2.3);
			snowflake(g, 20, 28, 15, 0xFFFFFF, 1.2);
			snowflake(g, 7, 50, 4.5, 0xFFFFFF, 0.6);
			snowflake(g, 33, 8, 4.5, 0x5FA9D8, 0.6);
			snowflake(g, 33, 48, 3.6, 0xFFFFFF, 0.5);
		}));
		cape("checker-cape", "Checkered", 0, 1, 1, 0x16171A, (x, y, t) -> {
			double in = Math.min(Math.min(Shade.floorMod(x, 8), 8 - Shade.floorMod(x, 8)), Math.min(Shade.floorMod(y, 8), 8 - Shade.floorMod(y, 8)));
			boolean light = ((int) (x / 8) + (int) (y / 8)) % 2 == 0;
			return light ? in < 0.5 ? 0xFFFFFF : in < 1 ? 0xE2E4E9 : 0xF2F3F5 : in < 0.5 ? 0x0F1013 : in < 1 ? 0x2B2E35 : 0x1B1D21;
		});
		cape("racer-cape", "Racer", 0, 1, 1, 0x7E1118, drawn(g -> {
			sky(g, 0xE8303D, 0xD62330, 0xB81A27);
			g.setColor(new Color(0x9E1420));
			g.fill(new java.awt.geom.Rectangle2D.Double(12.3, 0, 5.4, 64));
			g.fill(new java.awt.geom.Rectangle2D.Double(22.3, 0, 5.4, 64));
			g.setColor(new Color(0xF7F7F7));
			g.fill(new java.awt.geom.Rectangle2D.Double(13, 0, 4, 64));
			g.fill(new java.awt.geom.Rectangle2D.Double(23, 0, 4, 64));
			disc(g, 20, 25, 11, 0x9E1420);
			disc(g, 20, 25, 10.2, 0xF7F7F7);
			g.setColor(new Color(0x1B1D21));
			g.setStroke(new BasicStroke(0.6f));
			g.draw(new Ellipse2D.Double(11, 16, 18, 18));
			shape(g, 0x1B1D21, 13.8, 18.5, 25.5, 18.5, 25.5, 21, 19.8, 32, 16.6, 32, 22, 21.6, 13.8, 21.6);
			for (int y = 0; y < 4; y++) {
				for (int x = 0; x < 16; x++) {
					g.setColor(new Color((x + y) % 2 == 0 ? 0x1B1D21 : 0xF7F7F7));
					g.fill(new java.awt.geom.Rectangle2D.Double(x * 2.5, 54 + y * 2.5, 2.5, 2.5));
				}
			}
		}));
		cape("emerald-cape", "Emerald", 1, 1, 1, 0x0A3B26, drawn(g -> {
			sky(g, 0x146846, 0x0F5236, 0x0A3E29);
			for (int y = -1; y < 9; y++) {
				for (int x = -1; x < 6; x++) {
					double cx = x * 8 + (y & 1) * 4;
					double cy = y * 8;
					line(g, 0x0C4630, 0.5, cx, cy - 4, cx + 4, cy + 4, cx, cy + 12, cx - 4, cy + 4, cx, cy - 4);
				}
			}
			g.setColor(new Color(0xD9B24A));
			g.setStroke(new BasicStroke(0.8f));
			g.draw(new java.awt.geom.Rectangle2D.Double(3.6, 3.6, 32.8, 56.8));
			shape(g, 0x06281A, 20, 9.5, 32.5, 21.5, 32.5, 42.5, 20, 54.5, 7.5, 42.5, 7.5, 21.5);
			double[] o = {20, 11, 31, 22, 31, 42, 20, 53, 9, 42, 9, 22};
			double[] n = {20, 17.5, 26.5, 24.5, 26.5, 39.5, 20, 46.5, 13.5, 39.5, 13.5, 24.5};
			int[] c = {0x7BF5B4, 0x2FC878, 0x147A46, 0x1D9A5A, 0x3CD888, 0xB6FFD8};
			for (int i = 0; i < 6; i++) {
				int k = (i + 1) % 6;
				shape(g, c[i], o[i * 2], o[i * 2 + 1], o[k * 2], o[k * 2 + 1], n[k * 2], n[k * 2 + 1], n[i * 2], n[i * 2 + 1]);
			}
			shape(g, 0x35D582, n);
			shape(g, 0x5CEBA0, 20, 17.5, 26.5, 24.5, 13.5, 36, 13.5, 24.5);
			shape(g, 0xD8FFEA, 16, 23.5, 18.6, 20.8, 15, 32, 15, 25);
			line(g, 0xE6FFF2, 0.4, 20, 11, 20, 17.5);
			line(g, 0xBDFBDA, 0.4, 9, 22, 13.5, 24.5);
			line(g, 0x8CF0BC, 0.4, 31, 22, 26.5, 24.5);
		}));
		cape("storm-cape", "Storm", 1, 1, 1, 0x1C2030, drawn(g -> {
			sky(g, 0x4A5270, 0x343C5C, 0x232A45, 0x171C32);
			Random r = new Random(12);
			for (int i = 0; i < 46; i++) {
				double x = r.nextDouble() * 46;
				double y = 16 + r.nextDouble() * 48;
				line(g, i % 3 == 0 ? 0x7C89B4 : 0x4F5A82, 0.4, x, y, x - 1.1, y + 3.4);
			}
			int[] tones = {0x59628A, 0x707A9E, 0x8D97B8};
			for (int k = 0; k < 3; k++) {
				g.setColor(new Color(tones[k]));
				for (int i = 0; i < 7; i++) {
					double w = 9 + (i * 5 + k * 3) % 5;
					g.fill(new Ellipse2D.Double(i * 7 - 7 + k * 1.7, 9 - k * 3.6 - w / 2, w * 1.25, w));
				}
			}
			for (double w : new double[] {5, 3.4}) {
				line(g, w > 4 ? 0x4A5280 : 0x6D74A0, w, 24, 17, 15, 34, 22, 34, 14, 55);
			}
			shape(g, 0xFFC524, 23.5, 15, 11, 36.5, 19, 36.5, 12.5, 58, 30.5, 30, 21.5, 30, 28.5, 15);
			shape(g, 0xFFF2A6, 23.8, 16.2, 13, 35.3, 20.6, 35.3, 16, 50, 28, 31.2, 19.4, 31.2, 26.4, 16.2);
			line(g, 0xFFE27A, 0.6, 28, 31, 33, 37, 31.5, 41, 35, 46);
			line(g, 0xFFE27A, 0.6, 13, 36, 8, 41, 9.5, 45);
		}));
		cape("heart-cape", "Heart", 0, 1, 1, 0x7E1535, drawn(g -> {
			sky(g, 0xFFF6F3, 0xF9E6E4);
			for (int y = 0; y < 10; y++) {
				for (int x = 0; x < 6; x++) {
					heart(g, x * 8 + (y & 1) * 4, y * 7 + 2, 1.15, 0xF6C9CF);
				}
			}
			heart(g, 20, 29.6, 14.4, 0x9C1638);
			heart(g, 20, 29, 13.4, 0xE8315B);
			g.setClip(heartPath(20, 29, 13.4));
			disc(g, 15, 22, 11, 0x40FF8FA8);
			disc(g, 26, 40, 9, 0x30800A2C);
			g.setClip(null);
			g.setStroke(new BasicStroke(0.7f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1, new float[] {1.6f, 1.1f}, 0));
			g.setColor(new Color(0xFFC2CE));
			g.draw(heartPath(20, 28.8, 11.4));
			line(g, 0xFFE3E8, 1.6, 11.5, 24.5, 12, 22, 14, 20.4);
		}));
		cape("royal-cape", "Royal", 2, 1, 1, 0xB98A2B, (x, y, t) -> {
			double in = Math.min(Math.min(x, 40 - x), 64 - y);
			if (in < 5) {
				// Ermine: white fur with small black tails.
				double gx = Shade.floorMod(x + y * 0.5, 4) - 2;
				double gy = Shade.floorMod(y, 5) - 2.5;
				return in > 4.4 ? 0xD9A93A : Math.abs(gx) < 0.55 - gy * 0.12 && Math.abs(gy) < 1.2 ? 0x23242A : Shade.noise(x * 1.6, y * 0.9, 3) > 0.62 ? 0xFFFFFF : 0xE9E7E4;
			}
			int row = (int) Math.floor(y / 10);
			double dx = Shade.floorMod(x + 0 + (row & 1) * 6, 12) - 6;
			double dy = Shade.floorMod(y, 10) - 5;
			// A lily: a middle leaf, two curled ones and a band.
			boolean leaf = Math.abs(dx) < 1.15 * Math.sqrt(Math.max(0, 1 - Math.pow((dy + 0.9) / 3, 2)));
			double sx = Math.abs(dx) - 2;
			boolean curl = Math.hypot(sx, dy + 0.4) < 1.55 && Math.hypot(sx - 0.35, dy + 0.1) > 0.75 && dy < 1.1;
			boolean band = Math.abs(dy - 1.4) < 0.45 && Math.abs(dx) < 2;
			boolean foot = dy > 1.7 && dy < 3.4 && Math.abs(Math.abs(dx) - (dy - 1.4) * 0.5) < 0.45;
			int velvet = Cosmetics.mix(0x6A3AB4, 0x35186A, steps(y / 64, 10));
			velvet = Cosmetics.tone(velvet, (Shade.cloud(x * 0.3, y * 0.12, 2) - 0.5) * 2);
			return band ? 0xFFE08A : leaf || curl || foot ? dx < 0 ? 0xF7CB58 : 0xD9A436 : velvet;
		});
		cape("galaxy-cape", "Galaxy", 3, 10, 4, 0x120A2A, (x, y, t) -> {
			double n = swirl(x, y, t) * 0.75 + Shade.cloud(x * 0.16 + swirl(y, x, t) * 1.2, y * 0.16, 4) * 0.35 - 0.05;
			int c = Cosmetics.ramp(steps(Math.clamp(n, 0, 0.999), 18), 0x080518, 0x180C44, 0x3A1787, 0x7A2AAE, 0xD04FA8, 0xFFB0CB);
			int h = spark(x, y);
			if (h < 560) {
				return Cosmetics.mix(c, 0xFFFFFF, 0.55 + 0.45 * Math.sin((t + h * 0.137) * Math.PI * 2));
			}
			for (double[] s : new double[][] {{9, 14, 0}, {29, 25, 0.4}, {13, 44, 0.7}, {32, 53, 0.2}}) {
				double by = 0.55 + 0.45 * Math.sin((t + s[2]) * Math.PI * 2);
				double dx = Math.abs(x - s[0]);
				double dy = Math.abs(y - s[1]);
				double ray = 3.4 * by;
				if (dx < 0.4 && dy < ray || dy < 0.4 && dx < ray || dx + dy < 1.1) {
					return Cosmetics.mix(0xFFFFFF, c, Math.max(dx, dy) / 4.5);
				}
			}
			return c;
		});
		cape("lava-cape", "Lava", 2, 10, 4, 0x2A0D08, (x, y, t) -> {
			double n = swirl(x * 1.3, y * 1.3, t) + (Shade.cloud(x * 0.35, y * 0.35, 1) - 0.5) * 0.3;
			if (n < 0.44) {
				double rock = Shade.cloud(x * 0.7, y * 0.7, 6);
				int c = Cosmetics.ramp(steps(rock, 7), 0x170A0B, 0x331611, 0x55231B);
				return n > 0.41 ? 0x8E2412 : c;
			}
			return Cosmetics.ramp(steps(Math.clamp((n - 0.44) * 2.3, 0, 0.999), 9), 0xC7330F, 0xF26A1B, 0xFFA52B, 0xFFD95C, 0xFFF6BE);
		});
		cape("aurora-cape", "Aurora", 3, 12, 4, 0x061427, (x, y, t) -> {
			double a = t * Math.PI * 2;
			int c = Cosmetics.ramp(steps(y / 64, 22), 0x050D28, 0x0B1C42, 0x15305A);
			int h = spark(x, y);
			if (h < 420 && y < 46) {
				c = Cosmetics.mix(c, 0xFFFFFF, 0.4 + 0.5 * (h % 7) / 7.0);
			}
			for (int k = 0; k < 2; k++) {
				double way = k == 0 ? 1 : -1;
				double band = 20 + k * 15 + Math.sin(x * 0.14 + a * way + k * 2) * 6 + Math.sin(x * 0.29 - a * way) * 2.5;
				double d = y - band;
				// Curtains of light: thin rays going up from the band.
				double ray = 0.72 + 0.28 * Math.sin(x * 1.9 + Math.sin(x * 0.4 + a) * 2);
				double light = d < 0 ? Math.exp(d / (11 * ray)) * ray : Math.exp(-d / 1.7);
				int glow = Cosmetics.ramp(Math.clamp(-d / 24, 0, 1), 0x3BFFAE, 0x35D6E8, 0x9A6BFF, 0xE36BE0);
				c = Cosmetics.mix(c, glow, light * (k == 0 ? 0.95 : 0.7));
			}
			// Firs along the bottom, near ones darker.
			for (int k = 0; k < 2; k++) {
				double wide = k == 0 ? 4 : 6;
				double at = Shade.floorMod(x + k * 2.6, wide) - wide / 2;
				int tree = (int) Math.floor((x + k * 2.6) / wide);
				double top = 47 + k * 5 + (tree * 7 + k) % 4;
				double half = Shade.floorMod(y - top, 2.4) * 0.35 + (y - top) * 0.16;
				if (y > top && Math.abs(at) < half || y > 60 + k * 1.5) {
					c = k == 0 ? 0x0B2038 : 0x040A16;
				}
			}
			return c;
		});
		cape("prism-cape", "Prism", 3, 12, 3, 0x202227, (x, y, t) -> {
			// Triangles of glass, each a little brighter or darker than its neighbors.
			double s = 8;
			int row = (int) Math.floor(y / s);
			double in = y / s - row;
			double at = x / s + (row & 1) * 0.5;
			int col = (int) Math.floor(at);
			double u = at - col;
			boolean up = Math.abs(u - 0.5) * 2 < in;
			int side = up ? 0 : u < 0.5 ? -1 : 1;
			double edge = Math.min(Math.abs(Math.abs(u - 0.5) * 2 - in) * 0.45, Math.min(in, 1 - in)) * s;
			double hue = (col * s + row * s + side * 3) / 72.0 - t;
			double shade = ((col * 5 + row * 3 + side * 7 + 70) % 5) / 5.0;
			int c = Color.HSBtoRGB((float) hue, (float) (0.5 + shade * 0.2), (float) (0.82 + shade * 0.18)) & 0xFFFFFF;
			double shine = Shade.floorMod((x + y) / 104 - t, 1);
			c = shine < 0.07 ? Cosmetics.mix(c, 0xFFFFFF, 0.45) : c;
			return edge < 0.32 ? Cosmetics.mix(c, 0xFFFFFF, 0.6) : edge < 0.7 ? Cosmetics.tone(c, -0.6) : c;
		});
	}

	static void christmas() throws Exception {
		cape("present-cape", "Present", 0, 1, 1, 0x8E1A22, drawn(g -> {
			sky(g, 0xD42B36, 0xB81E2A);
			for (int y = 0; y < 10; y++) {
				for (int x = 0; x < 6; x++) {
					double cx = x * 8 + (y & 1) * 4;
					double cy = y * 7 + 1;
					if ((x + y) % 2 == 0) {
						snowflake(g, cx, cy, 2.1, 0xF9DCD8, 0.4);
					} else {
						disc(g, cx, cy, 0.7, 0xF08A88);
					}
				}
			}
			for (int k = 0; k < 2; k++) {
				AffineTransform was = g.getTransform();
				if (k == 1) {
					g.translate(0, 23);
					g.rotate(-Math.PI / 2);
					g.translate(-20, 0);
				}
				double far = k == 0 ? 64 : 40;
				g.setColor(new Color(0x7E1019));
				g.fill(new java.awt.geom.Rectangle2D.Double(15.2, 0, 9.8, far));
				g.setColor(new Color(0xF2C24F));
				g.fill(new java.awt.geom.Rectangle2D.Double(16, 0, 8, far));
				g.setColor(new Color(0xFFE59A));
				g.fill(new java.awt.geom.Rectangle2D.Double(17, 0, 1.2, far));
				g.setColor(new Color(0xC9902A));
				g.fill(new java.awt.geom.Rectangle2D.Double(22, 0, 0.8, far));
				g.setTransform(was);
			}
			for (int s = -1; s < 2; s += 2) {
				shape(g, 0xC9902A, 20, 22, 20 + s * 5, 36, 20 + s * 8, 33.5, 20 + s * 11, 35);
				Path2D loop = new Path2D.Double();
				loop.moveTo(20, 22);
				loop.curveTo(20 + s * 5, 8, 20 + s * 17, 10, 20 + s * 15, 20);
				loop.curveTo(20 + s * 14, 27, 20 + s * 6, 26, 20, 22);
				g.setColor(new Color(0xF7CE62));
				g.fill(loop);
				g.setColor(new Color(0x9C6A16));
				g.setStroke(new BasicStroke(0.6f));
				g.draw(loop);
				Path2D in = new Path2D.Double();
				in.moveTo(20 + s * 4, 20.5);
				in.curveTo(20 + s * 7, 13, 20 + s * 13, 13.5, 20 + s * 12, 19);
				in.curveTo(20 + s * 11, 23, 20 + s * 7, 23, 20 + s * 4, 20.5);
				g.setColor(new Color(0xB87E20));
				g.fill(in);
				line(g, 0xFFF0B8, 0.8, 20 + s * 5, 14.5, 20 + s * 9, 11.8, 20 + s * 12.5, 12.6);
			}
			disc(g, 20, 21.5, 3.6, 0x9C6A16);
			disc(g, 20, 21.5, 3, 0xF7CE62);
			disc(g, 19.2, 20.6, 1.1, 0xFFF0B8);
		}));
	}

	static void newYear() throws Exception {
		double[][] bursts = {{11, 13, 0xFF5C8A, 13}, {29, 24, 0xFFD24A, 12}, {12, 38, 0x4FE3FF, 12}, {29, 47, 0x9BFF7A, 10}};
		cape("fireworks-cape", "Fireworks", 2, 12, 3, 0x0A0F2A, (x, y, t) -> {
			int c = Cosmetics.ramp(steps(y / 64, 16), 0x070B22, 0x121A48, 0x2B2D6E);
			c = spark(x, y) < 260 ? 0xAEB9F0 : c;
			for (int i = 0; i < 4; i++) {
				double age = (t + i * 0.27) % 1;
				double dx = x - bursts[i][0];
				double dy = y - bursts[i][1] - age * age * 3;
				double d = Math.hypot(dx, dy);
				double a = Math.atan2(dy, dx) * 9 / Math.PI;
				double off = Math.abs(a - Math.rint(a)) * d * Math.PI / 9;
				double head = Math.sqrt(age) * bursts[i][3] * (Math.floorMod((int) Math.rint(a), 2) == 0 ? 1 : 0.72);
				int color = (int) bursts[i][2];
				if (d < head && d > head - 6 && off < 0.42) {
					c = Cosmetics.mix(c, d > head - 1 ? 0xFFFFFF : color, (1 - age) * 1.25 * (1 - (head - d) / 7));
				} else if (d < 6 - age * 12) {
					c = Cosmetics.mix(c, color, 0.5 - d / 14);
				}
			}
			// A town under the sky.
			int house = (int) Math.floor(x / 4.5);
			double roof = 56 + (house * 5 + 3) % 4;
			if (y > roof) {
				boolean window = Shade.floorMod(x, 4.5) > 1 && Shade.floorMod(x, 1.6) < 0.7 && Shade.floorMod(y, 2) < 0.9 && y > roof + 1 && spark(Math.floor(x / 1.6), Math.floor(y / 2)) % 3 != 0;
				return window ? 0xFFD98A : 0x060919;
			}
			return c;
		});
	}

	static void easter() throws Exception {
		cape("egg-cape", "Painted egg", 0, 1, 1, 0x6E8BD8, (x, y, t) -> {
			double dy = y - 32;
			double wide = dy < 0 ? 12.5 + (dy + 25) * 0.12 : 15.6;
			double e = Math.hypot((x - 20) / wide, dy / (dy < 0 ? 25 : 21));
			if (e > 1) {
				double dot = Math.hypot(Shade.floorMod(x + ((int) Math.floor(y / 5) & 1) * 3, 6) - 3, Shade.floorMod(y, 5) - 2.5);
				double shadow = Math.hypot((x - 21) / 15.8, (y - 34) / 23);
				return shadow < 1.02 ? 0x7D9BE6 : dot < 0.8 ? 0xDCE7FF : 0xA9C4FF;
			}
			double bend = y + Math.pow((x - 20) / wide, 2) * -2.6;
			int k = Math.floorMod((int) Math.floor((bend + 1) / 7), 5);
			double in = Shade.floorMod(bend + 1, 7);
			double wave = Math.abs(Shade.floorMod(x, 5) - 2.5);
			int c = switch (k) {
				case 0 -> Math.hypot(Shade.floorMod(x, 5) - 2.5, in - 3.5) < 1.4 ? 0xFFFFFF : 0xFF9FC0;
				case 1 -> Math.abs(in - 2.2 - wave) < 0.9 ? 0xFFF6C8 : 0xF77FA8;
				case 2 -> Shade.floorMod(x + in, 3) < 1.3 ? 0xFFD66B : 0xFFF0A8;
				case 3 -> Math.abs(in - 5 + wave) < 0.9 ? 0xE8FFF4 : 0x6FD3A5;
				default -> Math.min(Math.abs(Shade.floorMod(x, 5) - 2.5), Math.abs(in - 3.5)) < 0.5 && Math.hypot(Shade.floorMod(x, 5) - 2.5, in - 3.5) < 1.9 ? 0xFFFFFF : 0xB49DF5;
			};
			c = in < 0.6 ? 0xFFFDF6 : c;
			double shine = Math.hypot((x - 14.5) / 3, (y - 18) / 6);
			double l = e > 0.96 ? -1.6 : -Math.max(0, Math.hypot(x - 15, y - 24) - 13) * 0.075 + (shine < 1 ? 1.5 : 0);
			return Cosmetics.tone(c, Math.rint(l * 4) / 4);
		});
	}

	static void summer() throws Exception {
		cape("beach-cape", "Beach day", 1, 10, 5, 0xCFA768, (x, y, t) -> {
			double a = t * Math.PI * 2;
			double shore = 39 + Math.sin(x * 0.2 + 1) * 2 + Math.sin(a) * 2.4 + Math.sin(x * 0.55 + a) * 0.7;
			// Palm leaves reaching in from the corner.
			for (int k = 0; k < 5; k++) {
				double angle = 0.15 + k * 0.36;
				double u = x * Math.cos(angle) + (y - 1) * Math.sin(angle);
				double v = -x * Math.sin(angle) + (y - 1) * Math.cos(angle) - u * u * 0.012;
				double half = 2.3 * Math.sin(Math.PI * Math.clamp(u / (17 + k % 2 * 3), 0, 1));
				if (u > 0 && Math.abs(v) < half && (Shade.floorMod(u - Math.abs(v), 1.7) > 0.45 || Math.abs(v) < 0.4)) {
					return Math.abs(v) < 0.3 ? 0x9ED66B : v < 0 ? 0x3FA35A : 0x2B8049;
				}
			}
			double sun = Math.hypot(x - 29, y - 11);
			if (y < 24) {
				double cloud = Math.min(Math.hypot((x - 12) / 1.6, y - 19) - 2.2, Math.min(Math.hypot((x - 16) / 1.5, y - 18) - 2.8, Math.hypot((x - 34) / 1.8, y - 20.5) - 1.8));
				return sun < 5 ? 0xFFF3B8 : sun < 5.8 ? 0xFFE07A : sun < 8 ? 0xBDEBFF : cloud < 0 && y < 21.5 ? cloud > -0.6 ? 0xE3F6FF : 0xFFFFFF : Cosmetics.ramp(steps(y / 24, 12), 0x4DBBF7, 0x9ADDFF, 0xDDF6FF);
			}
			if (y < shore) {
				double depth = (y - 24) / (shore - 24);
				double glint = Math.sin(x * 0.9 + Math.sin(y * 1.7) * 3 + a) + Math.sin(y * 2.6);
				int c = Cosmetics.ramp(steps(depth, 9), 0x1478BE, 0x1C9BD6, 0x3CCBD8, 0x8DEBDD);
				return glint > 1.55 ? Cosmetics.mix(c, 0xFFFFFF, 0.6) : c;
			}
			if (y < shore + 1.6) {
				return 0xFFFFFF;
			}
			// A starfish, a shell and a towel on the sand.
			double fx = x - 9;
			double fy = y - 54;
			double star = Math.hypot(fx, fy) / (1.7 + 1.5 * Math.cos(Math.atan2(fy, fx) * 5 + 1.5));
			if (star > 0 && star < 1) {
				return star < 0.45 ? 0xFF9A6B : 0xF26D4F;
			}
			double tx = (x - 28) * 0.95 + (y - 53) * 0.3;
			double ty = (y - 53) * 0.95 - (x - 28) * 0.3;
			if (Math.abs(tx) < 6 && Math.abs(ty) < 4) {
				return Math.abs(tx) > 5.6 ? 0xFFFFFF : Shade.floorMod(ty + 4, 2) < 1 ? 0xFF6F91 : 0xFFF4F0;
			}
			int c = y < shore + 4.5 ? 0xDDB878 : Shade.cloud(x * 0.3, y * 0.3, 2) > 0.52 ? 0xF8DFA6 : 0xF2D295;
			return spark(x, y) % 23 == 0 ? Cosmetics.tone(c, -0.9) : c;
		});
	}

	private static Path2D heartPath(double x, double y, double s) {
		Path2D p = new Path2D.Double();
		p.moveTo(x, y + s);
		p.curveTo(x - s * 1.5, y - s * 0.05, x - s * 0.95, y - s * 1.15, x, y - s * 0.38);
		p.curveTo(x + s * 0.95, y - s * 1.15, x + s * 1.5, y - s * 0.05, x, y + s);
		p.closePath();
		return p;
	}

	private static void heart(Graphics2D g, double x, double y, double s, int color) {
		g.setColor(new Color(color));
		g.fill(heartPath(x, y, s));
	}

	private static void snowflake(Graphics2D g, double x, double y, double r, int color, double wide) {
		for (int i = 0; i < 6; i++) {
			double a = Math.PI / 3 * i + Math.PI / 6;
			double c = Math.cos(a);
			double s = Math.sin(a);
			line(g, color, wide, x, y, x + c * r, y + s * r);
			for (double at : new double[] {0.45, 0.72}) {
				for (int k = -1; k < 2; k += 2) {
					double far = r * (at < 0.5 ? 0.3 : 0.22);
					line(g, color, wide * 0.8, x + c * r * at, y + s * r * at, x + c * r * at + Math.cos(a + k * 0.95) * far, y + s * r * at + Math.sin(a + k * 0.95) * far);
				}
			}
		}
	}

	private static void flower(Graphics2D g, double x, double y, double r, double turn) {
		for (int pass = 0; pass < 2; pass++) {
			for (int i = 0; i < 5; i++) {
				AffineTransform was = g.getTransform();
				g.translate(x, y);
				g.rotate(Math.toRadians(turn + i * 72));
				if (pass == 0) {
					g.setColor(new Color(0xE58FB0));
					g.fill(new Ellipse2D.Double(r * 0.02, -r * 0.45, r * 1.08, r * 0.9));
				} else {
					g.setColor(new Color(0xFFFFFF));
					g.fill(new Ellipse2D.Double(r * 0.08, -r * 0.37, r * 0.94, r * 0.74));
					g.setColor(new Color(0xFFC4D8));
					g.fill(new Ellipse2D.Double(r * 0.1, -r * 0.16, r * 0.5, r * 0.32));
				}
				g.setTransform(was);
			}
		}
		disc(g, x, y, r * 0.24, 0xE8A62E);
		disc(g, x - r * 0.06, y - r * 0.06, r * 0.13, 0xFFE38A);
	}
}

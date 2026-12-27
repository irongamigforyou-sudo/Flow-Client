import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.util.function.Consumer;
import javax.imageio.ImageIO;

/** Draws the smooth shapes and the logo that Flow's screens in the game are made of. Run from the project folder. */
public final class Textures {
	private static final String OUT = "mod/src/main/resources/assets/flow/textures/gui/";

	public static void main(String[] args) throws Exception {
		new File(OUT).mkdirs();
		image("corners", 528, 528, g -> {
			for (int r = 1; r <= 64; r++) {
				int x = (r - 1) % 8 * 66 + 1;
				int y = (r - 1) / 8 * 66 + 1;
				g.setClip(x, y, r, r);
				g.fill(new Ellipse2D.Double(x, y, r * 2, r * 2));
				g.setClip(null);
			}
		});
		image("wave", 512, 128, g -> {
			Path2D wave = new Path2D.Double();
			wave.moveTo(0, 128);
			for (int x = 0; x <= 512; x++) {
				double a = x / 512.0 * Math.PI * 2;
				wave.lineTo(x, 26 + Math.sin(a) * 15 + Math.sin(a * 2 + 1) * 6);
			}
			wave.lineTo(512, 128);
			g.fill(wave);
		});
		for (int height = 24; height <= 240; height += 12) {
			logo(height);
		}
	}

	private static void logo(int height) throws Exception {
		int width = Math.round(height * 1012 / 412f);
		image("logo_" + height, width, height, g -> {
			g.scale(height / 412.0, height / 412.0);
			g.translate(6, 6);
			g.scale(4, 4);
			Area letters = new Area(path("M8 100 V36 C8 12 21 0 44 0 H56 V19 H46 C34 19 28 25 28 36 V41 H51 V59 H28 V100 Z M63 0 H83 V100 H63 Z M164 32 H185 L193 70 L201 32 H215 L223 70 L231 32 H252 L236 100 H214 L208 73 L202 100 H180 Z"));
			letters.add(new Area(new Ellipse2D.Double(93, 32, 68, 68)));
			letters.subtract(new Area(new Ellipse2D.Double(106, 45, 42, 42)));
			g.fill(letters);
		});
		image("logo_wave_" + height, width, height, g -> {
			g.scale(height / 412.0, height / 412.0);
			g.translate(6, 6);
			g.scale(4, 4);
			Path2D wave = path("M108.5 67 C115 59 121 60 127 65 C133 70 140 71 145.5 64");
			wave.append(new Arc2D.Double(127 - 18.6, 66 - 18.6, 37.2, 37.2, 5, -190, Arc2D.OPEN), true);
			wave.closePath();
			g.fill(wave);
		});
	}

	private static void image(String name, int w, int h, Consumer<Graphics2D> draw) throws Exception {
		BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		draw.accept(pen(image));
		// Clear pixels stay white, or smooth scaling would mix dark edges in.
		for (int i = 0; i < w * h; i++) {
			image.setRGB(i % w, i / w, image.getRGB(i % w, i / w) | 0xFFFFFF);
		}
		ImageIO.write(image, "png", new File(OUT + name + ".png"));
		blur(name);
	}

	private static void blur(String name) throws Exception {
		Files.writeString(new File(OUT + name + ".png.mcmeta").toPath(), "{\"texture\": {\"blur\": true, \"clamp\": true}}\n");
	}

	private static Graphics2D pen(BufferedImage image) {
		Graphics2D g = image.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		g.setColor(Color.WHITE);
		return g;
	}

	/** Reads the few path commands the logo uses: M L H V C Q Z, all absolute. */
	private static Path2D path(String text) {
		Path2D p = new Path2D.Double();
		String[] in = text.trim().replaceAll("([A-Z])", " $1 ").trim().split("\\s+");
		double x = 0;
		double y = 0;
		String op = "M";
		for (int i = 0; i < in.length;) {
			if (Character.isLetter(in[i].charAt(0))) {
				op = in[i++];
				if (op.equals("Z")) {
					p.closePath();
					continue;
				}
			}
			double[] v = new double[op.equals("C") ? 6 : op.equals("Q") ? 4 : op.equals("H") || op.equals("V") ? 1 : 2];
			for (int k = 0; k < v.length; k++) {
				v[k] = Double.parseDouble(in[i++]);
			}
			switch (op) {
				case "M" -> p.moveTo(x = v[0], y = v[1]);
				case "L" -> p.lineTo(x = v[0], y = v[1]);
				case "H" -> p.lineTo(x = v[0], y);
				case "V" -> p.lineTo(x, y = v[0]);
				case "Q" -> p.quadTo(v[0], v[1], x = v[2], y = v[3]);
				default -> p.curveTo(v[0], v[1], v[2], v[3], x = v[4], y = v[5]);
			}
		}
		return p;
	}

	/** One icon on a 24 by 24 canvas. Lines first, then filled shapes. */
}

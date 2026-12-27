import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;
import javax.imageio.ImageIO;

/** Draws Flow's own player, shown until somebody signs in: java art/Skin.java launcher/src/main/resources/skin.png */
public class Skin {
	static final BufferedImage OUT = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
	static final Random RANDOM = new Random(7);

	static void fill(int x, int y, int w, int h, int color) {
		for (int j = y; j < y + h; j++) {
			for (int i = x; i < x + w; i++) {
				float by = 0.95f + RANDOM.nextInt(5) * 0.022f;
				Color c = new Color(color);
				OUT.setRGB(i, j, new Color(Math.min(255, (int) (c.getRed() * by)), Math.min(255, (int) (c.getGreen() * by)), Math.min(255, (int) (c.getBlue() * by))).getRGB());
			}
		}
	}

	/** Fills all six sides of a box laid out the way skins are. */
	static void box(int u, int v, int w, int h, int d, int color) {
		fill(u + d, v, w * 2, d, color);
		fill(u, v + d, (w + d) * 2, h, color);
	}

	public static void main(String[] args) throws Exception {
		int skin = 0xC98B62;
		int hair = 0x2A1C18;
		int hoodie = 0x2F62E0;
		int light = 0xF2F5FA;
		int pants = 0x262B36;

		box(0, 0, 8, 8, 8, skin);
		fill(8, 0, 8, 8, hair);
		fill(0, 8, 32, 3, hair);
		fill(0, 11, 6, 2, hair);
		fill(18, 11, 14, 4, hair);
		fill(8, 11, 2, 1, hair);
		fill(13, 11, 3, 1, hair);
		fill(9, 12, 1, 1, light);
		fill(10, 12, 1, 1, 0x2C5BD8);
		fill(13, 12, 1, 1, 0x2C5BD8);
		fill(14, 12, 1, 1, light);
		fill(11, 14, 2, 1, 0x9A5F45);
		// A tuft of hair on the outer layer.
		fill(40, 0, 8, 8, hair);
		fill(40, 8, 8, 2, hair);
		fill(40, 10, 2, 1, hair);
		fill(46, 10, 2, 1, hair);
		fill(32, 8, 8, 3, hair);
		fill(48, 8, 16, 4, hair);

		// A blue hoodie with the logo's wave across it.
		box(16, 16, 8, 12, 4, hoodie);
		int[] wave = {26, 25, 25, 26, 27, 27, 26, 25};
		for (int x = 0; x < 24; x++) {
			int y = wave[x % 8];
			fill(16 + x, y, 1, 2, light);
			fill(16 + x, y + 2, 1, 32 - y - 2, 0x2450BD);
		}
		fill(22, 20, 4, 1, 0x1E419B);
		for (int[] arm : new int[][] {{40, 16}, {32, 48}}) {
			box(arm[0], arm[1], 4, 12, 4, hoodie);
			fill(arm[0], arm[1] + 13, 16, 1, light);
			fill(arm[0], arm[1] + 14, 16, 2, skin);
			fill(arm[0] + 8, arm[1], 4, 4, skin);
		}
		for (int[] leg : new int[][] {{0, 16}, {16, 48}}) {
			box(leg[0], leg[1], 4, 12, 4, pants);
			fill(leg[0], leg[1] + 13, 16, 2, light);
			fill(leg[0], leg[1] + 15, 16, 1, 0x3F7BFF);
		}
		Graphics2D g = OUT.createGraphics();
		g.dispose();
		ImageIO.write(OUT, "png", new File(args[0]));
	}
}

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;

/** Turns the drawings in icons.txt, and Flow's coin, into textures of ten by ten pixels each. Run from the project folder. */
public class Pixels {
	private static final String GAME = "mod/src/main/resources/assets/flow/textures/gui/";
	private static final String[] COIN = {
		"...oooo...",
		".oolllloo.",
		".ollbwbbo.",
		"olbbwwbbdo",
		"olbbwwbbdo",
		"olbwwwwbdo",
		"olbwwewbdo",
		".obbwebdo.",
		".oobbddoo.",
		"...oooo...",
	};

	public static void main(String[] args) throws Exception {
		BufferedImage coin = new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB);
		for (int i = 0; i < 100; i++) {
			coin.setRGB(i % 10, i / 10, switch (COIN[i / 10].charAt(i % 10)) {
				case 'o' -> 0xFF0E3A9E;
				case 'l' -> 0xFF7DB4FF;
				case 'b' -> 0xFF2F7DFF;
				case 'd' -> 0xFF1B5BD8;
				case 'w' -> 0xFFFFFFFF;
				case 'e' -> 0xFFBFD9FF;
				default -> 0;
			});
		}
		ImageIO.write(coin, "png", new File("launcher/src/main/resources/coin.png"));
		ImageIO.write(coin, "png", new File(GAME + "coin.png"));

		List<String> lines = Files.readAllLines(Path.of("art/icons.txt"));
		int count = lines.size() / 11;
		BufferedImage icons = new BufferedImage(80, 60, BufferedImage.TYPE_INT_ARGB);
		for (int i = 0; i < count; i++) {
			for (int y = 0; y < 10; y++) {
				String line = lines.get(i * 11 + 1 + y);
				if (line.length() != 10) {
					throw new IllegalArgumentException(lines.get(i * 11) + " row " + y + " is not ten wide");
				}
				for (int x = 0; x < 10; x++) {
					icons.setRGB(i % 8 * 10 + x, i / 8 * 10 + y, line.charAt(x) == '#' ? 0xFFFFFFFF : 0);
				}
			}
		}
		ImageIO.write(icons, "png", new File(GAME + "icons.png"));
		System.out.println(count + " icons");
	}
}

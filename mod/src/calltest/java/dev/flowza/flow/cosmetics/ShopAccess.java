package dev.flowza.flow.cosmetics;

import dev.flowza.flow.FlowClient;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import javax.imageio.ImageIO;

/** Lets the shop test press the shop's buttons without a mouse. */
public final class ShopAccess {
	private ShopAccess() {
	}

	private static Field field(Class<?> type, String name) throws ReflectiveOperationException {
		Field f = type.getDeclaredField(name);
		f.setAccessible(true);
		return f;
	}

	public static boolean owns(String id) {
		return Wardrobe.owns(Catalog.get(id));
	}

	public static List<String> badCosmetics() {
		return Catalog.shop().stream().filter(c -> c.icon() == null || c.type != Cosmetic.Type.CAPE && c.type != Cosmetic.Type.AURA && c.pieces().isEmpty()).map(c -> c.id).toList();
	}

	public static void show(ShopScreen screen, int tab, String type, double scroll, String pick) {
		try {
			field(ShopScreen.class, "tab").setInt(null, tab);
			field(ShopScreen.class, "type").set(null, type == null ? null : Cosmetic.Type.valueOf(type));
			field(ShopScreen.class, "scroll").setDouble(screen, scroll);
			screen.pick(pick == null ? null : Catalog.get(pick));
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Buys and puts on, the way the button does. */
	public static void buy(ShopScreen screen, String id) {
		int before = Wardrobe.coins();
		Cosmetic c = Catalog.get(id);
		int price = Wardrobe.price(c);
		screen.pick(c);
		screen.act();
		boolean right = Wardrobe.owns(c) && Wardrobe.wears(c) && before - Wardrobe.coins() == price;
		System.out.println("CALLTEST buy " + id + " for " + price + " right=" + right);
	}

	public static void tooPoor(ShopScreen screen, String id) {
		int before = Wardrobe.coins();
		screen.pick(Catalog.get(id));
		screen.act();
		System.out.println("CALLTEST too poor right=" + (!Wardrobe.owns(Catalog.get(id)) && Wardrobe.coins() == before));
	}

	public static void dropFiles(ShopScreen screen) {
		try {
			Path folder = Files.createDirectories(Path.of("drops"));
			BufferedImage picture = new BufferedImage(300, 300, BufferedImage.TYPE_INT_RGB);
			Graphics2D g = picture.createGraphics();
			g.setPaint(new java.awt.GradientPaint(0, 0, new Color(0x2B59FF), 0, 300, new Color(0xFF5C8A)));
			g.fillRect(0, 0, 300, 300);
			g.setColor(Color.WHITE);
			g.fillOval(90, 90, 120, 120);
			ImageIO.write(picture, "png", folder.resolve("Test_picture.png").toFile());

			BufferedImage skin = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
			for (int i = 0; i < 256; i++) {
				skin.setRGB(i % 16, i / 16, (i / 16 < 8 ? 0xFF35C46A : 0xFFFF9F2E) - ((i + i / 16) % 2 == 0 ? 0 : 0x101010));
			}
			ByteArrayOutputStream png = new ByteArrayOutputStream();
			ImageIO.write(skin, "png", png);
			String faces = "{\"north\":{\"uv\":[0,0,8,8],\"texture\":0},\"east\":{\"uv\":[0,0,8,8],\"texture\":0},\"south\":{\"uv\":[0,0,8,8],\"texture\":0},"
				+ "\"west\":{\"uv\":[0,0,8,8],\"texture\":0},\"up\":{\"uv\":[0,8,8,16],\"texture\":0},\"down\":{\"uv\":[0,8,8,16],\"texture\":0}}";
			Files.writeString(folder.resolve("Test-hat.bbmodel"), "{\"resolution\":{\"width\":16,\"height\":16},\"elements\":["
				+ "{\"from\":[-5,32,-5],\"to\":[5,35,5],\"faces\":" + faces + "},"
				+ "{\"from\":[-1,35,-1],\"to\":[1,41,1],\"rotation\":[0,0,20],\"origin\":[0,35,0],\"faces\":" + faces + "}],"
				+ "\"textures\":[{\"source\":\"data:image/png;base64," + Base64.getEncoder().encodeToString(png.toByteArray()) + "\"}]}");
			Files.writeString(folder.resolve("notes.txt"), "not a picture");
			screen.onFilesDrop(List.of(folder.resolve("notes.txt")));
			System.out.println("CALLTEST wrong file refused right=" + Catalog.own().isEmpty());
			screen.onFilesDrop(List.of(folder.resolve("Test_picture.png"), folder.resolve("Test-hat.bbmodel")));
			System.out.println("CALLTEST made " + Catalog.own().stream().map(c -> c.id + "/" + c.type).toList());
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	public static boolean canPublish() {
		return Catalog.canPublish();
	}

	public static void publishOwn() {
		for (Cosmetic c : Catalog.own()) {
			FlowClient.phone().publish(Catalog.shopId(c), c.json());
		}
	}

	public static boolean inShop(String id) {
		return Catalog.shop().stream().anyMatch(c -> c.id.equals(id)) && Catalog.isOnline(id);
	}

	public static void wear(String id) {
		Wardrobe.wear(Catalog.get(id), true);
	}

	public static List<String> seenOn(UUID uuid) {
		try {
			@SuppressWarnings("unchecked")
			java.util.Map<UUID, List<String>> others = (java.util.Map<UUID, List<String>>) field(Wardrobe.class, "OTHERS").get(null);
			return others.getOrDefault(uuid, List.of());
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}
}
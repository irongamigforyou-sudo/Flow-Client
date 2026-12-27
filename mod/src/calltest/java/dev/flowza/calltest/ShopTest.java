package dev.flowza.calltest;

import dev.flowza.flow.FlowClient;
import dev.flowza.flow.cosmetics.ShopAccess;
import dev.flowza.flow.cosmetics.ShopScreen;
import dev.flowza.flow.cosmetics.Wardrobe;
import dev.flowza.flow.phone.TestAccess;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/** Two players in one world: buying, wearing, making and publishing cosmetics, and seeing each other's. */
final class ShopTest {
	private record Step(String name, BooleanSupplier ready, Runnable action, int settle) {
	}

	private static final int PORT = 25599;
	private static final List<Step> STEPS = new ArrayList<>();
	private static final boolean HOST = "a".equals(System.getProperty("flow.testRole"));
	private static int wait = 40;
	private static int stuck;
	private static ShopScreen shop;

	private static final UUID GUEST = UUID.nameUUIDFromBytes("OfflinePlayer:FlowTestB".getBytes(java.nio.charset.StandardCharsets.UTF_8));

	static void check(String what, boolean right) {
		System.out.println("CALLTEST " + what + " right=" + right);
	}

	private static Minecraft mc() {
		return Minecraft.getInstance();
	}

	private static void step(String name, BooleanSupplier ready, Runnable action, int settle) {
		STEPS.add(new Step(name, ready, action, settle));
	}

	private static void then(String name, Runnable action, int settle) {
		step(name, () -> true, action, settle);
	}

	private static void shot(String name) {
		then("shot " + name, () -> Screenshot.grab(mc().gameDirectory, name + ".png", mc().gameRenderer.mainRenderTarget(), 1, m -> { }), 4);
	}

	private static void view(String name, int tab, String type, double scroll, String pick) {
		then("view " + name, () -> ShopAccess.show(shop, tab, type, scroll, pick), 26);
		shot(name);
	}

	private static void run(String command) {
		MinecraftServer server = mc().getSingleplayerServer();
		server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command));
	}

	/** Wears everything at once, seen from behind. */
	private static void set(String name, String... ids) {
		then("give " + name, () -> {
			for (String id : ids) {
				FlowClient.phone().send("admin.give", "uuid", mc().getUser().getProfileId(), "id", id);
			}
		}, 1);
		step("got " + name, () -> List.of(ids).stream().allMatch(ShopAccess::owns), () -> List.of(ids).forEach(ShopAccess::wear), 20);
		shot("set-" + name);
	}

	private static UUID other() {
		return mc().level.players().stream().map(p -> p.getUUID()).filter(u -> !u.equals(mc().player.getUUID())).findFirst().orElse(null);
	}

	private static boolean listening() {
		try (java.net.Socket s = new java.net.Socket()) {
			s.connect(new java.net.InetSocketAddress("127.0.0.1", PORT), 50);
			return true;
		} catch (java.io.IOException e) {
			return false;
		}
	}

	static void start() {
		step("title", () -> mc().gui.screen() instanceof TitleScreen && mc().gui.overlay() == null, () -> { }, 30);
		if (HOST) {
			shot("shop-title-screen");
		}
		step("online", () -> TestAccess.online(FlowClient.phone()), () -> {
			shop = new ShopScreen(mc().gui.screen());
			mc().gui.setScreen(shop);
		}, 20);
		if (HOST) {
			then("too poor", () -> ShopAccess.tooPoor(shop, "galaxy-cape"), 5);
			step("money", ShopAccess::canPublish, () -> {
				FlowClient.phone().send("admin.coins", "uuid", mc().getUser().getProfileId(), "amount", 20000);
				FlowClient.phone().send("admin.coins", "uuid", GUEST, "amount", 5000);
			}, 20);
			then("money came", () -> check("the owner gives coins, now " + Wardrobe.coins(), Wardrobe.coins() == 20500), 1);
			then("models", () -> check("all cosmetics load " + ShopAccess.badCosmetics(), ShopAccess.badCosmetics().isEmpty()), 1);
			view("shop-all", 0, null, 0, null);
			view("shop-capes", 0, "CAPE", 0, "galaxy-cape");
			view("shop-hats", 0, "HAT", 0, "witch-hat");
			view("shop-hats2", 0, "HAT", 9999, "propeller-cap");
			view("shop-face", 0, "FACE", 0, "pixel-shades");
			view("shop-wings", 0, "WINGS", 0, "dragon-wings");
			view("shop-back", 0, "BACK", 0, "jetpack");
			view("shop-aura", 0, "AURA", 0, "soul-aura");
			view("shop-pets", 0, "PET", 0, "fox-pet");
			view("shop-pets2", 0, "PET", 0, "dragon-pet");
			then("drop", () -> ShopAccess.dropFiles(shop), 30);
			shot("shop-make");
			step("publish", ShopAccess::canPublish, ShopAccess::publishOwn, 20);
			step("published", () -> ShopAccess.inShop("shop-test-picture") && ShopAccess.inShop("shop-test-hat"), () -> { }, 5);
			then("buy", () -> {
				ShopAccess.buy(shop, "crown");
				ShopAccess.buy(shop, "sunglasses");
				ShopAccess.buy(shop, "dragon-wings");
				ShopAccess.wear("my-test-picture");
			}, 10);
			view("shop-mine", 1, null, 0, null);
			then("make world", () -> mc().createWorldOpenFlows().createFreshLevel("shoptest-" + System.currentTimeMillis(), MinecraftServer.DEMO_SETTINGS,
				WorldOptions.DEMO_OPTIONS, WorldPresets::createNormalWorldDimensions, mc().gui.screen()), 20);
			step("in world", () -> mc().player != null && mc().gui.screen() == null, () -> {
				run("fill -7 150 -7 7 150 12 minecraft:smooth_quartz");
				run("time set 2000");
				run("gamemode creative @a");
				mc().getSingleplayerServer().setUsesAuthentication(false);
				mc().getSingleplayerServer().publishServer(MinecraftServer.MultiplayerScope.values()[MinecraftServer.MultiplayerScope.values().length - 1], PORT);
			}, 20);
		} else {
			step("money came", () -> Wardrobe.coins() >= 5000, () -> FlowClient.phone().send("admin.coins", "uuid", GUEST, "amount", 5000), 20);
			then("buy", () -> {
				check("only the owner gives coins, still " + Wardrobe.coins(), Wardrobe.coins() == 5500);
				ShopAccess.buy(shop, "top-hat");
				ShopAccess.buy(shop, "backpack");
				ShopAccess.buy(shop, "aurora-cape");
				ShopAccess.buy(shop, "hearts-aura");
			}, 5);
			step("owner's cosmetics arrived", () -> ShopAccess.inShop("shop-test-picture") && ShopAccess.inShop("shop-test-hat"),
				() -> System.out.println("CALLTEST only the owner publishes right=" + !ShopAccess.canPublish()), 5);
			step("join", ShopTest::listening, () -> ConnectScreen.startConnecting(new TitleScreen(), mc(), ServerAddress.parseString("127.0.0.1:" + PORT),
				new ServerData("test", "127.0.0.1:" + PORT, ServerData.Type.OTHER), false, null), 20);
		}
		step("both here", () -> mc().player != null && mc().gui.screen() == null && other() != null, () -> {
			if (HOST) {
				run("gamemode creative @a");
				run("tp FlowTestA 0 151 0 0 5");
				run("tp FlowTestB 0 151 4 180 5");
			}
		}, 60);
		step("sees the other's cosmetics", () -> ShopAccess.seenOn(other()).size() >= 3, () -> System.out.println("CALLTEST sees " + ShopAccess.seenOn(other())), 30);
		shot("sees-front");
		then("turn", () -> mc().player.setYRot(HOST ? 180 : 180), 60);
		shot("sees-back");
		then("armor", () -> {
			if (HOST) {
				run("item replace entity FlowTestA armor.head with minecraft:iron_helmet");
				run("item replace entity FlowTestA armor.chest with minecraft:iron_chestplate");
			}
		}, 20);
		shot("sees-armor-back");
		then("face each other", () -> mc().player.setYRot(HOST ? 0 : 180), 25);
		shot("sees-armor-front");
		then("own view", () -> mc().options.setCameraType(CameraType.THIRD_PERSON_FRONT), 20);
		shot("own-front");
		then("own view", () -> mc().options.setCameraType(CameraType.THIRD_PERSON_BACK), 20);
		shot("own-back");
		if (HOST) {
			set("one", "sunset-cape", "dragon-wings", "backpack", "witch-hat", "snorkel");
			set("two", "galaxy-cape", "angel-wings", "hero-sword", "crown", "bandana");
			set("three", "frost-cape", "crystal-wings", "turtle-shell", "beanie", "sunglasses");
			then("armor off", () -> run("clear FlowTestA"), 15);
			shot("set-three-bare");
			set("one-bare", "sunset-cape", "dragon-wings", "backpack", "witch-hat", "snorkel");
			set("two-bare", "galaxy-cape", "angel-wings", "hero-sword", "crown", "bandana");
			then("sneak", () -> mc().options.keyShift.setDown(true), 15);
			shot("set-sneak");
			then("stand", () -> mc().options.keyShift.setDown(false), 5);
			then("elytra", () -> run("item replace entity FlowTestA armor.chest with minecraft:elytra"), 15);
			shot("set-elytra");
		}
		then("fps", () -> System.out.println("CALLTEST fps=" + mc().getFps()), 60);
		then("pass", () -> System.out.println("CALLTEST PASS"), HOST ? 100 : 5);
		then("quit", () -> mc().stop(), 200);
		ClientTickEvents.END_CLIENT_TICK.register(mc -> tick());
	}

	private static void tick() {
		if (wait-- > 0 || STEPS.isEmpty()) {
			return;
		}
		Step step = STEPS.getFirst();
		if (step.ready.getAsBoolean()) {
			System.out.println("CALLTEST step " + step.name);
			STEPS.removeFirst();
			wait = step.settle;
			stuck = 0;
			step.action.run();
		} else if (++stuck > 20 * 50) {
			System.out.println("CALLTEST FAIL waiting for " + step.name + " on " + mc().gui.screen());
			mc().stop();
			STEPS.clear();
		}
	}
}
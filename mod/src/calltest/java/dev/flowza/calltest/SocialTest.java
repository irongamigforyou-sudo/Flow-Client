package dev.flowza.calltest;

import com.google.gson.JsonArray;
import dev.flowza.flow.FlowClient;
import dev.flowza.flow.cosmetics.ShopAccess;
import dev.flowza.flow.cosmetics.Wardrobe;
import dev.flowza.flow.phone.PhoneClient;
import dev.flowza.flow.phone.TestAccess;
import dev.flowza.flow.social.Board;
import dev.flowza.flow.social.EmoteScreen;
import dev.flowza.flow.social.Emotes;
import dev.flowza.flow.social.Quests;
import dev.flowza.flow.social.Spots;
import dev.flowza.flow.ui.FlowMenuScreen;
import dev.flowza.shared.Daily;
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
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/** Two friends in one world: pets, emotes, pings, presents, trades, quests, news and the owner's controls. */
final class SocialTest {
	private record Step(String name, BooleanSupplier ready, Runnable action, int settle) {
	}

	private static final int PORT = 25598;
	private static final boolean HOST = "a".equals(System.getProperty("flow.testRole"));
	private static final List<Step> STEPS = new ArrayList<>();
	private static int wait = 20;
	private static int stuck;
	private static int coins;

	private static Minecraft mc() {
		return Minecraft.getInstance();
	}

	private static PhoneClient phone() {
		return FlowClient.phone();
	}

	private static void step(String name, BooleanSupplier ready, Runnable action, int settle) {
		STEPS.add(new Step(name, ready, action, settle));
	}

	private static void then(String name, Runnable action, int settle) {
		step(name, () -> true, action, settle);
	}

	private static void check(String what, boolean right) {
		System.out.println("CALLTEST " + what + " right=" + right);
	}

	private static void shot(String name) {
		then("shot " + name, () -> Screenshot.grab(mc().gameDirectory, "social-" + name + ".png", mc().gameRenderer.mainRenderTarget(), 1, m -> { }), 3);
	}

	private static void run(String command) {
		MinecraftServer server = mc().getSingleplayerServer();
		server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command));
	}

	private static AbstractClientPlayer other() {
		return mc().level == null ? null : mc().level.players().stream().filter(p -> p != mc().player).findFirst().orElse(null);
	}

	private static UUID offline(String name) {
		return UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(java.nio.charset.StandardCharsets.UTF_8));
	}

	private static boolean listening() {
		try (java.net.Socket s = new java.net.Socket()) {
			s.connect(new java.net.InetSocketAddress("127.0.0.1", PORT), 50);
			return true;
		} catch (java.io.IOException e) {
			return false;
		}
	}

	private static JsonArray list(String id) {
		JsonArray a = new JsonArray();
		a.add(id);
		return a;
	}

	private static void page(String name) {
		then("menu " + name, () -> mc().gui.setScreen(FlowMenuScreen.at(null, name)), 14);
		shot("menu-" + name.toLowerCase());
	}

	static void start() {
		step("online", () -> mc().gui.screen() instanceof TitleScreen && mc().gui.overlay() == null && TestAccess.online(phone()), () -> { }, 10);
		if (HOST) {
			step("gifts from the owner", ShopAccess::canPublish, () -> {
				for (String id : new String[] {"fox-pet", "sunglasses", "dragon-wings", "santa-hat"}) {
					phone().send("admin.give", "uuid", phone0(), "id", id);
				}
				for (String id : new String[] {"dragon-pet", "top-hat", "aurora-cape"}) {
					phone().send("admin.give", "uuid", offline("FlowTestB"), "id", id);
				}
			}, 10);
			step("got them", () -> ShopAccess.owns("santa-hat"), () -> {
				ShopAccess.wear("fox-pet");
				ShopAccess.wear("santa-hat");
				mc().createWorldOpenFlows().createFreshLevel("social-" + System.currentTimeMillis(), MinecraftServer.DEMO_SETTINGS,
					WorldOptions.DEMO_OPTIONS, WorldPresets::createNormalWorldDimensions, mc().gui.screen());
			}, 10);
			step("in world", () -> mc().player != null && mc().gui.screen() == null, () -> {
				run("fill -7 150 -7 7 150 12 minecraft:smooth_quartz");
				run("time set 2000");
				run("gamemode creative @a");
				mc().getSingleplayerServer().setUsesAuthentication(false);
				mc().getSingleplayerServer().publishServer(MinecraftServer.MultiplayerScope.values()[MinecraftServer.MultiplayerScope.values().length - 1], PORT);
			}, 10);
		} else {
			step("got them", () -> ShopAccess.owns("aurora-cape"), () -> {
				ShopAccess.wear("dragon-pet");
				ShopAccess.wear("aurora-cape");
				coins = Wardrobe.coins();
				phone().send("admin.coins", "uuid", mc().getUser().getProfileId(), "amount", 5000);
			}, 10);
			then("not the owner", () -> check("only the owner gives coins", Wardrobe.coins() == coins && !ShopAccess.canPublish()), 1);
			step("join", SocialTest::listening, () -> ConnectScreen.startConnecting(new TitleScreen(), mc(), ServerAddress.parseString("127.0.0.1:" + PORT),
				new ServerData("test", "127.0.0.1:" + PORT, ServerData.Type.OTHER), false, null), 10);
		}
		step("both here", () -> mc().player != null && mc().gui.screen() == null && other() != null, () -> {
			if (HOST) {
				run("gamemode creative @a");
				run("tp FlowTestA 0 151 0 0 5");
				run("tp FlowTestB 0 151 4 180 5");
			} else {
				TestAccess.addFriend(phone(), "FlowTestA");
			}
		}, 20);
		if (HOST) {
			step("asked", () -> TestAccess.requests(phone()) == 1, () -> TestAccess.acceptFriends(phone()), 5);
		}
		step("friend is here too", () -> phone().friends().stream().anyMatch(PhoneClient.Friend::here), () -> check("same world found", true), 5);
		step("sees the pet", () -> other() != null && ShopAccess.seenOn(other().getUUID()).contains(HOST ? "dragon-pet" : "fox-pet"), () -> { }, HOST ? 80 : 30);
		shot("pets");
		// Each takes a turn dancing while the other watches.
		then("emote", () -> {
			if (HOST) {
				Emotes.play(Emotes.Emote.FLOSS);
			}
		}, 8);
		step("emote seen", () -> Emotes.now(HOST ? mc().player : other()) != null, () -> check("dance seen", true), 12);
		shot("dance");
		then("sit", () -> {
			if (!HOST) {
				Emotes.play(Emotes.Emote.SIT);
			}
		}, 30);
		shot("sit");
		step("walk off", () -> Emotes.now(HOST ? other() : mc().player) != null, () -> {
			if (HOST) {
				run("tp FlowTestA 1 151 0 0 5");
				run("tp FlowTestB 1 151 4 180 5");
			}
		}, 30);
		step("emotes over", () -> Emotes.now(mc().player) == null && mc().options.getCameraType() == CameraType.FIRST_PERSON, () -> check("emotes end by walking", true), 1);
		then("wheel", () -> {
			if (HOST) {
				ShopAccess.wear("dragon-wings");
			}
			mc().gui.setScreen(new EmoteScreen());
			LookTest.point(mc().gui.screen().width * 0.7, mc().gui.screen().height * 0.32);
		}, 14);
		// A few moments of the jump, to see that nothing is cut off.
		for (int i = 0; i < 4; i++) {
			shot("wheel" + i);
			then("wheel on", () -> { }, 1);
		}
		then("wheel away", () -> {
			mc().gui.setScreen(null);
			mc().player.setXRot(40);
		}, 5);
		then("point", () -> {
			if (HOST) {
				mc().player.setXRot(40);
				Spots.point(mc());
			}
		}, 10);
		then("pointed", () -> check("marker seen", Spots.shown() == 1), 1);
		shot("ping");
		if (HOST) {
			then("present", () -> phone().send("gift", "uuid", offline("FlowTestB"), "id", "sunglasses"), 20);
			then("present left", () -> check("present is gone here", !ShopAccess.owns("sunglasses")), 1);
			step("trade offered", () -> phone().trades().size() == 1, () -> mc().gui.setScreen(FlowMenuScreen.at(null, "Friends")), 14);
			shot("trade");
			then("trade", () -> phone().send("trade.answer", "id", phone().trades().getFirst().id(), "yes", true), 20);
			then("traded", () -> check("trade done", ShopAccess.owns("top-hat") && !ShopAccess.owns("dragon-wings") && phone().trades().isEmpty()), 1);
			then("news", () -> {
				phone().send("admin.news", "title", "Welcome to Flow", "text", "Pets, emotes and trading are here. Finish your daily quests to earn coins for the shop.");
				phone().send("admin.say", "text", "Server party at spawn in five minutes!");
			}, 10);
		} else {
			step("present came", () -> ShopAccess.owns("sunglasses"), () -> {
				check("present arrived", true);
				JsonArray give = list("top-hat");
				phone().send("trade.offer", "uuid", offline("FlowTestA"), "give", give, "want", list("dragon-wings"));
			}, 5);
			step("traded", () -> ShopAccess.owns("dragon-wings"), () -> check("trade done", !ShopAccess.owns("top-hat")), 1);
		}
		step("news came", () -> Board.news().size() == 1 && !phone().announcement().isEmpty(), () -> {
			check("news and message arrived", true);
			mc().gui.setScreen(null);
		}, 5);
		shot("message");
		then("quests", () -> {
			coins = Wardrobe.coins();
			List<Daily.Quest> today = Quests.today();
			today.subList(0, 2).forEach(q -> Quests.best(q.id(), q.goal()));
			Quests.claim(today.getFirst());
			Quests.claim(today.getFirst());
			// Claiming twice or lying about it must not pay twice.
			phone().send("quest", "id", today.getFirst().id());
		}, 15);
		then("quest paid once", () -> check("quest paid " + (Wardrobe.coins() - coins), Wardrobe.coins() - coins == Quests.today().getFirst().reward()), 1);
		page("Today");
		page("Friends");
		if (HOST) {
			page("Admin");
			then("players", () -> adminTab(1), 14);
			then("find", () -> {
				check("not listening before a click", !Typing.listening());
				Typing.clickBox();
			}, 5);
			then("type", () -> {
				check("the box listens", Typing.listening());
				Typing.type("FlowTestB");
			}, 30);
			then("typed", () -> check("typed " + Typing.typed(), Typing.typed().equals("FlowTestB")), 1);
			then("enter", () -> mc().gui.screen().keyPressed(new net.minecraft.client.input.KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_RETURN, 0, 0)), 15);
			then("found", () -> check("found only that player", phone().players().getAsJsonArray("players").size() == 1
				&& phone().players().getAsJsonArray("players").get(0).getAsJsonObject().get("name").getAsString().equals("FlowTestB")), 1);
			shot("find");
			then("phone", () -> mc().gui.setScreen(new dev.flowza.flow.phone.PhoneScreen(null)), 5);
			then("phone box", () -> {
				check("listening ends with the menu", !Typing.listening());
				Typing.flag("writing");
			}, 5);
			then("shop", () -> {
				check("the phone listens", Typing.listening());
				mc().gui.setScreen(new dev.flowza.flow.cosmetics.ShopScreen(null));
			}, 5);
			then("shop box", () -> Typing.flag("naming"), 5);
			then("shop box", () -> check("the shop listens", Typing.listening()), 1);
			page("Admin");
			for (int tab = 1; tab < 4; tab++) {
				int index = tab;
				then("admin tab", () -> adminTab(index), 14);
				shot("admin-" + tab);
			}
		}
		then("pass", () -> System.out.println("CALLTEST PASS"), HOST ? 60 : 5);
		then("quit", () -> mc().stop(), 200);
		ClientTickEvents.END_CLIENT_TICK.register(mc -> tick());
	}

	private static UUID phone0() {
		return mc().getUser().getProfileId();
	}

	private static void adminTab(int index) {
		try {
			var pages = FlowMenuScreen.class.getDeclaredField("pages");
			pages.setAccessible(true);
			Object admin = ((List<?>) pages.get(mc().gui.screen())).getLast();
			var tab = admin.getClass().getDeclaredField("tab");
			tab.setAccessible(true);
			tab.setInt(admin, index);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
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
		} else if (++stuck > 20 * 40) {
			System.out.println("CALLTEST FAIL waiting for " + step.name + " on " + mc().gui.screen());
			mc().stop();
			STEPS.clear();
		}
	}
}

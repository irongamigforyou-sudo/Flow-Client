package dev.flowza.flow;

import dev.flowza.flow.cosmetics.Catalog;
import dev.flowza.flow.cosmetics.CosmeticLayer;
import dev.flowza.flow.cosmetics.Pets;
import dev.flowza.flow.cosmetics.ShopScreen;
import dev.flowza.flow.cosmetics.Wardrobe;
import dev.flowza.flow.hud.FlowHud;
import dev.flowza.flow.phone.Camera;
import dev.flowza.flow.phone.PhoneClient;
import dev.flowza.flow.phone.PhoneScreen;
import dev.flowza.flow.ui.FlowMenuScreen;
import dev.flowza.flow.ui.Boost;
import dev.flowza.flow.rec.Recorder;
import dev.flowza.flow.social.Board;
import dev.flowza.flow.social.Quests;
import dev.flowza.flow.social.Social;
import dev.flowza.flow.world.World;
import com.mojang.blaze3d.platform.InputConstants;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class FlowClient implements ClientModInitializer {
	public static final Logger LOG = LoggerFactory.getLogger("Flow Client");
	public static final FlowConfig CONFIG = FlowConfig.load();

	private static final Camera CAMERA = new Camera();
	private static PhoneClient phone;

	public static KeyMapping phoneKey;
	public static KeyMapping menuKey;
	public static KeyMapping answerKey;
	public static KeyMapping muteKey;
	public static KeyMapping flipKey;
	public static KeyMapping shopKey;
	public static KeyMapping zoomKey;
	public static KeyMapping freelookKey;
	public static KeyMapping brightKey;
	public static KeyMapping waypointKey;
	public static KeyMapping mapKey;
	public static KeyMapping emoteKey;
	public static KeyMapping pointKey;
	public static KeyMapping recorderKey;
	public static KeyMapping clipKey;
	public static KeyMapping recordKey;
	public static KeyMapping markKey;
	public static KeyMapping pauseKey;

	public static Camera camera() {
		return CAMERA;
	}

	public static PhoneClient phone() {
		return phone;
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath("flow", path);
	}

	@Override
	public void onInitializeClient() {
		KeyMapping.Category category = KeyMapping.Category.register(id("flow"));
		phoneKey = key("phone", InputConstants.KEY_J, category);
		menuKey = key("menu", InputConstants.KEY_RSHIFT, category);
		answerKey = key("answer", InputConstants.KEY_Y, category);
		muteKey = key("mute", InputConstants.KEY_M, category);
		flipKey = key("flip", InputConstants.KEY_N, category);
		shopKey = key("shop", InputConstants.KEY_K, category);
		zoomKey = key("zoom", InputConstants.KEY_C, category);
		freelookKey = key("freelook", InputConstants.KEY_LALT, category);
		brightKey = key("fullbright", InputConstants.KEY_H, category);
		waypointKey = key("waypoint", InputConstants.KEY_B, category);
		mapKey = key("map", InputConstants.KEY_U, category);
		emoteKey = key("emote", InputConstants.KEY_R, category);
		pointKey = key("point", InputConstants.KEY_Z, category);
		recorderKey = key("recorder", InputConstants.KEY_F7, category);
		clipKey = key("clip", InputConstants.KEY_F8, category);
		recordKey = key("record", InputConstants.KEY_F9, category);
		markKey = key("mark", InputConstants.KEY_F10, category);
		pauseKey = key("pause", InputConstants.UNKNOWN.getValue(), category);

		Catalog.load();
		Board.load();
		Wardrobe.load();
		Quests.setup();
		Recorder.setup();
		LevelRenderEvents.COLLECT_SUBMITS.register(Pets::render);
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (renderer instanceof AvatarRenderer<?> avatar) {
				helper.register(new CosmeticLayer(avatar));
			}
		});

		FlowHud.setup();
		HudElementRegistry.replaceElement(VanillaHudElements.MOB_EFFECTS, vanilla -> (graphics, delta) -> {
			// Flow's own potion list takes over when it is switched on.
			if (!CONFIG.hud.get("potions").on) {
				vanilla.extractRenderState(graphics, delta);
			}
		});
		HudElementRegistry.addLast(id("hud"), (graphics, delta) -> FlowHud.draw(graphics));

		ClientLifecycleEvents.CLIENT_STARTED.register(mc -> {
			phone = new PhoneClient(mc);
			phone.connect();
			remember(mc);
		});
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> {
			Recorder.close();
			phone.close();
			CONFIG.save();
		});
		ClientTickEvents.END_CLIENT_TICK.register(FlowClient::tick);
	}

	/** Leaves the player's name for the launcher, which can't know it when another launcher did the signing in. */
	private static void remember(Minecraft mc) {
		if (FabricLoader.getInstance().isDevelopmentEnvironment() && System.getProperty("flow.home") == null) {
			return;
		}
		JsonObject player = new JsonObject();
		player.addProperty("name", mc.getUser().getName());
		player.addProperty("uuid", mc.getUser().getProfileId().toString());
		try {
			Files.createDirectories(Catalog.HOME);
			Files.writeString(Catalog.HOME.resolve("player.json"), player.toString());
		} catch (IOException e) {
			LOG.warn("Could not note who is playing", e);
		}
	}

	private static KeyMapping key(String name, int code, KeyMapping.Category category) {
		return KeyMappingHelper.registerKeyMapping(new KeyMapping("key.flow." + name, code, category));
	}

	private static void tick(Minecraft mc) {
		if (phone == null) {
			return;
		}
		while (phoneKey.consumeClick()) {
			mc.gui.setScreen(new PhoneScreen(null));
		}
		while (menuKey.consumeClick()) {
			mc.gui.setScreen(new FlowMenuScreen(null));
		}
		while (recorderKey.consumeClick()) {
			mc.gui.setScreen(FlowMenuScreen.at(null, "Record"));
		}
		while (shopKey.consumeClick()) {
			mc.gui.setScreen(new ShopScreen(null));
		}
		while (answerKey.consumeClick()) {
			if (phone.incoming() != null) {
				phone.accept();
				mc.gui.setScreen(new PhoneScreen(null));
			}
		}
		while (muteKey.consumeClick()) {
			phone.toggleMute();
		}
		while (flipKey.consumeClick()) {
			phone.flipCamera();
		}
		phone.tick();
		World.tick(mc);
		Social.tick(mc);
		Boost.tick(mc);
		Recorder.tick(mc);
		Wardrobe.tick(mc);
	}
}
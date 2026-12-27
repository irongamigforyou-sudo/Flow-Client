package dev.flowza.flow.ui;

import dev.flowza.flow.FlowClient;

/** The launcher's themes in the same order: the same accents, on the plain dark gray that game menus are easiest to read on. */
public record Theme(String name, int deep, int panel, int key, int accent, int second, int text, int muted) {
	public static final Theme[] ALL = {
		new Theme("Tide", 0xFF10141E, 0xFF191F2E, 0xFF364059, 0xFF2A7BFF, 0xFFFFC94A, 0xFFFFFFFF, 0xFFA5ABB8),
		new Theme("Cherry", 0xFF140F13, 0xFF1D171B, 0xFF40343C, 0xFFF0508F, 0xFFFFD76E, 0xFFFFFFFF, 0xFFB8A8B1),
		new Theme("Ember", 0xFF14100E, 0xFF1D1815, 0xFF413731, 0xFFF26A1E, 0xFFFFD056, 0xFFFFFFFF, 0xFFB8ABA3),
		new Theme("Moss", 0xFF0E1311, 0xFF161C19, 0xFF323E38, 0xFF22A765, 0xFFFFD056, 0xFFFFFFFF, 0xFFA3B3AB),
		new Theme("Frost", 0xFFD3D7DF, 0xFFF3F4F7, 0xFFC4CAD6, 0xFF2F6BF0, 0xFFA86800, 0xFF17202E, 0xFF55607A),
	};
	private static Theme made;
	private static int madeFrom = -1;
	private static int madeAccent;

	public static Theme get() {
		int index = Math.floorMod(FlowClient.CONFIG.theme, ALL.length);
		int custom = FlowClient.CONFIG.customAccent;
		if (made == null || madeFrom != index || madeAccent != custom) {
			Theme t = ALL[index];
			made = custom == 0 ? t : new Theme(t.name, t.deep, t.panel, t.key, custom | 0xFF000000, t.second, t.text, t.muted);
			madeFrom = index;
			madeAccent = custom;
		}
		return made;
	}

	/** Ink that stays readable on a solid color. */
	public static int on(int color) {
		int r = color >> 16 & 255;
		int g = color >> 8 & 255;
		int b = color & 255;
		return r * 299 + g * 587 + b * 114 > 158_000 ? 0xFF11161F : 0xFFFFFFFF;
	}

	public int onAccent() {
		return on(accent);
	}

	/** What switched on and off look like. */
	public static final int ON = 0xFF2C9A57;
	public static final int OFF = 0xFFB03048;
	/** One step up from a panel, for the cards on it. */
	public int raised() {
		return Draw.mix(panel, key, 0.42f);
	}

	public int backWave() {
		return Draw.mix(panel, accent, 0.11f);
	}

	public int frontWave() {
		return Draw.mix(panel, accent, 0.2f);
	}
}

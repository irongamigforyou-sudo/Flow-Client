/** Pets stand on y 0 and look toward -z. */
final class Pets {
	private static final String BOTH = Cosmetics.LEFT_RIGHT;
	private static final int DARK = 0x1C1D23;

	private Pets() {
	}

	private static Boxes b() {
		return new Boxes();
	}

	private static void pet(String id, String name, int tier, boolean fly, String... parts) throws Exception {
		Cosmetics.add(id, name, "pet", tier, (fly ? "\"fly\":true," : "") + Cosmetics.finish("\"parts\":[" + String.join(",", parts) + "]", "pet"));
	}

	/** Two pairs of legs that swing in turn, with toes on the paws. */
	private static String[] legs(double x0, double x1, double front, double back, double deep, double high, int color, int foot) {
		String[] both = new String[2];
		for (int i = 0; i < 2; i++) {
			double z = i == 0 ? front : back;
			Boxes b = b().box(x0, 0.8, z, x1, high, z + deep, color);
			if (i == 1) {
				b.box(x0 - 0.15, 1.7, z - 0.25, x1 + 0.2, high + 0.4, z + deep + 0.15, color);
			}
			b.box(x0 - 0.08, 0, z - 0.3, x1 + 0.08, 0.85, z + deep + 0.05, foot);
			double wide = (x1 - x0 + 0.16) / 3;
			for (int k = 0; k < 3; k++) {
				b.box(x0 - 0.08 + wide * k + 0.04, 0, z - 0.5, x0 - 0.08 + wide * (k + 1) - 0.04, 0.55, z - 0.3, foot);
			}
			both[i] = b.part("\"mirror\":true,\"move\":\"step\",\"angle\":" + (i == 0 ? 32 : -32) + ",\"pivot\":" + Cosmetics.v((x0 + x1) / 2, high, z + deep / 2));
		}
		return both;
	}

	private static String tail(Boxes b, double y, double z, double angle, double speed) {
		return b.part("\"move\":\"wag\",\"angle\":" + Cosmetics.n(angle) + ",\"speed\":" + Cosmetics.n(speed) + ",\"pivot\":" + Cosmetics.v(0, y, z));
	}

	/** Big shiny eyes: an outline, a colored part, a dark middle and two lights. */
	private static Boxes eyes(Boxes b, double x, double y, double z, double size, int color) {
		String was = Cosmetics.mat;
		b.as("smooth");
		double tall = size * 1.25;
		for (int s = -1; s < 2; s += 2) {
			double left = s < 0 ? -x - size : x;
			b.box(left, y, z - 0.12, left + size, y + tall, z + 0.1, DARK);
			b.box(left + size * 0.12, y + tall * 0.08, z - 0.16, left + size * 0.88, y + tall * 0.42, z, color);
			b.glow().box(left + size * 0.5, y + tall * 0.58, z - 0.2, left + size * 0.86, y + tall * 0.9, z, 0xFFFFFF);
			b.box(left + size * 0.16, y + tall * 0.2, z - 0.2, left + size * 0.36, y + tall * 0.36, z, 0xEAF4FF).dull();
		}
		return b.as(was);
	}

	/** A pointed ear out of steps, light inside. */
	private static Boxes ear(Boxes b, double x, double y, double z, double half, double high, int color, int inside, int tip) {
		int n = 6;
		for (int i = 0; i < n; i++) {
			double h = half * Math.pow(1 - i / (double) n, 0.8);
			double y0 = y + high * i / n;
			double y1 = y + high * (i + 1) / n;
			b.box(x - h, y0, z - 0.4, x + h, y1, z + 0.4, i > 3 ? tip : color);
			if (i < 4) {
				b.box(x - h * 0.55, y0, z - 0.55, x + h * 0.55, y1, z - 0.35, inside);
			}
		}
		return b;
	}

	static void all() throws Exception {
		Cosmetics.mat = "fur";
		int ginger = 0xF0923A;
		int cream = 0xFFF3E2;
		Shade.Paint tabby = (x, y, z, c) -> z > -2.4 ? y > 4 && Shade.floorMod(z + Math.abs(x) * 0.25, 1.7) < 0.6 ? 0xC96F22 : y < 3.3 && Math.abs(x) < 1.6 ? cream : c
			: y > 7.7 && Math.min(Math.abs(x), Math.abs(Math.abs(x) - 1)) < 0.2 ? 0xC96F22 : Math.abs(x) > 2.1 && Shade.floorMod(y, 1) < 0.35 && y < 7.6 ? 0xC96F22 : y < 5.6 ? cream : c;
		String[] l = legs(0.7, 2, -2.9, 2, 1.4, 3, ginger, cream);
		Boxes cat = b().ink(tabby).puff(-2.2, 2.6, -3, 2.2, 6.1, 3.7, 0.35, ginger).puff(-2.8, 4.6, -6.5, 2.8, 9.1, -2.3, 0.4, 0xF39C48).ink(null)
			.puff(-1.25, 5, -7, 0, 6.35, -6.2, 0.15, cream).puff(0, 5, -7, 1.25, 6.35, -6.2, 0.15, cream).box(-0.6, 4.75, -6.7, 0.6, 5.1, -6.2, cream).as("smooth").box(-0.4, 6.15, -7.1, 0.4, 6.6, -6.4, 0xE8768A);
		for (int s = -1; s < 2; s += 2) {
			for (int i = 0; i < 2; i++) {
				cat.turn(0, s * 18, s * (i * 14 - 4), s * 1.2, 5.7, -6.7).box(s < 0 ? -3.6 : 1.2, 5.55 + i * 0.4, -6.75, s < 0 ? -1.2 : 3.6, 5.63 + i * 0.4, -6.67, 0xFFFFFF);
			}
		}
		cat.plain().as("leather").box(-2.35, 4.35, -3.3, 2.35, 4.85, -2.2, 0x3E8FE0).as("metal").box(-0.45, 3.75, -3.7, 0.45, 4.6, -3.2, 0xF5C22E);
		Cosmetics.mat = "fur";
		pet("cat-pet", "Ginger cat", 1, false, eyes(cat, 0.95, 6.5, -6.5, 1.05, 0x52B788).part(""), ear(b(), 1.75, 8.9, -4.4, 1, 2.1, ginger, 0xF7A8BE, 0xC96F22).part(BOTH), l[0], l[1],
			tail(b().turn(-32, 0, 0, 0, 5, 3.4).puff(-0.6, 4.4, 3, 0.6, 5.6, 5.4, 0.15, ginger).puff(-0.62, 4.38, 5.2, 0.62, 5.62, 7.2, 0.15, 0xC96F22).plain().puff(-0.6, 6.6, 5.9, 0.6, 9, 7.1, 0.15, ginger).puff(-0.62, 8.8, 6, 0.62, 10, 7.25, 0.15, 0xC96F22).puff(-0.65, 9.8, 6.2, 0.65, 11.4, 7.5, 0.2, cream), 5, 3.4, 18, 0.5));

		int gold = 0xD9A566;
		int brown = 0x8A5A33;
		l = legs(0.8, 2.2, -2.9, 2.2, 1.5, 3, gold, cream);
		Shade.Paint patch = (x, y, z, c) -> Math.hypot(x - 0.6, (z - 0.9) * 0.8) < 1.9 && y > 4.4 ? brown : y < 3.4 ? cream : c;
		Shade.Paint blaze = (x, y, z, c) -> z < -6 && Math.abs(x) < 0.55 + Math.max(0, 7.4 - y) * 0.5 ? cream : Math.hypot(x - 1.6, y - 8) < 1.25 && z < -6 ? brown : c;
		Boxes dog = b().ink(patch).puff(-2.5, 2.6, -3.2, 2.5, 6.7, 3.9, 0.35, gold).ink(blaze).puff(-2.9, 5.2, -6.7, 2.9, 9.9, -2.6, 0.45, 0xDFAE72).ink(null)
			.puff(-1.55, 5.3, -8.3, 1.55, 7.3, -6.4, 0.25, cream).as("smooth").puff(-0.75, 6.6, -8.65, 0.75, 7.5, -8, 0.12, DARK).box(-0.4, 7.2, -8.68, 0.1, 7.36, -8.5, 0x6B6F7A).box(-0.08, 5.6, -8.36, 0.08, 6.6, -8.2, 0xB98B6B)
			.box(-0.5, 4.6, -8, 0.5, 5.6, -7.3, 0xF0708A).box(-0.06, 4.7, -8.05, 0.06, 5.5, -7.9, 0xC94E6A).as("leather").box(-2.65, 4.75, -3.6, 2.65, 5.45, -2.4, 0x3F7BFF).as("metal").box(-0.5, 3.9, -3.95, 0.5, 4.95, -3.5, 0xF2C14E);
		Cosmetics.mat = "fur";
		pet("puppy-pet", "Puppy", 0, false, eyes(dog, 1.1, 7.4, -6.7, 1, 0x7A4A28).part(""),
			b().turn(0, 0, 12, 2.8, 9.4, -4).puff(2.6, 6.9, -5.5, 3.5, 9.8, -3.2, 0.2, brown).puff(2.7, 5.5, -5.7, 3.6, 7.6, -3, 0.25, 0x7A4D2A).part(BOTH), l[0], l[1],
			tail(b().turn(-40, 0, 0, 0, 6, 3.6).puff(-0.7, 5.3, 3.4, 0.7, 6.7, 6, 0.2, gold).puff(-0.5, 5.5, 5.8, 0.5, 6.6, 7.6, 0.15, cream), 6, 3.6, 34, 2.4));

		int fox = 0xE5682A;
		int white = 0xFFF3E8;
		int sock = 0x33241F;
		l = legs(0.7, 1.9, -2.9, 1.9, 1.3, 3, sock, 0x261A16);
		Shade.Paint coat = (x, y, z, c) -> z < -2.7 && z < -5 ? y < 6.3 && Math.abs(x) > 0.9 || y < 5.5 ? white : c : y < 3.7 ? white : c;
		Boxes red = b().ink(coat).puff(-2.2, 2.7, -3, 2.2, 6.1, 3.4, 0.35, fox).puff(-2.9, 4.7, -6.4, 2.9, 9, -2.6, 0.4, 0xEB7433).ink(null).puff(-1.5, 2.9, -3.5, 1.5, 5, -2.6, 0.2, white)
			.box(-3.3, 5, -5.8, -2.8, 6.6, -4, white).box(2.8, 5, -5.8, 3.3, 6.6, -4, white).puff(-1.05, 4.75, -7.6, 1.05, 6.1, -6.2, 0.15, white).puff(-0.75, 4.85, -8.5, 0.75, 5.8, -7.4, 0.12, white).box(-0.6, 5.7, -8.2, 0.6, 6.15, -6.3, 0xEB7433)
			.as("smooth").puff(-0.5, 5.5, -8.8, 0.5, 6.15, -8.2, 0.1, DARK);
		Cosmetics.mat = "fur";
		pet("fox-pet", "Fox", 1, false, eyes(red, 1.15, 6.5, -6.4, 0.95, 0xE0932B).part(""), ear(b(), 1.95, 8.8, -4.4, 1.1, 2.7, 0xEB7433, white, sock).part(BOTH), l[0], l[1],
			tail(b().turn(20, 0, 0, 0, 5, 3.2).puff(-0.8, 4.3, 3.2, 0.8, 5.9, 4.6, 0.2, fox).puff(-1.4, 3.8, 4.3, 1.4, 6.5, 8, 0.4, fox).puff(-1.1, 4.1, 7.8, 1.1, 6.2, 9.6, 0.35, white).puff(-0.6, 4.6, 9.4, 0.6, 5.7, 10.5, 0.2, white), 5, 3.2, 22, 0.8));

		int black = 0x26272C;
		int milk = 0xF6F4EF;
		l = legs(0.9, 2.6, -2.8, 2, 1.8, 3, black, 0x1C1D21);
		Boxes panda = b().ink((x, y, z, c) -> z < -0.9 + Math.sin(y) * 0.2 ? black : c).puff(-3.1, 2.4, -3.1, 3.1, 7.6, 4.1, 0.5, milk).ink(null).puff(-3.4, 5.1, -7.1, 3.4, 10.4, -2.7, 0.55, 0xFAF8F4)
			.puff(-1.35, 5.5, -7.8, 1.35, 7.2, -6.8, 0.25, 0xFFFFFF).as("smooth").puff(-0.65, 6.65, -8.1, 0.65, 7.4, -7.6, 0.12, black).box(-0.07, 5.9, -7.87, 0.07, 6.7, -7.7, 0x8D8A86).as("fur");
		for (int s = -1; s < 2; s += 2) {
			panda.turn(0, 0, s * 24, s * 1.8, 8, -7).puff(s * 1.8 - 0.95, 6.9, -7.25, s * 1.8 + 0.95, 9.1, -6.8, 0.2, black);
		}
		// A stalk of bamboo to chew on.
		panda.plain().turn(0, 0, 14, 0, 5.8, -8).as("smooth").box(-3.4, 5.55, -8.25, 0.8, 5.95, -7.85, 0x6FB64A).box(-2.1, 5.5, -8.3, -1.95, 6, -7.8, 0x4C8A33).box(-0.7, 5.5, -8.3, -0.55, 6, -7.8, 0x4C8A33).box(-3.9, 5.9, -8.15, -2.7, 6.3, -7.95, 0x8FD163).box(-3.8, 5.1, -8.15, -2.9, 5.6, -7.95, 0x8FD163);
		Cosmetics.mat = "fur";
		pet("panda-pet", "Panda", 2, false, eyes(panda.plain(), 1.3, 7.5, -7.27, 0.9, 0x6A4A34).part(""), b().puff(1.7, 9.7, -5.6, 3.7, 11.8, -4.3, 0.35, black).box(2.2, 10.1, -5.75, 3.2, 11.2, -5.5, 0x44464F).part(BOTH), l[0], l[1], b().puff(-0.95, 5.2, 3.9, 0.95, 7, 5.2, 0.3, milk).part(""));

		String step = "\"mirror\":true,\"move\":\"step\",\"angle\":32,\"pivot\":[1.2,2,0]";
		int slate = 0x2B3348;
		Boxes bird = b().puff(-2.7, 1, -2.3, 2.7, 7.6, 2.5, 0.5, slate).puff(-2.1, 1.2, -2.7, 2.1, 6.9, -1.8, 0.3, 0xFFFFFF).puff(-0.6, 1.1, 2.3, 0.6, 2.2, 3.4, 0.1, slate).puff(-2.4, 7.4, -2.2, 2.4, 11.2, 2.1, 0.5, slate)
			.puff(-1.9, 7.7, -2.45, 0, 10, -1.9, 0.15, 0xFFFFFF).puff(0, 7.7, -2.45, 1.9, 10, -1.9, 0.15, 0xFFFFFF).as("smooth").puff(-0.75, 8.2, -3.5, 0.75, 8.75, -2.2, 0.1, 0xF5A02E).box(-0.6, 7.95, -3.2, 0.6, 8.25, -2.2, 0xD98217).box(-2, 8, -2.52, -1.4, 8.4, -2.4, 0xFFB9C4).box(1.4, 8, -2.52, 2, 8.4, -2.4, 0xFFB9C4)
			.as("knit").ink((x, y, z, c) -> Shade.floorMod(x + z, 2) < 0.6 ? 0xFFFFFF : c).puff(-2.95, 6.9, -2.7, 2.95, 7.9, 2.75, 0.2, 0xE5484D).box(1, 4.3, -3, 2.1, 7.1, -2.6, 0xE5484D).ink(null).box(1.05, 3.9, -2.95, 1.3, 4.3, -2.65, 0xFFFFFF).box(1.42, 3.9, -2.95, 1.68, 4.3, -2.65, 0xFFFFFF).box(1.8, 3.9, -2.95, 2.05, 4.3, -2.65, 0xFFFFFF);
		Cosmetics.mat = "fur";
		String wing = b().turn(0, 0, 12, 2.6, 7, 0).puff(2.6, 3.6, -1.4, 3.3, 7.1, 1.4, 0.2, slate).puff(2.65, 2.5, -1, 3.25, 4, 1, 0.2, 0x222A3D).part("\"mirror\":true,\"move\":\"flap\",\"angle\":8,\"pivot\":[2.6,5,0]");
		pet("penguin-pet", "Penguin", 1, false, eyes(bird, 0.65, 8.9, -2.45, 0.85, 0x3A6FA8).part(""), wing, webbed(0.4, 2, 0xF5A02E, 1.6, step));

		int yellow = 0xFFDC50;
		Boxes duck = b().puff(-2.3, 1.5, -2.6, 2.3, 4.9, 3, 0.5, 0xFFD84A).puff(-1.5, 3.5, 2.4, 1.5, 5.1, 4, 0.25, 0xF5C52E).puff(-0.9, 4.8, 3, 0.9, 5.9, 4.4, 0.2, 0xFFDC50).puff(-2, 4.4, -3.7, 2, 8.2, -0.2, 0.45, 0xFFE05E)
			.turn(-24, 0, 0, 0, 8, -2).box(-0.25, 7.9, -2.4, 0.25, 9.1, -1.7, 0xFFE05E).box(-0.2, 7.9, -1.6, 0.2, 8.8, -1.1, 0xFFE05E).plain().as("smooth").puff(-1.15, 5.35, -5.1, 1.15, 5.85, -3.4, 0.1, 0xF58A2E).box(-0.95, 5.1, -4.8, 0.95, 5.4, -3.4, 0xD9701C)
			.box(-0.5, 5.8, -4.6, -0.3, 5.88, -4.3, 0x9C4A12).box(0.3, 5.8, -4.6, 0.5, 5.88, -4.3, 0x9C4A12).box(-1.95, 5.6, -3.78, -1.4, 5.95, -3.6, 0xFFB08A).box(1.4, 5.6, -3.78, 1.95, 5.95, -3.6, 0xFFB08A);
		Cosmetics.mat = "fur";
		pet("duck-pet", "Duck", 0, false, eyes(duck, 0.95, 6.2, -3.7, 0.8, 0x3A5F8A).part(""), b().puff(2.1, 2.5, -1.5, 2.85, 4.6, 1.6, 0.2, 0xF5C52E).box(2.15, 2.9, 1.5, 2.8, 4.3, 2.2, 0xEBB520).box(2.15, 3.3, 2.1, 2.75, 4.2, 2.8, 0xF5C52E)
			.part("\"mirror\":true,\"move\":\"flap\",\"angle\":10,\"pivot\":[2.1,3.5,-1.4]"), webbed(0.4, 1.8, 0xF58A2E, 1.8, step));

		Cosmetics.mat = "smooth";
		int slime = 0x7BD66F;
		Boxes jelly = b().ink((x, y, z, c) -> {
			double r = Shade.noise(x * 0.8 + 3, y * 0.8, z * 0.8);
			return z < -3.2 && y > 1.2 && y < 4.4 && Math.abs(x) < 2.7 ? Cosmetics.ramp(y / 6, 0x5DBB55, 0x7BD66F, 0x9FEC90) : r > 0.78 ? 0xB4F2A6 : r > 0.74 ? 0x5DB852 : Cosmetics.ramp(y / 6, 0x5DBB55, 0x7BD66F, 0x9FEC90);
		}).puff(-3.3, 0.5, -3.3, 3.3, 5.7, 3.3, 0.45, slime).box(-2.4, 5.6, -2.4, 2.4, 6, 2.4, 0x9BEB8E).ink(null).as("smooth").box(-0.65, 1.7, -3.45, 0.65, 1.95, -3.2, 0x1F4A22).box(-0.9, 1.9, -3.45, -0.6, 2.2, -3.2, 0x1F4A22).box(0.6, 1.9, -3.45, 0.9, 2.2, -3.2, 0x1F4A22)
			.box(-2.5, 1.9, -3.42, -1.75, 2.3, -3.2, 0xF59AB0).box(1.75, 1.9, -3.42, 2.5, 2.3, -3.2, 0xF59AB0).glow().box(-2.6, 4.4, -3.42, -1.7, 5, -3.2, 0xEFFFE9).box(-2.6, 3.9, -3.42, -2.25, 4.4, -3.2, 0xEFFFE9).dull();
		// A little leaf on top.
		jelly.box(-0.12, 6, -0.12, 0.12, 7, 0.12, 0x4C8A33).turn(0, 0, 24, 0, 7, 0).box(0, 6.9, -0.5, 1.7, 7.05, 0.5, 0x8FD163).box(0.3, 6.88, -0.7, 1.3, 7.03, 0.7, 0x8FD163).plain();
		pet("slime-pet", "Slime", 0, false, b().round(3.6, 0, 0.35, 4, 0x4FA34B).round(3, 0.35, 0.6, 4, 0x5DB852).part(""), eyes(jelly, 0.95, 2.7, -3.3, 1.15, 0x2E7D32).part("\"move\":\"bob\",\"angle\":0.5,\"speed\":2"));

		Cosmetics.mat = "fur";
		Shade.Paint stripes = (x, y, z, c) -> z > -0.9 && z < 0.4 || z > 1.4 && z < 2.5 ? 0x2B241C : c;
		Boxes bee = b().ink(stripes).puff(-2.1, 0, -2.7, 2.1, 4, 3.1, 0.5, 0xF9C83A).puff(-1.4, 0.6, 2.9, 1.4, 3.3, 3.7, 0.3, 0xF9C83A).ink(null).puff(-1.9, 2.2, -1.7, 1.9, 4.25, -0.9, 0.2, 0xFFE59A).as("smooth").box(-0.25, 1.5, 3.6, 0.25, 2, 4.2, 0x2B241C).box(-0.12, 1.62, 4.1, 0.12, 1.88, 4.7, 0x2B241C)
			.box(-0.45, 0.9, -2.85, 0.45, 1.1, -2.6, 0x5E3A1A).box(-1.85, 1.1, -2.8, -1.25, 1.5, -2.6, 0xFF9E80).box(1.25, 1.1, -2.8, 1.85, 1.5, -2.6, 0xFF9E80);
		for (int s = -1; s < 2; s += 2) {
			bee.turn(-30, 0, s * -14, s * 0.9, 3.8, -2.3).box(s * 0.9 - 0.12, 3.7, -2.45, s * 0.9 + 0.12, 5.3, -2.2, 0x2B241C).ball(s * 0.9, 5.45, -2.32, 0.34, 3, 0x2B241C);
			for (int i = 0; i < 3; i++) {
				bee.plain().box(s * 1.1 - 0.15, -0.6, -1.7 + i * 1.3, s * 1.1 + 0.15, 0.1, -1.4 + i * 1.3, 0x2B241C);
			}
		}
		Shade.Paint veins = (x, y, z, c) -> Math.min(Math.abs(z - 0.2 - (Math.abs(x) - 0.4) * 0.2), Math.abs(z + 0.5 + (Math.abs(x) - 0.4) * 0.12)) < 0.1 ? 0x9CC9EA : c;
		pet("bee-pet", "Bumblebee", 1, true, eyes(bee.plain(), 0.65, 1.7, -2.7, 1.05, 0x6A4326).part("\"move\":\"bob\",\"angle\":0.6"),
			b().as("smooth").ink(veins).box(0.4, 4, -0.6, 1.2, 4.18, 1, 0xE3F5FF).box(1.2, 4, -1.2, 3.8, 4.18, 1.6, 0xE3F5FF).box(3.8, 4, -0.8, 4.5, 4.18, 1.1, 0xE3F5FF).part("\"mirror\":true,\"move\":\"flap\",\"angle\":26,\"speed\":9,\"pivot\":[0.4,4,0]"));

		Cosmetics.mat = "metal";
		Boxes robot = b().puff(-2.6, 0, -2.1, 2.6, 4.6, 2.1, 0.35, 0xE4E8ED).box(-2.7, 1.1, -1.5, 2.7, 1.45, 1.5, 0x3F7BFF).box(-2, 1.1, -2.2, 2, 1.45, 2.2, 0x3F7BFF).as("smooth").puff(-2.05, 1.8, -2.4, 2.05, 4.1, -1.9, 0.15, 0x14161D)
			.box(-1.9, 3.7, -2.45, -0.8, 3.9, -2.3, 0x39404F).as("metal");
		for (int s = -1; s < 2; s += 2) {
			robot.box(s * 2.15 - 0.15, 0.5, -2.2, s * 2.15 + 0.15, 0.8, -2, 0x8A93A1);
		}
		robot.box(-1, 0.45, -2.2, 1, 0.55, -2, 0x8A93A1).box(-1, 0.7, -2.2, 1, 0.8, -2, 0x8A93A1).round(0.7, 4.6, 4.9, 2, 0x9AA4B2).box(-0.13, 4.9, -0.13, 0.13, 6, 0.13, 0x9AA4B2).round(1.5, -0.4, 0, 3, 0x5A616D)
			.as("smooth").glow().ball(0, 6.3, 0, 0.5, 4, 0xFF5C6E).box(-1.4, 2.7, -2.5, -0.6, 3.6, -2.3, 0x35E0FF).box(0.6, 2.7, -2.5, 1.4, 3.6, -2.3, 0x35E0FF).box(-1.2, 3.2, -2.55, -0.95, 3.45, -2.4, 0xFFFFFF).box(0.8, 3.2, -2.55, 1.05, 3.45, -2.4, 0xFFFFFF)
			.box(-0.4, 2.2, -2.5, 0.4, 2.35, -2.3, 0x35E0FF).box(-0.6, 2.33, -2.5, -0.4, 2.5, -2.3, 0x35E0FF).box(0.4, 2.33, -2.5, 0.6, 2.5, -2.3, 0x35E0FF).round(1.1, -0.8, -0.4, 2, 0x35E0FF).round(0.7, -1.3, -0.8, 2, 0x8DF2FF).round(0.35, -1.9, -1.3, 1, 0xD8FBFF);
		Cosmetics.mat = "metal";
		pet("robot-pet", "Hover bot", 2, true, robot.part("\"move\":\"bob\",\"angle\":0.6"), b().puff(2.65, 2, -0.6, 3.5, 3, 0.6, 0.12, 0x5A616D).puff(2.75, 0.5, -0.5, 3.5, 2.1, 0.5, 0.12, 0xE4E8ED).box(2.8, 0, -0.45, 3, 0.55, 0.45, 0x3F7BFF).box(3.25, 0, -0.45, 3.45, 0.55, 0.45, 0x3F7BFF)
			.part("\"mirror\":true,\"move\":\"bob\",\"angle\":0.6"));

		Cosmetics.mat = "scale";
		int violet = 0x7B4FD6;
		int horn = 0xFFE9B0;
		Boxes drake = b().puff(-1.9, 0.4, -2.3, 1.9, 4.1, 3, 0.4, violet).puff(-2.3, 3.4, -5.7, 2.3, 7.3, -1.9, 0.45, 0x8A5CE6).puff(-1.4, 3.5, -7.4, 1.4, 5.1, -5.4, 0.25, 0x9C72F0).as("smooth");
		for (int i = 0; i < 5; i++) {
			drake.box(-1.2, 0.5 + i * 0.62, -2.5 - (i == 2 ? 0.05 : 0), 1.2, 1.04 + i * 0.62, -2.1, i % 2 == 0 ? 0xE6C9FF : 0xD6B2F7);
		}
		drake.box(-0.95, 4.6, -7.5, -0.5, 5, -7.2, 0x3A1F7A).box(0.5, 4.6, -7.5, 0.95, 5, -7.2, 0x3A1F7A).box(-1.15, 3.2, -7.1, -0.85, 3.6, -6.8, 0xFFFFFF).box(0.85, 3.2, -7.1, 1.15, 3.6, -6.8, 0xFFFFFF);
		for (int i = 0; i < 5; i++) {
			double z = new double[] {-5, -3.7, -2.4, -0.6, 1.2}[i];
			double y = i < 3 ? 7.2 : 4;
			drake.box(-0.2, y, z, 0.2, y + 0.6, z + 1, 0xFFD24A).box(-0.18, y + 0.6, z + 0.35, 0.18, y + 1.15, z + 1, 0xFFE07A);
		}
		drake.as("scale").puff(1, -0.7, -1.9, 2, 0.8, -0.8, 0.15, violet).puff(-2, -0.7, -1.9, -1, 0.8, -0.8, 0.15, violet).puff(1, -0.7, 1.2, 2.1, 0.9, 2.5, 0.15, violet).puff(-2.1, -0.7, 1.2, -1, 0.9, 2.5, 0.15, violet);
		Cosmetics.mat = "smooth";
		Boxes horns = b().turn(-24, 0, -18, 1.5, 6.9, -3).box(1.05, 6.8, -3.4, 1.95, 7.7, -2.6, 0xE0C080).box(1.15, 7.7, -3.3, 1.85, 8.6, -2.7, horn).box(1.3, 8.6, -3.2, 1.7, 9.4, -2.8, 0xFFF6DC);
		Boxes wings = b().as("leather").box(1.2, 3.8, -0.5, 4, 4.35, 0.2, 0x5C35B0).box(4, 3.9, -0.42, 6.8, 4.3, 0.12, 0x5C35B0).box(6.7, 3.95, -0.35, 7.2, 4.8, 0.05, horn);
		double[] low = {2.1, 1.5, 1.3, 1.6, 2, 1.7, 1.9, 2.5, 3};
		for (int i = 0; i < low.length; i++) {
			double x = 1.4 + i * 0.6;
			wings.box(x, low[i], -0.22, x + 0.6, 3.95, -0.02, Cosmetics.mix(0x9A6BEF, 0xCDA8FF, i / 8.0));
		}
		wings.bone(3.7, 4, 3.4, 1.2, 0.28, -0.12, 0.36, 0x5C35B0).bone(5.2, 4, 5.4, 1.7, 0.25, -0.12, 0.34, 0x5C35B0);
		Cosmetics.mat = "smooth";
		pet("dragon-pet", "Baby dragon", 3, true, eyes(drake, 1, 5.1, -5.7, 1.05, 0xF5B52E).part("\"move\":\"bob\",\"angle\":0.4"), horns.part("\"mirror\":true,\"move\":\"bob\",\"angle\":0.4"),
			wings.part("\"mirror\":true,\"move\":\"flap\",\"rest\":14,\"angle\":30,\"speed\":2.4,\"pivot\":[1.2,4,0]"),
			tail(b().as("scale").turn(-14, 0, 0, 0, 2, 3).puff(-0.95, 1.2, 2.7, 0.95, 2.9, 5, 0.2, violet).puff(-0.7, 1.4, 4.8, 0.7, 2.7, 7, 0.15, violet).puff(-0.45, 1.6, 6.8, 0.45, 2.5, 8.8, 0.1, violet).as("smooth").box(-0.7, 1.85, 8.6, 0.7, 2.25, 9.2, 0xFFD24A).box(-1.15, 1.85, 9.2, 1.15, 2.25, 9.9, 0xFFD24A).box(-0.6, 1.85, 9.9, 0.6, 2.25, 10.6, 0xFFE07A), 2, 3, 20, 0.7));
	}

	private static String webbed(double x0, double x1, int color, double high, String step) {
		double third = (x1 - x0) / 3;
		Boxes b = b().as("smooth").box(x0, 0, -1.4, x1, 0.4, 0.6, color).box(x0 + third * 0.9, 0.3, -0.5, x1 - third * 0.9, high, 0.1, color);
		for (int i = 0; i < 3; i++) {
			b.box(x0 + third * i + 0.06, 0, -2, x0 + third * (i + 1) - 0.06, 0.45, -1.4, Cosmetics.tone(color, 0.8));
		}
		return b.part(step);
	}

	static void snowman() throws Exception {
		Cosmetics.mat = "cloth";
		Boxes snow = b().ball(0, 2.7, 0, 3.2, 9, 0xF7FAFF).ball(0, 7, 0, 2.55, 8, 0xFFFFFF).as("knit").ink((x, y, z, c) -> Shade.floorMod(x + z, 2) < 0.6 ? 0xFFFFFF : c).round(2.65, 4.6, 5.6, 3, 0xD8262F).box(0.9, 2.2, -3.4, 2, 5.2, -2.5, 0xD8262F).ink(null)
			.as("wood").turn(6, 0, 0, 0, 6.7, -2.4).box(-0.38, 6.4, -3.3, 0.38, 7.1, -2.2, 0xF58A2E).box(-0.25, 6.5, -4.1, 0.25, 6.98, -3.3, 0xF58A2E).box(-0.13, 6.6, -4.8, 0.13, 6.86, -4.1, 0xFFA04A).plain()
			.as("cloth").round(3.1, 9, 9.4, 4, 0x25262D).round(2, 9.4, 12, 3, 0x2B2D35).round(2.1, 9.4, 10.1, 3, 0xD8262F).round(2.1, 11.6, 11.9, 3, 0x3A3D47).box(1.1, 9.6, -2.35, 1.8, 10.1, -1.7, 0x3FAE5A).box(1.6, 9.9, -2.3, 2.1, 10.5, -1.6, 0x57C873)
			.as("smooth");
		for (double[] p : new double[][] {{-1.05, 6.1}, {-0.55, 5.85}, {0, 5.78}, {0.55, 5.85}, {1.05, 6.1}}) {
			snow.box(p[0] - 0.16, p[1] - 0.16, -2.62, p[0] + 0.16, p[1] + 0.16, -2.2, DARK);
		}
		for (double y : new double[] {1.5, 2.7, 3.9}) {
			snow.box(-0.32, y - 0.32, -3.35, 0.32, y + 0.32, -2.7, DARK);
		}
		pet("snowman-pet", "Little snowman", 2, false, eyes(snow, 0.65, 7.3, -2.5, 0.75, 0x3B4252).part("\"move\":\"bob\",\"angle\":0.25,\"speed\":2"),
			b().as("wood").rod(new double[][] {{2.5, 3.9}, {4.2, 4.7}, {5.8, 5.6}}, 0.5, 0.35, 0, 0.45, 0x6B4428).bone(4.9, 5.1, 5, 6.2, 0.25, 0, 0.25, 0x6B4428).bone(5.4, 5.4, 6.5, 5.3, 0.25, 0, 0.25, 0x6B4428).part("\"mirror\":true,\"move\":\"flap\",\"angle\":10,\"pivot\":[2.6,4,0]"));
	}

	static void chick() throws Exception {
		Cosmetics.mat = "fur";
		String legs = webbed(0.35, 1.45, 0xF58A2E, 1.7, "\"mirror\":true,\"move\":\"step\",\"angle\":34,\"pivot\":[0.8,1.6,0]");
		Shade.Paint painted = (x, y, z, c) -> Math.abs(y - 2.1) < 0.35 ? 0xC9B6FF : Math.abs(y - 1.45) < 0.14 ? 0xFF9FC0 : Math.hypot(Shade.floorMod(Math.atan2(z, x) * 2.5, 1.2) - 0.6, y - 2.95) < 0.25 ? 0x86DDB4 : c;
		Boxes egg = b().as("smooth").ink(painted).round(1.7, 0.7, 1, 3, 0xF8F5FF).round(2.3, 1, 1.5, 3, 0xF8F5FF).round(2.6, 1.5, 2.3, 3, 0xF8F5FF).round(2.65, 2.3, 3.4, 3, 0xF8F5FF).ink(null);
		for (int i = 0; i < 4; i++) {
			egg.turn(0, i * 90, 0, 0, 3, 0).box(-1.4, 3.4, -2.6, -0.7, 4.1, -2.2, 0xF8F5FF).box(-0.7, 3.4, -2.65, -0.1, 3.75, -2.2, 0xEDE8FA).box(0.2, 3.4, -2.62, 1, 4.25, -2.2, 0xF8F5FF);
		}
		Boxes cap = b().as("smooth").round(1.9, 7.1, 7.6, 3, 0xF8F5FF).round(1.6, 7.6, 8.1, 3, 0xF8F5FF).round(1.6, 7.75, 7.95, 3, 0xFFB9D0).round(1, 8.1, 8.45, 2, 0xF8F5FF).box(-1.9, 6.7, -0.9, -1.2, 7.1, 0.2, 0xF8F5FF).box(0.6, 6.75, -1.9, 1.3, 7.1, -1.3, 0xF8F5FF).box(-0.7, 6.8, -1.95, 0, 7.1, -1.4, 0xF8F5FF);
		Cosmetics.mat = "fur";
		Boxes chick = b().puff(-2.1, 2.6, -2.1, 2.1, 7.1, 2.1, 0.5, 0xFFE36B).as("smooth").puff(-0.55, 4.35, -3, 0.55, 4.8, -1.8, 0.1, 0xF58A2E).box(-0.42, 4.1, -2.7, 0.42, 4.4, -1.8, 0xD9701C).box(-1.85, 4.3, -2.18, -1.2, 4.7, -2, 0xFFB08A).box(1.2, 4.3, -2.18, 1.85, 4.7, -2, 0xFFB08A);
		pet("chick-pet", "Hatching chick", 1, false, eyes(chick, 0.7, 5, -2.1, 0.85, 0x5A4632).part(""), egg.part(""), cap.part(""), legs);
	}

	static void ghost() throws Exception {
		Cosmetics.mat = "smooth";
		int pale = 0xF1EDFF;
		Boxes ghost = b().glow().ink((x, y, z, c) -> Cosmetics.ramp((y + 1.4) / 8, 0xBFB2F5, 0xDDD5FF, 0xF6F3FF, 0xFFFFFF)).puff(-2.6, 0.6, -2.6, 2.6, 6.4, 2.6, 0.5, pale).box(-1.9, 6.3, -1.9, 1.9, 6.9, 1.9, pale).box(-1.1, 6.9, -1.1, 1.1, 7.2, 1.1, pale);
		// The hem hangs down in uneven points.
		for (int i = 0; i < 4; i++) {
			ghost.turn(0, i * 90, 0, 0, 0, 0).box(-2.4, -0.5, -2.45, -1.4, 0.7, -1.6, pale).box(-1.4, 0, -2.4, -0.4, 0.7, -1.7, pale).box(-0.4, -0.9, -2.45, 0.6, 0.7, -1.6, pale).box(0.6, -0.1, -2.4, 1.6, 0.7, -1.7, pale);
		}
		ghost.plain().glow().puff(2.4, 2.3, -1.6, 3.4, 3.6, -0.5, 0.15, pale).puff(-3.4, 2.9, -1.6, -2.4, 4.2, -0.5, 0.15, pale).dull().box(-0.45, 2, -2.75, 0.45, 2.75, -2.4, 0x3B2E66).box(-0.25, 1.85, -2.75, 0.25, 2, -2.4, 0x3B2E66).box(-0.25, 2, -2.8, 0.25, 2.25, -2.6, 0xF08AA8)
			.box(-2.2, 2.6, -2.72, -1.45, 3.05, -2.5, 0xFFB5CF).box(1.45, 2.6, -2.72, 2.2, 3.05, -2.5, 0xFFB5CF);
		pet("ghost-pet", "Ghost", 2, true, eyes(ghost, 0.65, 3.3, -2.6, 1.1, 0x5B4A9E).part("\"move\":\"bob\",\"angle\":0.9"));
	}
}

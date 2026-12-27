package dev.flowza.shared;

/**
 * Keeps things on a player's back out of each other: the cape hangs closest to the body, what is on the back goes
 * over it, and wings go around that. Measured in Blockbench's units, sixteen to a block.
 *
 * @param cape whether a cape hangs under the rest
 * @param hat whether something covers the top of the head
 * @param wide how far the thing on the back reaches to the side, or 0 without one
 * @param deep how far back it reaches
 */
public record Layers(boolean cape, boolean hat, float wide, float deep) {
	/** Nothing else is worn. */
	public static final Layers ALONE = new Layers(false, false, 0, 0);
	/** How far a cape hangs away from the body at its lower end, in degrees. */
	public static final float LEAN = 6;
	/** Where a cape is fixed to the body. */
	public static final float COLLAR_Y = 24;
	public static final float COLLAR_Z = 2;
	/** A cape is one thick. */
	private static final float CLOTH = 1.25f;
	/** Wings fit beside anything narrower than this. */
	private static final float BESIDE = 4.6f;

	/** How far everything on the back leans, so that it lies flat on the cape. */
	public float lean() {
		return cape ? LEAN : 0;
	}

	/** How far everything on the back moves away from the body. */
	public float out() {
		return cape ? CLOTH : 0;
	}

	/** How far each wing moves to its own side, given where it starts. */
	public float aside(float from) {
		return wide > 0 && wide <= BESIDE ? Math.max(0, wide + 0.2f - from) : 0;
	}

	/** How far wings move back, given where they start. */
	public float behind(float from) {
		return wide > BESIDE ? Math.max(0, deep + 0.1f - from) : 0;
	}
}

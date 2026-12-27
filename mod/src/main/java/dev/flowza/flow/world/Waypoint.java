package dev.flowza.flow.world;

/** A place worth finding again. */
public final class Waypoint {
	public String name = "";
	public int x;
	public int y;
	public int z;
	public int color = 0x3F7BFF;
	public String dimension = "";
	public boolean on = true;
	/** The marker Flow leaves where you last died. */
	public boolean death;
}

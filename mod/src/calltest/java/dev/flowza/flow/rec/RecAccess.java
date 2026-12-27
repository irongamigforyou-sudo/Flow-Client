package dev.flowza.flow.rec;

/** Opens the recorder's insides to the test. */
public final class RecAccess {
	private RecAccess() {
	}

	public static boolean ready() {
		return VideoTool.ready();
	}

	public static String about() {
		return VideoTool.about();
	}

	public static int count() {
		return Library.videos().size();
	}

	public static double newest() {
		return Library.videos().isEmpty() ? 0 : Library.videos().getFirst().length;
	}

	public static boolean making() {
		return Library.making();
	}

	public static void make(String how, boolean slow) {
		Library.Video v = Library.videos().stream().filter(x -> x.name().startsWith("Recording") && x.length > 0).findFirst().orElseThrow();
		Library.make(v, 1, 4, slow, Library.Make.valueOf(how));
	}
}

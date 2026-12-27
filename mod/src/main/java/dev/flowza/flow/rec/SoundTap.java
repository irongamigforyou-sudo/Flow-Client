package dev.flowza.flow.rec;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;
import static java.lang.foreign.ValueLayout.JAVA_SHORT;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * Listens to what one program plays, or to everything but that program, with Windows' own process loopback. The sound
 * itself is not touched, so there is no delay and nothing to set up. Needs Windows 10 version 2004 or newer.
 */
final class SoundTap {
	private static final Linker LINKER = Linker.nativeLinker();
	private static final MemorySegment CLIENT = guid("1CB9AD4C-DBFA-4C32-B178-C2F568A703B2");
	private static final MemorySegment CAPTURE = guid("C8ADBD64-E71E-48A0-A4DE-185C395CD317");
	private static final MemorySegment[] ANSWERS = {guid("00000000-0000-0000-C000-000000000046"),
		guid("41D949AB-9862-444A-80F6-C261334DA5EB"), guid("94EA2B94-E9CC-49E0-C0FF-EE64CA8F5B90")};
	private static final Map<Long, CountDownLatch> WAITING = new ConcurrentHashMap<>();
	private static final MemorySegment HANDLER = handler();

	private SoundTap() {
	}

	private static MemorySegment guid(String text) {
		UUID id = UUID.fromString(text);
		MemorySegment g = Arena.global().allocate(16, 8);
		long most = id.getMostSignificantBits();
		g.set(JAVA_INT, 0, (int) (most >>> 32));
		g.set(JAVA_SHORT, 4, (short) (most >>> 16));
		g.set(JAVA_SHORT, 6, (short) most);
		g.set(JAVA_LONG, 8, Long.reverseBytes(id.getLeastSignificantBits()));
		return g;
	}

	// ---- the small object Windows calls back once the sound is ready ----

	private static MemorySegment handler() {
		try {
			MethodHandles.Lookup me = MethodHandles.lookup();
			MemorySegment table = Arena.global().allocate(ADDRESS, 4);
			table.setAtIndex(ADDRESS, 0, stub(me, "ask", MemorySegment.class, MemorySegment.class, MemorySegment.class));
			table.setAtIndex(ADDRESS, 1, stub(me, "count", MemorySegment.class));
			table.setAtIndex(ADDRESS, 2, stub(me, "count", MemorySegment.class));
			table.setAtIndex(ADDRESS, 3, stub(me, "ready", MemorySegment.class, MemorySegment.class));
			return table;
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private static MemorySegment stub(MethodHandles.Lookup me, String name, Class<?>... takes) throws ReflectiveOperationException {
		MemoryLayout[] layouts = new MemoryLayout[takes.length];
		java.util.Arrays.fill(layouts, ADDRESS);
		return LINKER.upcallStub(me.findStatic(SoundTap.class, name, MethodType.methodType(int.class, takes)), FunctionDescriptor.of(JAVA_INT, layouts), Arena.global());
	}

	private static int ask(MemorySegment self, MemorySegment what, MemorySegment out) {
		MemorySegment wanted = what.reinterpret(16);
		for (MemorySegment known : ANSWERS) {
			if (known.mismatch(wanted) < 0) {
				out.reinterpret(8).set(ADDRESS, 0, self);
				return 0;
			}
		}
		out.reinterpret(8).set(ADDRESS, 0, MemorySegment.NULL);
		return 0x80004002;
	}

	private static int count(MemorySegment self) {
		return 1;
	}

	private static int ready(MemorySegment self, MemorySegment operation) {
		CountDownLatch latch = WAITING.get(self.address());
		if (latch != null) {
			latch.countDown();
		}
		return 0;
	}

	// ---- calling Windows ----

	private static MethodHandle function(SymbolLookup library, String name, MemoryLayout... takes) {
		return LINKER.downcallHandle(library.find(name).orElseThrow(), FunctionDescriptor.of(JAVA_INT, takes));
	}

	private static MethodHandle method(MemorySegment object, int index, MemoryLayout... takes) {
		MemorySegment table = object.reinterpret(8).get(ADDRESS, 0).reinterpret((index + 1) * 8L);
		MemoryLayout[] all = new MemoryLayout[takes.length + 1];
		all[0] = ADDRESS;
		System.arraycopy(takes, 0, all, 1, takes.length);
		return LINKER.downcallHandle(table.getAtIndex(ADDRESS, index), FunctionDescriptor.of(JAVA_INT, all)).bindTo(object);
	}

	private static void ok(String what, int result) {
		if (result < 0) {
			throw new IllegalStateException(what + " failed with 0x" + Integer.toHexString(result));
		}
	}

	/** Feeds the track until told to stop. With only, hears that program and what it started; otherwise all the rest. */
	static void run(long pid, boolean only, Track track, BooleanSupplier on) throws Throwable {
		try (Arena arena = Arena.ofConfined()) {
			SymbolLookup ole = SymbolLookup.libraryLookup("ole32", arena);
			SymbolLookup sound = SymbolLookup.libraryLookup("mmdevapi", arena);
			SymbolLookup kernel = SymbolLookup.libraryLookup("kernel32", arena);
			ok("CoInitializeEx", (int) function(ole, "CoInitializeEx", ADDRESS, JAVA_INT).invoke(MemorySegment.NULL, 0));
			MemorySegment event = (MemorySegment) LINKER.downcallHandle(kernel.find("CreateEventW").orElseThrow(),
				FunctionDescriptor.of(ADDRESS, ADDRESS, JAVA_INT, JAVA_INT, ADDRESS)).invoke(MemorySegment.NULL, 0, 0, MemorySegment.NULL);
			MemorySegment client = MemorySegment.NULL;
			MemorySegment capture = MemorySegment.NULL;
			try {
				client = open(arena, sound, pid, only);
				MemorySegment format = arena.allocate(18, 4);
				format.set(JAVA_SHORT, 0, (short) 1);
				format.set(JAVA_SHORT, 2, (short) 2);
				format.set(JAVA_INT, 4, Track.RATE);
				format.set(JAVA_INT, 8, Track.BYTES);
				format.set(JAVA_SHORT, 12, (short) 4);
				format.set(JAVA_SHORT, 14, (short) 16);
				// Shared, loopback, woken by an event, converted to the format above.
				ok("Initialize", (int) method(client, 3, JAVA_INT, JAVA_INT, JAVA_LONG, JAVA_LONG, ADDRESS, ADDRESS)
					.invoke(0, 0x80000000 | 0x00020000 | 0x00040000, 200_000L, 0L, format, MemorySegment.NULL));
				ok("SetEventHandle", (int) method(client, 13, ADDRESS).invoke(event));
				MemorySegment out = arena.allocate(ADDRESS);
				ok("GetService", (int) method(client, 14, ADDRESS, ADDRESS).invoke(CAPTURE, out));
				capture = out.get(ADDRESS, 0);
				ok("Start", (int) method(client, 10).invoke());
				listen(arena, kernel, event, capture, track, on);
				method(client, 11).invoke();
			} finally {
				for (MemorySegment object : new MemorySegment[] {capture, client}) {
					if (object.address() != 0) {
						method(object, 2).invoke();
					}
				}
				function(kernel, "CloseHandle", ADDRESS).invoke(event);
				LINKER.downcallHandle(ole.find("CoUninitialize").orElseThrow(), FunctionDescriptor.ofVoid()).invoke();
			}
		}
	}

	private static MemorySegment open(Arena arena, SymbolLookup sound, long pid, boolean only) throws Throwable {
		MemorySegment wish = arena.allocate(12, 4);
		wish.set(JAVA_INT, 0, 1);
		wish.set(JAVA_INT, 4, (int) pid);
		wish.set(JAVA_INT, 8, only ? 0 : 1);
		MemorySegment variant = arena.allocate(24, 8);
		variant.set(JAVA_SHORT, 0, (short) 65);
		variant.set(JAVA_INT, 8, 12);
		variant.set(ADDRESS, 16, wish);
		MemorySegment handler = Arena.ofAuto().allocate(ADDRESS);
		handler.set(ADDRESS, 0, HANDLER);
		CountDownLatch latch = new CountDownLatch(1);
		WAITING.put(handler.address(), latch);
		try {
			MemorySegment out = arena.allocate(ADDRESS);
			ok("ActivateAudioInterfaceAsync", (int) function(sound, "ActivateAudioInterfaceAsync", ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS)
				.invoke(arena.allocateFrom("VAD\\Process_Loopback", java.nio.charset.StandardCharsets.UTF_16LE), CLIENT, variant, handler, out));
			MemorySegment operation = out.get(ADDRESS, 0);
			if (!latch.await(5, TimeUnit.SECONDS)) {
				throw new IllegalStateException("Windows did not answer");
			}
			MemorySegment result = arena.allocate(JAVA_INT);
			ok("GetActivateResult", (int) method(operation, 3, ADDRESS, ADDRESS).invoke(result, out));
			ok("Activation", result.get(JAVA_INT, 0));
			method(operation, 2).invoke();
			return out.get(ADDRESS, 0);
		} finally {
			WAITING.remove(handler.address());
			java.lang.ref.Reference.reachabilityFence(handler);
		}
	}

	private static void listen(Arena arena, SymbolLookup kernel, MemorySegment event, MemorySegment capture, Track track, BooleanSupplier on) throws Throwable {
		MethodHandle wait = function(kernel, "WaitForSingleObject", ADDRESS, JAVA_INT);
		MethodHandle next = method(capture, 5, ADDRESS);
		MethodHandle get = method(capture, 3, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS);
		MethodHandle release = method(capture, 4, JAVA_INT);
		MemorySegment data = arena.allocate(ADDRESS);
		MemorySegment count = arena.allocate(JAVA_INT);
		MemorySegment flags = arena.allocate(JAVA_INT);
		byte[] bytes = new byte[Track.BYTES / 10];
		while (on.getAsBoolean()) {
			int woken = (int) wait.invoke(event, 50);
			ok("GetNextPacketSize", (int) next.invoke(count));
			while (count.get(JAVA_INT, 0) > 0) {
				ok("GetBuffer", (int) get.invoke(data, count, flags, MemorySegment.NULL, MemorySegment.NULL));
				int frames = count.get(JAVA_INT, 0);
				int length = frames * 4;
				if (length > bytes.length) {
					bytes = new byte[length];
				}
				if ((flags.get(JAVA_INT, 0) & 2) != 0) {
					java.util.Arrays.fill(bytes, 0, length, (byte) 0);
				} else {
					MemorySegment.copy(data.get(ADDRESS, 0).reinterpret(length), JAVA_BYTE, 0, bytes, 0, length);
				}
				ok("ReleaseBuffer", (int) release.invoke(frames));
				track.write(bytes, length);
				ok("GetNextPacketSize", (int) next.invoke(count));
			}
			track.keepUp();
		}
	}
}

package dev.flowza.flow.rec;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * One sound, written to disk in short pieces of plain 48 kHz stereo. Its position always follows the clock, so sound
 * and picture stay together even when a source goes quiet for a while. Only the thread that feeds it may write.
 */
final class Track {
	static final int RATE = 48_000;
	static final int BYTES = RATE * 4;
	static final int PIECE_SECONDS = 20;
	private static final int PIECE = PIECE_SECONDS * BYTES;
	private static final int DRIFT = RATE / 12;
	private static final byte[] QUIET = new byte[BYTES / 10];

	final String name;
	private final Path dir;
	private final long started;
	private long frames;
	private OutputStream out;
	private int piece = -1;
	private volatile float level;

	Track(Path dir, String name, long started) {
		this.dir = dir;
		this.name = name;
		this.started = started;
	}

	private long clock() {
		return (System.nanoTime() - started) / 1_000 * RATE / 1_000_000;
	}

	/** Adds sound that has just been heard. */
	void write(byte[] data, int length) throws IOException {
		long behind = clock() - length / 4 - frames;
		if (behind > DRIFT) {
			silence(behind);
		} else if (behind < -DRIFT) {
			return;
		}
		put(data, length);
		int loudest = 0;
		for (int i = 1; i < length; i += 16) {
			loudest = Math.max(loudest, Math.abs(data[i]));
		}
		level = Math.max(loudest / 127f, level * 0.85f);
	}

	/** Fills in silence while nothing is playing. */
	void keepUp() throws IOException {
		long behind = clock() - frames;
		if (behind > DRIFT * 2) {
			silence(behind - DRIFT);
			level = 0;
		}
	}

	/** How loud it is right now, from 0 to 1. */
	float level() {
		return level;
	}

	private void silence(long count) throws IOException {
		for (long left = count * 4; left > 0; left -= QUIET.length) {
			put(QUIET, (int) Math.min(left, QUIET.length));
		}
	}

	private void put(byte[] data, int length) throws IOException {
		int from = 0;
		while (from < length) {
			int now = (int) (frames * 4 / PIECE);
			if (now != piece) {
				close();
				piece = now;
				out = Files.newOutputStream(dir.resolve(name + piece + ".pcm"));
			}
			int some = (int) Math.min(length - from, PIECE - frames * 4 % PIECE);
			out.write(data, from, some);
			from += some;
			frames += some / 4;
		}
	}

	void close() {
		try {
			if (out != null) {
				out.close();
			}
		} catch (IOException ignored) {
			// Nothing is lost: every piece is written straight through.
		}
		out = null;
	}
}

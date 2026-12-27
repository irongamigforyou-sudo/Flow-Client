package dev.flowza.flow.phone;

import dev.flowza.flow.FlowClient;
import io.github.jaredmdobson.concentus.OpusApplication;
import io.github.jaredmdobson.concentus.OpusDecoder;
import io.github.jaredmdobson.concentus.OpusEncoder;
import io.github.jaredmdobson.concentus.OpusException;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.TargetDataLine;

/** Call audio. The microphone is only open while a call has someone else in it. */
final class Voice {
	private static final int RATE = 48000;
	private static final int FRAME = RATE / 50;
	private static final AudioFormat FORMAT = new AudioFormat(RATE, 16, 1, true, false);

	/** One friend's sound, buffered a little to smooth out the network. */
	private static final class Speaker {
		final OpusDecoder decoder;
		final ArrayDeque<short[]> frames = new ArrayDeque<>();
		boolean playing;
		volatile float level;

		Speaker() throws OpusException {
			decoder = new OpusDecoder(RATE, 1);
		}

		synchronized void add(byte[] packet) throws OpusException {
			short[] pcm = new short[FRAME];
			if (decoder.decode(packet, 0, packet.length, pcm, 0, FRAME, false) == FRAME) {
				frames.add(pcm);
				while (frames.size() > 12) {
					frames.poll();
				}
			}
		}

		synchronized short[] next() {
			if (!playing && frames.size() < 3) {
				level *= 0.8f;
				return null;
			}
			short[] f = frames.poll();
			playing = f != null;
			level = f == null ? level * 0.8f : Math.max(loudness(f), level * 0.8f);
			return f;
		}
	}

	private final PhoneClient phone;
	private final Map<UUID, Speaker> speakers = new ConcurrentHashMap<>();
	private volatile Object session;
	private volatile float myLevel;
	private volatile String problem = "";

	Voice(PhoneClient phone) {
		this.phone = phone;
	}

	synchronized void start() {
		stop();
		Object mine = new Object();
		session = mine;
		problem = "";
		thread("Flow mic", () -> capture(mine));
		thread("Flow speaker", () -> play(mine));
	}

	synchronized void stop() {
		session = null;
		speakers.clear();
		myLevel = 0;
	}

	private static void thread(String name, Runnable run) {
		Thread t = new Thread(run, name);
		t.setDaemon(true);
		t.start();
	}

	void receive(UUID from, byte[] packet) {
		if (session == null) {
			return;
		}
		try {
			Speaker s = speakers.get(from);
			if (s == null) {
				s = new Speaker();
				speakers.put(from, s);
			}
			s.add(packet);
		} catch (Exception e) {
			FlowClient.LOG.debug("Bad voice packet", e);
		}
	}

	void forget(UUID who) {
		speakers.remove(who);
	}

	float level(UUID who) {
		Speaker s = speakers.get(who);
		return s == null ? 0 : s.level;
	}

	float myLevel() {
		return myLevel;
	}

	String problem() {
		return problem;
	}

	private void capture(Object mine) {
		try (TargetDataLine line = (TargetDataLine) AudioSystem.getLine(new DataLine.Info(TargetDataLine.class, FORMAT))) {
			OpusEncoder encoder = new OpusEncoder(RATE, 1, OpusApplication.OPUS_APPLICATION_VOIP);
			encoder.setBitrate(32000);
			encoder.setComplexity(5);
			line.open(FORMAT, FRAME * 2 * 8);
			line.start();
			byte[] raw = new byte[FRAME * 2];
			short[] pcm = new short[FRAME];
			byte[] packet = new byte[1275];
			int hold = 0;
			while (session == mine) {
				if (line.read(raw, 0, raw.length) < raw.length) {
					continue;
				}
				for (int i = 0; i < FRAME; i++) {
					pcm[i] = (short) (raw[i * 2] & 255 | raw[i * 2 + 1] << 8);
				}
				float level = phone.muted() ? 0 : loudness(pcm);
				// Keep sending briefly after the voice drops so word endings aren't cut off.
				hold = level >= FlowClient.CONFIG.micGate ? 15 : hold - 1;
				if (phone.muted() || hold <= 0) {
					myLevel = 0;
					continue;
				}
				myLevel = level;
				phone.sendMedia(PhoneClient.VOICE, packet, encoder.encode(pcm, 0, FRAME, packet, 0, packet.length));
			}
		} catch (LineUnavailableException | IllegalArgumentException | SecurityException e) {
			if (session == mine) {
				problem = "No microphone";
			}
			FlowClient.LOG.warn("Microphone not available: {}", e.toString());
		} catch (Exception e) {
			problem = "Microphone stopped";
			FlowClient.LOG.warn("Microphone stopped", e);
		}
	}

	private void play(Object mine) {
		try (SourceDataLine line = (SourceDataLine) AudioSystem.getLine(new DataLine.Info(SourceDataLine.class, FORMAT))) {
			line.open(FORMAT, FRAME * 2 * 4);
			line.start();
			byte[] raw = new byte[FRAME * 2];
			float[] mix = new float[FRAME];
			while (session == mine) {
				java.util.Arrays.fill(mix, 0);
				for (Speaker s : speakers.values()) {
					short[] f = s.next();
					if (f != null) {
						for (int i = 0; i < FRAME; i++) {
							mix[i] += f[i];
						}
					}
				}
				float volume = FlowClient.CONFIG.callVolume;
				for (int i = 0; i < FRAME; i++) {
					int v = Math.clamp(Math.round(mix[i] * volume), Short.MIN_VALUE, Short.MAX_VALUE);
					raw[i * 2] = (byte) v;
					raw[i * 2 + 1] = (byte) (v >> 8);
				}
				// Writing blocks until the sound card needs more, which paces this loop.
				line.write(raw, 0, raw.length);
			}
		} catch (Exception e) {
			problem = "No speaker";
			FlowClient.LOG.warn("Call audio output stopped", e);
		}
	}

	private static float loudness(short[] pcm) {
		double sum = 0;
		for (short s : pcm) {
			sum += s * (double) s;
		}
		return (float) (Math.sqrt(sum / pcm.length) / 32768);
	}
}
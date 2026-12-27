package dev.flowza.flow.phone;

import io.github.jaredmdobson.concentus.OpusApplication;
import io.github.jaredmdobson.concentus.OpusEncoder;

/** Lets the call test press the phone's buttons without a mouse. */
public final class TestAccess {
	private TestAccess() {
	}

	public static boolean online(PhoneClient p) {
		return p != null && p.online();
	}

	public static void addFriend(PhoneClient p, String name) {
		p.addFriend(name);
	}

	public static int requests(PhoneClient p) {
		return p.requests.size();
	}

	public static void acceptFriends(PhoneClient p) {
		p.requests.forEach(f -> p.toPerson("friend.accept", f.uuid()));
	}

	public static boolean friendOnline(PhoneClient p) {
		return p.friends.stream().anyMatch(PhoneClient.Friend::online);
	}

	public static void text(PhoneClient p, String text) {
		p.text(p.friends.getFirst().uuid(), text);
	}

	public static void call(PhoneClient p) {
		p.toPerson("call.start", p.friends.getFirst().uuid());
	}

	public static void hangUp(PhoneClient p) {
		p.hangUp();
	}

	/** Sends three seconds of a quiet tone the way the microphone would, so hearing it proves the voice path without a person. */
	public static void sendTone(PhoneClient p) {
		Thread.ofVirtual().start(() -> {
			try {
				OpusEncoder encoder = new OpusEncoder(48000, 1, OpusApplication.OPUS_APPLICATION_VOIP);
				short[] pcm = new short[960];
				byte[] packet = new byte[1275];
				for (int f = 0; f < 150; f++) {
					for (int i = 0; i < 960; i++) {
						pcm[i] = (short) (Math.sin((f * 960 + i) * 2 * Math.PI * 440 / 48000) * 9000);
					}
					p.sendMedia(PhoneClient.VOICE, packet, encoder.encode(pcm, 0, 960, packet, 0, packet.length));
					Thread.sleep(20);
				}
			} catch (Exception e) {
				e.printStackTrace();
			}
		});
	}

	public static float heard(PhoneClient p) {
		return p.voice().level(p.firstPeer().uuid);
	}

	public static String report(PhoneClient p) {
		PeerView peer = p.firstPeer();
		return "peerShowsView=" + (peer != null && peer.showingView()) + " mic='" + p.voice().problem() + "' texts=" + p.chats.size();
	}
}
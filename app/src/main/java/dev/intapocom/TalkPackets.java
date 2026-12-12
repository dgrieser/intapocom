package dev.intapocom;

import java.nio.ByteBuffer;
import java.util.Arrays;

// One 20 ms G.711 A-law frame fits a single 188-byte MPEG transport packet.
final class TalkPackets {
    static final int SAMPLES = 160;
    private int sequence;
    private long pts;

    static byte[] tables() {
        ByteBuffer out = ByteBuffer.allocate(376);
        Arrays.fill(out.array(), (byte) 0xff);
        // Program 1 -> PMT at 0x1000 -> Tapo PCMA (type 0x90) at 0x100.
        section(out, 0, "00b00d0001c100000001f000");
        out.position(188);
        section(out, 0x1000, "02b0120001c10000fffff00090e100f000");
        return out.array();
    }

    private static void section(ByteBuffer out, int pid, String hex) {
        out.putInt(0x47400010 | (pid << 8)).put((byte) 0);
        int crc = -1;
        for (int i = 0; i < hex.length(); i += 2) {
            int value = Integer.parseInt(hex.substring(i, i + 2), 16);
            out.put((byte) value);
            crc ^= value << 24;
            for (int bit = 0; bit < 8; bit++) {
                crc = (crc << 1) ^ (crc < 0 ? 0x04c11db7 : 0);
            }
        }
        out.putInt(crc);
    }

    byte[] frame(short[] samples) {
        ByteBuffer packet = ByteBuffer.allocate(188);
        packet.putInt(0x47410030 | (sequence++ & 15));
        packet.put((byte) 9).put((byte) 0).putLong(-1L);
        packet.putInt(0x000001c0).putShort((short) (8 + SAMPLES));
        packet.putShort((short) 0x8080).put((byte) 5);
        // PES timestamps use a 90 kHz clock, with a marker between each field.
        packet.put((byte) (0x21 | ((pts >> 29) & 14)));
        packet.putShort((short) (((pts >> 15) << 1) | 1));
        packet.putShort((short) ((pts << 1) | 1));
        pts += 1800;
        for (int i = 0; i < SAMPLES; i++) packet.put(G711.encodeA(samples[i]));
        return packet.array();
    }
}

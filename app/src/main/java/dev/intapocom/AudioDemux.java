package dev.intapocom;

import java.io.IOException;

// Consume only audio PES payloads. Never assemble or retain other streams.
final class AudioDemux {
    interface Sink {
        void play(short[] pcm, int rate) throws IOException;
    }

    private final Sink sink;
    private int audioPid = -1;
    private int remaining;
    private int encoding = 0x90; // Older C200s can send audio before the first program map.
    private int skipped;

    AudioDemux(Sink sink) { this.sink = sink; }

    void accept(byte[] bytes) throws IOException {
        if (bytes.length % 188 != 0) throw new IOException("Incomplete TS");
        for (int start = 0; start < bytes.length; start += 188) {
            if (bytes[start] != 0x47) throw new IOException("Invalid TS");
            int pid = word(bytes, start + 1) & 0x1fff;
            boolean first = (bytes[start + 1] & 64) != 0;
            int flags = bytes[start + 3];
            if ((flags & 16) == 0) continue;
            int offset = start + 4;
            int end = start + 188;
            if ((flags & 32) != 0) offset += 1 + (bytes[offset] & 255);
            if (offset >= end) continue;
            if (++skipped > 4000) throw new IOException("No audio");
            if (first) {
                if (offset + 9 > end) continue;
                if (bytes[offset] == 0 && bytes[offset + 1] == 2) {
                    program(bytes, offset + 1, end);
                    continue;
                }
                if (word(bytes, offset) != 0 || bytes[offset + 2] != 1
                        || (bytes[offset + 3] & 0xe0) != 0xc0) continue;
                audioPid = pid;
                int header = 3 + (bytes[offset + 8] & 255);
                remaining = word(bytes, offset + 4) - header;
                offset += 6 + header;
            }
            if (pid != audioPid || offset >= end || remaining <= 0) continue;
            int count = Math.min(end - offset, remaining);
            short[] pcm = new short[count];
            for (int i = 0; i < count; i++) {
                byte sample = bytes[offset + i];
                pcm[i] = encoding == 0x91 ? G711.decodeMu(sample) : G711.decodeA(sample);
            }
            sink.play(pcm, encoding == 0x91 ? 16000 : 8000);
            remaining -= count;
            skipped = 0;
        }
    }

    private void program(byte[] bytes, int from, int end) {
        if (from + 12 > end) return;
        int limit = Math.min(end, from + 3 + (word(bytes, from + 1) & 4095) - 4);
        int i = from + 12 + (word(bytes, from + 10) & 4095);
        while (i + 5 <= limit) {
            int type = bytes[i] & 255;
            if (type == 0x90 || type == 0x91) encoding = type;
            i += 5 + (word(bytes, i + 3) & 4095);
        }
    }

    private static int word(byte[] b, int i) {
        return (b[i] & 255) * 256 + (b[i + 1] & 255);
    }
}

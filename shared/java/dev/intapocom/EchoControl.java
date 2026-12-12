package dev.intapocom;

import java.util.concurrent.CopyOnWriteArrayList;

// Compare each direction with recent audio actually delivered to the opposite speaker.
// All streams share the phone speaker, even when only one camera has the talk channel.
final class EchoControl {
    // Use up to 80 ms of context to distinguish similar vowels in different voices.
    // Start matching within one 20 ms packet, leaving 2 ms for the delay search.
    private static final int WINDOW = 640;
    private static final int INITIAL = 144;
    private static final int RETURN_PATH = 8000;
    private static final int PHONE_PATH = 3200;
    private final History sent = new History(RETURN_PATH);
    private final CopyOnWriteArrayList<History> speakers = new CopyOnWriteArrayList<>();

    void sent(short[] pcm) { sent.append(pcm, pcm.length, 8000); }

    final class Microphone {
        private final Filter filter = new Filter(PHONE_PATH);

        void suppress(short[] pcm) {
            filter.analyze(pcm, 8000);
            for (History speaker : speakers) filter.compare(speaker);
            filter.apply(pcm, 8000);
        }
    }

    final class Speaker implements AutoCloseable {
        private final History played = new History(PHONE_PATH);
        private final Filter filter = new Filter(RETURN_PATH);

        Speaker() { speakers.add(played); }

        void suppress(short[] pcm, int rate) {
            if (!sent.recent()) {
                filter.reset();
                return;
            }
            filter.analyze(pcm, rate);
            filter.compare(sent);
            filter.apply(pcm, rate);
        }

        void played(short[] pcm, int count, int rate) { played.append(pcm, count, rate); }

        @Override public void close() { speakers.remove(played); }
    }

    // Only the short copy is synchronized. No audio thread waits for another's search.
    private static final class History {
        private final short[] ring;
        private int phase;
        private int next;
        private int size;
        private volatile long last;

        History(int length) { ring = new short[length]; }

        boolean recent() {
            long timestamp = last;
            return timestamp != 0 && System.nanoTime() - timestamp < ring.length * 125_000L;
        }

        synchronized void append(short[] pcm, int count, int rate) {
            if (count == 0) return;
            if (!recent()) size = 0;
            int stride = rate / 8000;
            int i = stride == 2 ? phase : 0;
            for (; i < count; i += stride) {
                ring[next++] = pcm[i];
                if (next == ring.length) next = 0;
                if (size < ring.length) size++;
            }
            phase = i - count;
            last = System.nanoTime();
        }

        synchronized int copy(short[] dst) {
            if (!recent()) return 0;
            int tail = Math.max(0, size - next);
            System.arraycopy(ring, ring.length - tail, dst, 0, tail);
            System.arraycopy(ring, next - (size - tail), dst, tail, size - tail);
            return size;
        }
    }

    private static final class Filter {
        private final short[] reference;
        private final short[] window = new short[WINDOW];
        private int phase;
        private int size;
        private float energy;
        private float match;
        private float gain = 1;
        private float toneFrequency;
        private int toneDuration;

        Filter(int length) { reference = new short[length]; }

        void reset() {
            size = phase = toneDuration = 0;
            gain = 1;
        }

        // Camera packets can split a frame. Use the preceding samples for context
        // without delaying playback or changing the size of a network packet.
        void analyze(short[] pcm, int rate) {
            int stride = rate / 8000;
            int start = stride == 2 ? phase : 0;
            int count = (pcm.length - start + stride - 1) / stride;
            phase = start + count * stride - pcm.length;
            start += Math.max(0, count - WINDOW) * stride;
            count = Math.min(WINDOW, count);
            int keep = Math.min(size, WINDOW - count);
            System.arraycopy(window, size - keep, window, 0, keep);
            size = keep;
            for (int i = start; i < pcm.length; i += stride) {
                window[size++] = pcm[i];
            }
            energy = 0;
            match = 0;
            for (int i = 0; i < size; i++) energy += (float) window[i] * window[i];
        }

        void compare(History history) {
            if (size < INITIAL / 2 || energy < size * 24f * 24f) return;
            int length = history.copy(reference);
            int count = Math.min(size, Math.max(INITIAL, length - 16));
            if (length < count) return;
            int skip = size - count;

            // Search every possible delay with a sparse dot product. Verify
            // the best candidate at full resolution, including inverted echoes.
            float best = 0;
            int offset = -1;
            int step = count >= 360 ? 12 : 4;
            for (int start = length - count; start >= 0; start--) {
                float dot = 0, power = 0;
                // Stagger the sample positions to avoid locking onto one
                // phase of a feedback tone (e.g. 1 kHz at 8 kHz).
                for (int base = 0, k = 0; base + 3 < count; base += step, k++) {
                    int j = base + (k & 3);
                    float sample = reference[start + j];
                    dot += sample * window[skip + j];
                    power += sample * sample;
                }
                if (power < count / step * 48f * 48f) continue;
                float score = dot * dot / power;
                if (score > best) {
                    best = score;
                    offset = start;
                }
            }
            if (offset < 0) return;
            float dot = 0, power = 0, observed = 0;
            for (int j = 0; j < count; j++) {
                float sample = reference[offset + j];
                float input = window[skip + j];
                dot += sample * input;
                power += sample * sample;
                observed += input * input;
            }
            if (observed > 0) match = Math.max(match, dot * dot / (observed * power));
        }

        void apply(short[] pcm, int rate) {
            // Squared normalized correlation estimates the fraction of shared
            // energy. Leave independent voices alone, even during an open line.
            float target = Math.max(0.025f, 1 - Math.max(0, match - 0.43f) * 3.2f);
            if (ringing(pcm.length * 8000 / rate)) target = 0.025f;
            if (gain == 1 && target == 1) return;
            float attack = 1f / (rate * 0.002f);
            float release = 1f / (rate * 0.060f);
            for (int i = 0; i < pcm.length; i++) {
                gain = gain > target ? Math.max(target, gain - attack) : Math.min(target, gain + release);
                pcm[i] = (short) (pcm[i] * gain);
            }
        }

        // A nearby phone can hear its own transmission directly from the
        // camera speaker. This loop bypasses the opposite audio stream.
        // A pure tone follows x[n-1] + x[n+1] = 2 cos(w) x[n]. Require a
        // loud, stable tone for 60 ms before limiting it, so short peaks pass.
        private boolean ringing(int samples) {
            if (size >= INITIAL && energy > size * 2400f * 2400f) {
                double power = 0, cross = 0, sides = 0;
                for (int i = size - INITIAL + 1; i < size - 1; i++) {
                    double center = window[i];
                    double neighbors = window[i - 1] + window[i + 1];
                    power += center * center;
                    cross += center * neighbors;
                    sides += neighbors * neighbors;
                }
                double coefficient = cross / power;
                if (Math.abs(coefficient) < 1.94 && sides - cross * coefficient < 0.04 * power) {
                    if (Math.abs(toneFrequency - coefficient) > 0.06) toneDuration = 0;
                    toneFrequency = (float) coefficient;
                    toneDuration = Math.min(480, toneDuration + samples);
                    return toneDuration == 480;
                }
            }
            toneDuration = 0;
            return false;
        }
    }
}

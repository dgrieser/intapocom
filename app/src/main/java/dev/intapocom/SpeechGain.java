package dev.intapocom;

// Raise quiet speech without clipping loud samples. G.711 A-law silence is ±8.
final class SpeechGain {
    private final float maximum;
    private float gain = 1;

    SpeechGain(float maximum) { this.maximum = maximum; }

    int apply(short[] pcm, int rate) {
        int peak = 0;
        for (short sample : pcm) peak = Math.max(peak, Math.abs((int) sample));
        float target = Math.min(maximum, 26000f / Math.max(1, peak));
        // Reduce immediately for a loud frame, then recover over about half a second.
        float end = Math.min(target, gain + maximum * pcm.length * 2f / rate);
        gain = Math.min(gain, end);
        float step = (end - gain) / Math.max(1, pcm.length);
        for (int i = 0; i < pcm.length; i++) {
            gain += step;
            if (Math.abs((int) pcm[i]) > 8) pcm[i] = (short) (pcm[i] * gain);
        }
        gain = end;
        return peak;
    }
}

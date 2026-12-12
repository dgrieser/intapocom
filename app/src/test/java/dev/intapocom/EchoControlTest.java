package dev.intapocom;

import org.junit.Test;
import java.util.Arrays;
import java.util.Random;

import static org.junit.Assert.*;

public class EchoControlTest {
    private final EchoControl echo = new EchoControl();
    private final Random random = new Random(20);

    private short[] signal(int count) {
        short[] pcm = new short[count];
        for (int i = 0; i < count; i++) {
            // Band-limited, nonperiodic signal with a varying envelope.
            double amplitude = 0.65 + 0.35 * Math.sin(i * 0.015);
            pcm[i] = (short) (amplitude * (random.nextInt(16000) - 8000)
                    + (i == 0 ? 0 : pcm[i - 1] * 0.72));
        }
        return pcm;
    }

    private static double energy(short[] pcm) {
        double power = 0;
        for (short sample : pcm) power += (double) sample * sample;
        return power;
    }

    @Test public void delayedCameraReturnWithCodecLossAndReflection() {
        try (var speaker = echo.new Speaker()) {
            short[] voice = signal(12480);
            double before = 0, after = 0;
            for (int i = 0; i < voice.length; i += 160) {
                echo.sent(Arrays.copyOfRange(voice, i, i + 160));
                if (i < 5600) continue;
                short[] returned = new short[160];
                for (int j = 0; j < returned.length; j++) {
                    int at = i + j - 5147;
                    short sample = (short) (-0.38 * voice[at] + 0.12 * voice[at - 17] + random.nextInt(80) - 40);
                    returned[j] = G711.decodeA(G711.encodeA(sample));
                }
                before += energy(returned);
                speaker.suppress(returned, 8000);
                after += energy(returned);
            }
            System.out.printf("Camera return reduction %.1f dB%n", 10 * Math.log10(before / after));
            assertTrue(after < before / 100);
        }
    }

    @Test public void removesPhoneFeedbackFromAnyActiveSpeaker() {
        var mic = echo.new Microphone();
        try (var a = echo.new Speaker(); var b = echo.new Speaker()) {
            short[] voice = signal(4800);
            a.played(signal(4800), 4800, 8000);
            b.played(voice, voice.length, 8000);
            short[] leak = Arrays.copyOfRange(voice, 2707, 2867);
            double before = energy(leak);
            mic.suppress(leak);
            assertTrue(energy(leak) < before / 10);
            b.close();
            short[] clean = Arrays.copyOfRange(voice, 2707, 2867);
            for (int i = 0; i < 4; i++) mic.suppress(clean.clone());
            assertUnchanged(mic, clean);
        }
    }

    @Test public void neverUsesDroppedPlaybackSamples() {
        try (var speaker = echo.new Speaker()) {
            short[] voice = signal(1600);
            speaker.played(voice, 400, 8000);
            assertUnchanged(echo.new Microphone(), Arrays.copyOfRange(voice, 800, 960));
        }
    }

    private static void assertUnchanged(EchoControl.Microphone mic, short[] voice) {
        short[] original = voice.clone();
        mic.suppress(voice);
        assertArrayEquals(original, voice);
    }

    @Test public void independentSpeechAndDoubleTalkPassThrough() {
        try (var speaker = echo.new Speaker()) {
            short[] caller = signal(8000);
            echo.sent(caller);
            double before = 0, after = 0;
            for (int i = 0; i < caller.length; i += 160) {
                short[] reply = signal(160);
                for (int j = 0; j < reply.length; j++) reply[j] += (short) (0.25 * caller[i+j]);
                before += energy(reply);
                speaker.suppress(reply, 8000);
                after += energy(reply);
            }
            System.out.printf("Double-talk level change %.2f dB%n", 10 * Math.log10(after / before));
            assertTrue(after > before * 0.94);
        }
    }

    @Test public void aSharedTwentyMillisecondSoundDoesNotCutAnIndependentReply() {
        try (var speaker = echo.new Speaker()) {
            short[] caller = signal(4000);
            echo.sent(caller);
            for (int i = 0; i < 3; i++) speaker.suppress(signal(160), 8000);
            short[] vowel = Arrays.copyOfRange(caller, 2000, 2160);
            short[] reply = vowel.clone();
            speaker.suppress(reply, 8000);
            assertArrayEquals(vowel, reply);
        }
    }

    @Test public void sameRoomFeedbackLimitedWithoutOppositeStream() {
        var mic = echo.new Microphone();
        try (var speaker = echo.new Speaker()) {
            for (int i = 0; i < 10; i++) {
                short[] tone = new short[160];
                for (int j = 0; j < tone.length; j++) {
                    tone[j] = (short) (12000 * Math.sin((i * 160 + j) * 2 * Math.PI * 1763 / 8000));
                }
                short[] original = tone.clone();
                mic.suppress(tone);
                if (i < 2) assertArrayEquals(original, tone);
                if (i > 3) assertTrue(energy(tone) < energy(original) / 100);
                // Ordinary listen-only playback must never suppress alerts.
                short[] alert = original.clone();
                speaker.suppress(alert, 8000);
                assertArrayEquals(original, alert);
            }
            for (int i = 0; i < 4; i++) mic.suppress(signal(160));
            assertUnchanged(mic, signal(160));
        }
    }

    @Test public void squealIsAttenuatedAtBothSampleRatesAndSplitBoundaries() {
        for (int rate : new int[]{8000, 16000}) {
            try (var speaker = echo.new Speaker()) {
                short[] tone = new short[160];
                for (int i = 0; i < tone.length; i++) tone[i] = (short) (20000 * Math.sin(i * Math.PI / 4));
                echo.sent(tone);
                double before = 0, after = 0;
                for (int start = 0; start < rate / 4; ) {
                    short[] frame = new short[start % 160 == 0 ? 137 : 23];
                    for (int i = 0; i < frame.length; i++) {
                        frame[i] = (short) (19000 * Math.sin((start + i) * 2 * Math.PI * 1000 / rate + 0.7));
                    }
                    before += energy(frame);
                    speaker.suppress(frame, rate);
                    after += energy(frame);
                    start += frame.length;
                }
                assertTrue("rate " + rate + " residual " + after / before, after < before * 0.06);
            }
        }
    }
}

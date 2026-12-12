package dev.intapocom;

import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.AudioEffect;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAudioEffect;
import org.robolectric.util.ReflectionHelpers;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class MicrophoneTest {
    @Test public void capturesWithoutPlatformEffects() throws Exception {
        assertFalse(AcousticEchoCanceler.isAvailable());
        try (TalkSession.Source source = TalkSession.ANDROID.microphone()) {
            AudioRecord mic = ReflectionHelpers.getField(source, "mic");
            assertEquals(MediaRecorder.AudioSource.MIC, mic.getAudioSource());
            assertEquals(160, source.read().length);
        }
    }

    @Test public void enablesAndReleasesPlatformEchoCanceler() {
        var effect = new AudioEffect.Descriptor();
        effect.type = AudioEffect.EFFECT_TYPE_AEC;
        ShadowAudioEffect.addEffect(effect);
        assertTrue(AcousticEchoCanceler.isAvailable());
        try (TalkSession.Source source = TalkSession.ANDROID.microphone()) {
            AudioRecord mic = ReflectionHelpers.getField(source, "mic");
            assertEquals(MediaRecorder.AudioSource.VOICE_COMMUNICATION, mic.getAudioSource());
            AcousticEchoCanceler echo = ReflectionHelpers.getField(source, "echo");
            assertTrue(echo.getEnabled());
        }
        assertTrue(ShadowAudioEffect.getAudioEffects().isEmpty());
    }
}

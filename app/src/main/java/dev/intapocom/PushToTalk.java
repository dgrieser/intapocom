package dev.intapocom;

import android.annotation.SuppressLint;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.audiofx.AcousticEchoCanceler;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

// Owned only by the visible activity. Each press gets a fresh, cancellable connection.
final class PushToTalk {
    private final Tapo socket = new Tapo();
    private final CompletableFuture<Void> connection = new CompletableFuture<>();
    private volatile boolean stopped;
    volatile boolean sending;

    void start(Camera camera, Consumer<String> failure) {
        new Thread(() -> {
            try {
                socket.open(camera, true);
                connection.complete(null);
            } catch (Exception e) {
                connection.completeExceptionally(e);
            }
        }, "tapo-talk").start();
        new Thread(() -> {
            try {
                capture();
            } catch (ExecutionException e) {
                if (!stopped) failure.accept(e.getCause() instanceof Tapo.Rejected
                        ? e.getCause().getMessage() : "Cannot reach camera");
            } catch (Exception e) {
                if (!stopped) failure.accept(sending ? "Talk disconnected" : "Microphone unavailable");
            } finally {
                stop();
            }
        }, "tapo-mic").start();
    }

    @SuppressLint("MissingPermission") // Checked by MainActivity before starting.
    private void capture() throws Exception {
        if (stopped) return;
        int rate = 8000;
        int minimum = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        AudioRecord mic = new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, rate,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(minimum, rate));
        AcousticEchoCanceler echo = null;
        try {
            if (AcousticEchoCanceler.isAvailable()) {
                echo = AcousticEchoCanceler.create(mic.getAudioSessionId());
                if (echo != null) echo.setEnabled(true);
            }
            if (stopped) return;
            mic.startRecording();
            if (mic.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) throw new IOException();
            // The mic buffer holds the first syllable while authentication finishes.
            connection.get();
            short[] samples = new short[TalkPackets.SAMPLES];
            while (!stopped) {
                int read = mic.read(samples, 0, samples.length);
                if (read != samples.length) throw new IOException();
                if (stopped) return;
                socket.send(samples);
                sending = true;
            }
        } finally {
            if (echo != null) echo.release();
            mic.release();
        }
    }

    void stop() {
        stopped = true;
        connection.cancel(false);
        socket.close();
    }
}

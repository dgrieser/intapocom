package dev.intapocom;

import android.annotation.SuppressLint;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.audiofx.AcousticEchoCanceler;

import java.io.IOException;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.function.BiConsumer;

// One sender per camera. A press owns the microphone, never the network connection.
final class TalkSession implements AutoCloseable {
    interface Transport extends AutoCloseable {
        void open(Camera camera, boolean talk) throws Exception;
        void send(short[] samples) throws IOException;
        @Override void close();
    }

    interface Source extends AutoCloseable {
        short[] read() throws IOException;
        @Override void close();
    }

    interface Factory {
        Transport connect();
        Source microphone();
    }

    static final Factory ANDROID = new Factory() {
        public Transport connect() { return new Tapo(); }
        public Source microphone() { return new Microphone(); }
    };

    private record Frame(long press, short[] samples) {}
    private final Camera camera;
    private final Factory factory;
    private final BiConsumer<TalkSession, String> failure;
    // Keep at most 800 ms of initial speech while the camera authenticates.
    private final ArrayBlockingQueue<Frame> pending = new ArrayBlockingQueue<>(40);
    private final Thread sender = new Thread(this::transmit, "tapo-talk");
    private final Thread recorder = new Thread(this::capture, "tapo-mic");
    private volatile Transport current;
    private volatile boolean closed;
    private volatile long active;
    private volatile long writeStarted;
    private long sequence;
    volatile boolean sending;
    volatile boolean retrying;

    TalkSession(Camera camera, Factory factory, BiConsumer<TalkSession, String> failure) {
        this.camera = camera;
        this.factory = factory;
        this.failure = failure;
    }

    synchronized void start() {
        if (closed || active != 0) return;
        active = ++sequence;
        if (sequence == 1) {
            sender.start();
            recorder.start();
        }
        notifyAll();
    }

    synchronized void pause() {
        active = 0;
        pending.clear();
        sending = false;
    }

    private synchronized long awaitPress() throws InterruptedException {
        while (!closed && active == 0) wait();
        return active;
    }

    private void capture() {
        try {
            while (!closed) {
                long press = awaitPress();
                if (closed) return;
                try (Source mic = factory.microphone()) {
                    while (active == press) {
                        Frame frame = new Frame(press, mic.read());
                        if (active != press) break;
                        // Socket read timeouts do not cover blocked writes on a lost Wi-Fi link.
                        long since = writeStarted;
                        Transport transport = current;
                        if (since != 0 && transport != null && System.nanoTime() - since > 1_500_000_000L) {
                            transport.close();
                        }
                        if (!pending.offer(frame)) {
                            pending.poll();
                            pending.offer(frame);
                        }
                    }
                }
            }
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            fail("Microphone unavailable");
        }
    }

    private void transmit() {
        int delay = 200;
        try {
            while (!closed) {
                awaitPress();
                if (closed) return;
                try (Transport transport = factory.connect()) {
                    current = transport;
                    if (closed) return;
                    transport.open(camera, true);
                    while (!closed) {
                        Frame frame = pending.take();
                        if (frame.press != active) continue;
                        writeStarted = System.nanoTime();
                        try {
                            transport.send(frame.samples);
                        } finally {
                            writeStarted = 0;
                        }
                        sending = active == frame.press;
                        retrying = false;
                        delay = 200;
                    }
                } catch (Tapo.Rejected e) {
                    fail(e.getMessage());
                    return;
                } catch (InterruptedException stopped) {
                    return;
                } catch (Exception e) {
                    if (closed) return;
                    sending = false;
                    retrying = true;
                    pending.clear();
                    Thread.sleep(delay);
                    delay = Math.min(2000, delay * 2);
                }
            }
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
    }

    private synchronized void fail(String message) {
        if (closed) return;
        close();
        failure.accept(this, message);
    }

    @Override public synchronized void close() {
        if (closed) return;
        closed = true;
        pause();
        sender.interrupt();
        recorder.interrupt();
        Transport transport = current;
        if (transport != null) transport.close();
    }

    private static final class Microphone implements Source {
        private final AudioRecord mic;
        private AcousticEchoCanceler echo;

        @SuppressLint("MissingPermission") // Checked by MainActivity before starting.
        Microphone() {
            int min = AudioRecord.getMinBufferSize(8000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            mic = new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, 8000,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 3200));
            try {
                if (AcousticEchoCanceler.isAvailable()) {
                    echo = AcousticEchoCanceler.create(mic.getAudioSessionId());
                    if (echo != null) echo.setEnabled(true);
                }
                mic.startRecording();
                if (mic.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
                    throw new IllegalStateException("Recording failed");
                }
            } catch (RuntimeException e) {
                close();
                throw e;
            }
        }

        public short[] read() throws IOException {
            short[] samples = new short[TalkPackets.SAMPLES];
            int offset = 0;
            while (offset < samples.length) {
                int n = mic.read(samples, offset, samples.length - offset);
                if (n <= 0) throw new IOException("Recording interrupted");
                offset += n;
            }
            return samples;
        }

        public void close() {
            if (echo != null) echo.release();
            mic.release();
        }
    }
}

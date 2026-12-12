package dev.intapocom;

import android.annotation.SuppressLint;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.audiofx.AcousticEchoCanceler;

import java.io.IOException;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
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
        public Source microphone() { return Microphone.open(); }
    };

    private record Frame(long press, short[] samples) {}
    private final Camera camera;
    private final Factory factory;
    private final EchoControl echoControl;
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
    private volatile long lastVoice;
    private volatile long lastFrame;
    private volatile String retryMessage = "Retrying talk";

    String micStatus() {
        if (!sending) return retrying ? retryMessage : "Connecting mic";
        long now = System.nanoTime();
        if (now - lastFrame > 1_500_000_000L) return "Mic stalled";
        if (now - lastVoice > 2_000_000_000L) return "Mic quiet";
        return "Mic live";
    }

    TalkSession(Camera camera, Factory factory, EchoControl echoControl, BiConsumer<TalkSession, String> failure) {
        this.camera = camera;
        this.factory = factory;
        this.echoControl = echoControl;
        this.failure = failure;
    }

    synchronized void start() {
        if (closed || active != 0) return;
        lastVoice = lastFrame = System.nanoTime();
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
                    SpeechGain gain = new SpeechGain(3);
                    EchoControl.Microphone filter = echoControl.new Microphone();
                    while (active == press) {
                        Frame frame = new Frame(press, mic.read());
                        if (active != press) break;
                        lastFrame = System.nanoTime();
                        if (gain.apply(frame.samples, 8000) > 80) lastVoice = lastFrame;
                        filter.suppress(frame.samples);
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
                    long lastWrite = 0;
                    while (!closed) {
                        Frame frame = pending.take();
                        if (frame.press != active) continue;
                        // Authentication can leave a burst of speech queued. Pace the backlog
                        // so the camera gets a steady stream and can catch up to real time.
                        long wait = 16_000_000L - (System.nanoTime() - lastWrite);
                        if (lastWrite != 0 && wait > 0) TimeUnit.NANOSECONDS.sleep(wait);
                        if (closed || frame.press != active) continue;
                        lastWrite = writeStarted = System.nanoTime();
                        try {
                            transport.send(frame.samples);
                            echoControl.sent(frame.samples);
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
                    retryMessage = e instanceof Tapo.Unavailable ? "Talk busy · retrying" : "Talk lost · retrying";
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

        static Microphone open() {
            try {
                if (AcousticEchoCanceler.isAvailable()) {
                    // Some phones expose AEC only on the voice capture path.
                    return new Microphone(MediaRecorder.AudioSource.VOICE_COMMUNICATION);
                }
            } catch (RuntimeException unavailable) {
                // Keep the ordinary recording path and software filter available.
            }
            return new Microphone(MediaRecorder.AudioSource.MIC);
        }

        @SuppressLint("MissingPermission") // Checked by MainActivity before starting.
        private Microphone(int source) {
            int min = AudioRecord.getMinBufferSize(8000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            mic = new AudioRecord(source, 8000,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 3200));
            try {
                if (source == MediaRecorder.AudioSource.VOICE_COMMUNICATION) {
                    echo = AcousticEchoCanceler.create(mic.getAudioSessionId());
                    if (echo != null && !echo.getEnabled()) echo.setEnabled(true);
                    if (echo == null || !echo.getEnabled()) throw new IllegalStateException("AEC unavailable");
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
            try {
                if (echo != null) echo.release();
            } finally {
                mic.release();
            }
        }
    }
}

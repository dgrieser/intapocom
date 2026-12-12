package dev.intapocom;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Binder;
import android.os.IBinder;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

public final class IntercomService extends Service {
    interface NetworkOwner {
        void requestWifi();
        void releaseWifi();
    }

    private static final String STOP = "dev.intapocom.STOP";
    private static final String CHANNEL = "listen";
    private final Map<String, Receiver> active = new HashMap<>();
    final EchoControl echo = new EchoControl();
    private final LocalBinder binder = new LocalBinder();
    private boolean running;
    Runnable onStopAll;

    final class LocalBinder extends Binder {
        IntercomService service() { return IntercomService.this; }
    }

    @Override public IBinder onBind(Intent intent) { return binder; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && STOP.equals(intent.getAction())) stopAll();
        if (!running) stopSelf();
        return START_NOT_STICKY;
    }

    @Override public void onCreate() {
        super.onCreate();
        if (getApplication() instanceof NetworkOwner owner) owner.requestWifi();
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL, "Listening", NotificationManager.IMPORTANCE_LOW));
    }

    private void foreground() {
        int flags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), flags);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, IntercomService.class).setAction(STOP), flags);
        Notification notification = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.wave).setContentTitle("Intapocom")
                .setContentText("Listening enabled for " + active.size() + (active.size() == 1 ? " camera" : " cameras"))
                .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
                .addAction(new Notification.Action.Builder(null, "Stop all", stop).build()).build();
        startForeground(1, notification);
    }

    int count() { return active.size(); }
    Receiver receiver(String id) { return active.get(id); }

    void listen(Camera camera) {
        Receiver existing = active.get(camera.id);
        if (existing != null && !existing.retryable) return;
        if (existing != null) existing.cancel();
        Receiver receiver = new Receiver(camera, echo);
        active.put(camera.id, receiver);
        if (!running) {
            startService(new Intent(this, IntercomService.class));
            running = true;
        }
        foreground();
        receiver.worker.start();
    }

    void forget(String id) {
        Receiver receiver = active.remove(id);
        if (receiver == null) return;
        receiver.cancel();
        if (active.isEmpty()) stopAll();
        else foreground();
    }

    void stopAll() {
        if (onStopAll != null) onStopAll.run();
        for (Receiver receiver : active.values()) receiver.cancel();
        active.clear();
        running = false;
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override public void onTaskRemoved(Intent intent) { stopAll(); }

    @Override public void onDestroy() {
        stopAll();
        if (getApplication() instanceof NetworkOwner owner) owner.releaseWifi();
        super.onDestroy();
    }

    static final class Receiver implements Runnable {
        private final Camera camera;
        private final EchoControl.Speaker speaker;
        private volatile boolean cancelled;
        private volatile Tapo stream;
        private final Thread worker = new Thread(this, "tapo-listen");
        volatile boolean live;
        volatile boolean retryable;
        volatile String status = "Connecting audio…";
        private final SpeechGain gain = new SpeechGain(6);
        private long retryPlaybackAt;
        private volatile long lastSampleAt;
        volatile int level;
        private AudioTrack output;
        private int rate;

        Receiver(Camera camera, EchoControl echo) {
            this.camera = camera;
            speaker = echo.new Speaker();
        }

        void cancel() {
            cancelled = true;
            Tapo current = stream;
            if (current != null) current.close();
            worker.interrupt();
        }

        @Override public void run() {
            try (speaker) {
                listenLoop();
            }
        }

        private void listenLoop() {
            int delay = 250;
            while (!cancelled) {
                try (Tapo tapo = new Tapo()) {
                    stream = tapo;
                    if (cancelled) return;
                    tapo.open(camera, false);
                    tapo.listen(this::play);
                } catch (Tapo.Rejected e) {
                    retryable = true;
                    status = e.getMessage();
                    return;
                } catch (Exception e) {
                    if (live) delay = 250;
                    retryable = true;
                    status = receiveError(e);
                } finally {
                    live = false;
                    level = 0;
                    releaseOutput();
                }
                if (cancelled) return;
                try { Thread.sleep(delay); } catch (InterruptedException stopped) { return; }
                delay = Math.min(5000, delay * 2);
            }
        }

        static String receiveError(Exception e) {
            if (e instanceof Tapo.Unavailable busy) {
                return busy.code == 0 ? "Camera audio busy · retrying" : "Audio refused (" + busy.code + ") · retrying";
            }
            if (e instanceof java.net.SocketTimeoutException) return "Audio timed out · retrying";
            if (e instanceof java.security.GeneralSecurityException) return "Audio decryption failed · retrying";
            if (e instanceof java.net.UnknownHostException || e instanceof java.net.ConnectException
                    || e instanceof java.net.NoRouteToHostException) return "Camera unreachable · retrying";
            if (e instanceof java.net.SocketException || e instanceof java.io.EOFException) {
                return "Audio disconnected · retrying";
            }
            return "Audio stream error · retrying";
        }

        String listeningStatus() {
            if (live && System.nanoTime() - lastSampleAt > 1_000_000_000L) return "Waiting for camera audio…";
            return status;
        }

        private void releaseOutput() {
            AudioTrack track = output;
            output = null;
            if (track != null) track.release();
        }

        private void startOutput(int sampleRate) {
            releaseOutput();
            rate = sampleRate;
            int min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
            // Use the ordinary media mixer. Low-latency output can require a device-native sample rate.
            output = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    .setAudioFormat(new AudioFormat.Builder().setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).build())
                    .setBufferSizeInBytes(Math.max(min, rate * 2 * 160 / 1000)).build();
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                output.setStartThresholdInFrames(rate * 60 / 1000);
            }
            output.play();
        }

        private void play(short[] pcm, int sampleRate) throws IOException {
            if (cancelled) throw new IOException("Stopped");
            lastSampleAt = System.nanoTime();
            retryable = false;
            level = Math.max(gain.apply(pcm, sampleRate), level * 9 / 10);
            if (lastSampleAt < retryPlaybackAt) return;
            try {
                if (output == null || rate != sampleRate) startOutput(sampleRate);
                speaker.suppress(pcm, sampleRate);
                // The device can deliver a backlog in a burst after talk closes. Let
                // AudioTrack keep its already queued speech, and skip only the overflow.
                int written = output.write(pcm, 0, pcm.length, AudioTrack.WRITE_NON_BLOCKING);
                if (written < 0) throw new IllegalStateException("Output failed");
                speaker.played(pcm, written, sampleRate);
                live = true;
                status = "Listening";
            } catch (RuntimeException e) {
                // A failed phone audio route must not tear down the camera connection.
                live = false;
                status = "Phone playback failed · retrying";
                retryPlaybackAt = System.nanoTime() + 750_000_000L;
                releaseOutput();
            }
        }
    }
}

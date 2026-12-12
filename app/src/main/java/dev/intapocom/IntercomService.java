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
    private static final String STOP = "dev.intapocom.STOP";
    private static final String CHANNEL = "listen";
    private final Map<String, Receiver> active = new HashMap<>();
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
        Receiver receiver = new Receiver(camera);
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
        super.onDestroy();
    }

    static final class Receiver implements Runnable {
        private final Camera camera;
        private volatile boolean cancelled;
        private volatile Tapo stream;
        private final Thread worker = new Thread(this, "tapo-listen");
        volatile boolean live;
        volatile boolean retryable;
        volatile String status = "Connecting…";
        volatile int level;
        private AudioTrack output;
        private int rate;

        Receiver(Camera camera) { this.camera = camera; }

        void cancel() {
            cancelled = true;
            Tapo current = stream;
            if (current != null) current.close();
            worker.interrupt();
        }

        @Override public void run() {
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
                    status = "Reconnecting…";
                } finally {
                    live = false;
                    level = 0;
                    if (output != null) {
                        output.release();
                        output = null;
                    }
                }
                if (cancelled) return;
                try { Thread.sleep(delay); } catch (InterruptedException stopped) { return; }
                delay = Math.min(5000, delay * 2);
            }
        }

        private void play(short[] pcm, int sampleRate) throws IOException {
            if (cancelled) throw new IOException("Stopped");
            if (output == null || rate != sampleRate) {
                if (output != null) output.release();
                rate = sampleRate;
                int min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
                output = new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                        .setAudioFormat(new AudioFormat.Builder().setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).build())
                        .setBufferSizeInBytes(Math.max(min, rate / 6))
                        .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY).build();
                output.play();
                status = "Listening";
                retryable = false;
                live = true;
            }
            int peak = 0;
            for (short sample : pcm) peak = Math.max(peak, Math.abs((int) sample));
            level = Math.max(peak, level * 9 / 10);
            if (output.write(pcm, 0, pcm.length) != pcm.length) throw new IOException("Playback failed");
        }
    }
}

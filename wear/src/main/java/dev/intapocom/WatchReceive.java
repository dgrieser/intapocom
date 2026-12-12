package dev.intapocom;

import android.os.Handler;
import android.os.Looper;
import android.widget.TextView;

import com.google.android.gms.wearable.MessageClient;
import com.google.android.gms.wearable.MessageEvent;
import com.google.android.gms.wearable.Wearable;

import java.io.ByteArrayInputStream;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Locale;
import java.util.function.Consumer;

// Foreground-only enrollment. No background listener or persistent DataItem.
final class WatchReceive implements MessageClient.OnMessageReceivedListener, AutoCloseable {
    private final MainActivity ui;
    private final TextView code, status;
    private final Consumer<Backup.Settings> review;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final char[] password = String.format(Locale.ROOT, "%08d", new SecureRandom().nextInt(100_000_000)).toCharArray();
    private MessageClient client;
    private boolean closed, busy;
    private int failures;

    WatchReceive(MainActivity ui, TextView code, TextView status, Consumer<Backup.Settings> review) {
        this.ui = ui;
        this.code = code;
        this.status = status;
        this.review = review;
    }

    void start() {
        client = Wearable.getMessageClient(ui);
        client.addListener(this).addOnSuccessListener(ignored -> {
            if (closed) return;
            code.setText(password, 0, password.length);
        }).addOnFailureListener(error -> {
            if (!closed) expire("Pair your phone and check Google Play services.");
        });
        handler.postDelayed(() -> expire("Code expired. Go back and try again."), 120_000);
    }

    @Override public void onMessageReceived(MessageEvent message) {
        if (!Backup.WATCH_PATH.equals(message.getPath()) || closed || busy || !ui.visible) return;
        byte[] bytes = message.getData();
        if (bytes == null || bytes.length > Backup.MESSAGE_LIMIT) return;
        busy = true;
        status.setText(R.string.checking);
        char[] secret = password.clone();
        new Thread(() -> {
            try {
                var decoded = Backup.decrypt(new ByteArrayInputStream(bytes), secret);
                handler.post(() -> {
                    if (closed) return;
                    close();
                    review.accept(decoded);
                });
            } catch (Exception invalid) {
                handler.post(() -> {
                    if (closed) return;
                    busy = false;
                    if (++failures >= 3) expire("Too many tries. Start again.");
                    else status.setText(R.string.watch_retry);
                });
            } finally {
                Arrays.fill(secret, (char) 0);
            }
        }, "watch-receive").start();
    }

    private void expire(String reason) {
        close();
        status.setText(reason);
        ui.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        handler.removeCallbacksAndMessages(null);
        if (client != null) client.removeListener(this);
        code.setText("");
        Arrays.fill(password, (char) 0);
    }
}

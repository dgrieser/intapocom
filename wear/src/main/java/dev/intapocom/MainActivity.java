package dev.intapocom;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

// Rooms are selected on a scrolling list. Transmission requires a separate,
// stationary control so scrolling the list can never open the microphone.
public final class MainActivity extends IntercomActivity {
    private int width, height;
    private ScrollView scroll;
    private LinearLayout body;
    private boolean home;
    private Button stop, speak;
    private TextView status;
    private LevelMeter level;
    private List<Camera> targets;
    private Tapo checking;
    private WatchReceive receiving;

    @Override void initialize(Bundle state) {
        width = getResources().getConfiguration().screenWidthDp;
        height = getResources().getConfiguration().screenHeightDp;
        getWindow().setStatusBarColor(Color.BLACK);
        getWindow().setDecorFitsSystemWindows(false);
        home();
        if (state == null) shortcut(getIntent());
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (body != null) shortcut(intent);
    }

    private void shortcut(Intent intent) {
        String id = intent.getStringExtra(RoomTile.ROOM);
        if (id != null) {
            for (Camera c : cameras) {
                if (id.equals(c.id)) {
                    intercom(Collections.singletonList(c));
                    return;
                }
            }
            home();
            toast("Room no longer available");
            return;
        }

        String choice = intent.getStringExtra(RoomTile.PICK);
        if (choice == null) return;
        for (int i = 0; i < RoomTile.SLOTS.size(); i++) {
            if (choice.equals(String.valueOf(i))) {
                pickTile(i);
                return;
            }
        }
    }

    private void pickTile(int slot) {
        if (cameras.isEmpty()) {
            home();
            toast("Add or receive cameras first");
            return;
        }
        page(false);
        text("Intapocom " + (slot + 1), 16, WHITE);
        for (Camera c : cameras) {
            action(c.name, () -> {
                RoomTile.assign(this, slot, c);
                toast("Tile updated");
                finish();
            });
        }
        action("All rooms", this::home);
    }

    private boolean wifi() {
        return !(getApplication() instanceof WatchApp app) || app.ready();
    }

    @Override void back() {
        if (home) finish();
        else home();
    }

    @Override void restored() { RoomTile.update(this); home(); }

    private void cancelSetup() {
        if (checking != null) checking.close();
        checking = null;
        if (receiving != null) receiving.close();
        receiving = null;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    @Override protected void onPause() {
        if (receiving != null) home();
        super.onPause();
    }

    @Override protected void onDestroy() {
        cancelSetup();
        super.onDestroy();
    }

    private void page(boolean isHome) {
        endLine();
        cancelSetup();
        home = isHome;
        editing = false;
        targets = null;
        status = null;
        level = null;
        stop = speak = null;
        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setBackgroundColor(Color.BLACK);
        scroll.setFillViewport(true);
        body = column();
        body.setGravity(Gravity.CENTER);
        pad(body, width / 10, height / 7, width / 10, height / 7);
        scroll.addView(body);
        setContentView(scroll);
    }

    @Override public boolean onGenericMotionEvent(MotionEvent event) {
        if (event.isFromSource(InputDevice.SOURCE_ROTARY_ENCODER)
                && event.getAction() == MotionEvent.ACTION_SCROLL && scroll != null) {
            scroll.scrollBy(0, Math.round(-event.getAxisValue(MotionEvent.AXIS_SCROLL) * dp(34)));
            return true;
        }
        return super.onGenericMotionEvent(event);
    }

    private TextView text(String value, int size, int color) {
        TextView view = label(value, size, color, size >= 15);
        view.setGravity(Gravity.CENTER);
        pad(view, 4, 3, 4, 3);
        body.addView(view, FILL, WRAP);
        return view;
    }

    private Button chip(String caption, int fill, int ink, Runnable action) {
        Button b = button(caption, fill, ink);
        b.setTextSize(14);
        b.setMaxLines(2);
        b.setEllipsize(TextUtils.TruncateAt.END);
        b.setMinWidth(0);
        b.setMinHeight(0);
        pad(b, 7, 0, 7, 0);
        b.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(FILL, dp(48));
        lp.topMargin = dp(5);
        body.addView(b, lp);
        return b;
    }

    private Button action(String label, Runnable task) { return chip(label, CARD, WHITE, task); }

    private void addStop() {
        stop = chip("Stop all", 0xff402125, CORAL, () -> {
            if (service != null) service.stopAll();
            refresh();
        });
    }

    private void home() {
        page(true);
        pad(body, width / 10, height / 12, width / 10, height / 7);
        LinearLayout heading = row();
        heading.setGravity(Gravity.CENTER);
        heading.addView(glyphs.icon(this, "audio-lines", 17, MINT), dp(23), dp(22));
        TextView brand = label("Intapocom", 16, WHITE, true);
        pad(brand, 4, 0, 0, 0);
        heading.addView(brand);
        body.addView(heading, FILL, dp(24));
        if (!cameras.isEmpty()) {
            status = text("", 12, MUTED);
            addStop();
            for (Camera c : cameras) {
                int color = c.style.color();
                int ink = Color.luminance(color) > .21 ? 0xff0c1721 : WHITE;
                LinearLayout row = row();
                row.setGravity(Gravity.CENTER);
                row.setBackground(ripple(color));
                row.setContentDescription("Talk to " + c.name);
                row.setFocusable(true);
                pad(row, 10, 0, 10, 0);
                if (c.style.display() != TileStyle.Display.TITLE) {
                    row.addView(glyphs.icon(this, c.style.glyph(), 23, ink), dp(28), dp(30));
                }
                if (c.style.display() != TileStyle.Display.GLYPH) {
                    TextView title = label(c.name, 15, ink, true);
                    title.setMaxLines(2);
                    title.setGravity(Gravity.CENTER);
                    title.setEllipsize(TextUtils.TruncateAt.END);
                    pad(title, 5, 0, 5, 0);
                    row.addView(title, stretch());
                }
                row.setOnClickListener(v -> intercom(Collections.singletonList(c)));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(FILL, dp(46));
                lp.topMargin = dp(6);
                body.addView(row, lp);
            }
            if (cameras.size() > 1) action("Group talk", this::group);
            chip(openLine ? "Mode · Open line" : "Mode · Hold", CARD, MINT, this::mode);
        } else text("Set up your cameras", 13, MUTED);
        chip("Receive from phone", CARD, MINT, this::receive);
        action("Add camera", () -> setup(null));
        if (!cameras.isEmpty()) action("Edit cameras", this::manage);
        action("Wi-Fi settings", this::wifiSettings);
        refresh();
    }

    private void mode() {
        page(false);
        text("Talk mode", 17, WHITE);
        action("Push to talk", () -> choose(false));
        action("Open line", () -> choose(true));
        action("Back", this::home);
    }

    private void choose(boolean line) {
        openLine = line;
        store.display(meter, openLine);
        home();
    }

    private void group() {
        page(false);
        text("Group talk", 17, WHITE);
        List<Camera> selected = new ArrayList<>();
        Button ready = chip("All cameras", MINT, INK,
                () -> intercom(new ArrayList<>(selected.isEmpty() ? cameras : selected)));
        for (Camera c : cameras) {
            LinearLayout item = row();
            item.setFocusable(true);
            item.setBackground(ripple(CARD));
            pad(item, 10, 0, 10, 0);
            BroadcastMark mark = new BroadcastMark(18, MINT, INK);
            item.addView(mark.view, dp(28), dp(28));
            TextView title = label(c.name, 14, WHITE, true);
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            pad(title, 8, 0, 0, 0);
            item.addView(title, stretch());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(FILL, dp(48));
            lp.topMargin = dp(5);
            body.addView(item, lp);
            item.setOnClickListener(v -> {
                if (!selected.remove(c)) selected.add(c);
                boolean on = selected.contains(c);
                item.setSelected(on);
                item.setBackground(ripple(on ? 0xff244745 : CARD));
                title.setTextColor(on ? MINT : WHITE);
                mark.setChecked(on);
                ready.setText(selected.isEmpty() ? "All cameras" : "Use selected (" + selected.size() + ")");
            });
        }
        action("Back", this::home);
    }

    private void intercom(List<Camera> rooms) {
        page(false);
        targets = rooms;
        Camera first = rooms.get(0);
        String title = rooms.size() == 1 ? first.name : rooms.size() + " cameras";
        int fill = rooms.size() == 1 ? first.style.color() : MINT;
        pad(body, width / 10, 8, width / 10, 16);
        TextView back = text("‹  " + title, 15, WHITE);
        back.setMaxLines(1);
        back.setEllipsize(TextUtils.TruncateAt.END);
        back.setContentDescription("Back to cameras");
        back.setOnClickListener(v -> home());
        back.setLayoutParams(new LinearLayout.LayoutParams(dp(width * 60 / 100), dp(34)));
        status = text("", 12, MUTED);
        status.setMaxLines(2);
        speak = chip("", fill, Color.luminance(fill) > .21 ? 0xff0c1721 : WHITE, () -> {});
        speak.setTextSize(17);
        speak.getLayoutParams().height = dp(Math.max(52, Math.min(76, height - 147)));
        bindTalk(speak, rooms);
        level = new LevelMeter(this, meter, MINT);
        body.addView(level, dp(80), dp(18));
        addStop();
        stop.setLayoutParams(new LinearLayout.LayoutParams(dp(width * 50 / 100), dp(40)));
        refresh();
    }

    @Override void refresh() {
        if (held != null && !wifi()) { endLine(); return; }
        int count = service == null ? 0 : service.count();
        if (stop != null) {
            stop.setEnabled(count > 0);
            stop.setAlpha(count > 0 ? 1f : .45f);
            stop.setVisibility(home && count == 0 ? View.GONE : View.VISIBLE);
        }
        if (status == null) return;
        String note = count == 0 ? "Ready" : count + " listening";
        if (targets != null) {
            if (count != 0) note = "Ready";
            boolean live = held != null;
            String caption = openLine ? (live ? "Close line" : "Open line") : (live ? "Talking…" : "Hold to talk");
            if (!caption.contentEquals(speak.getText())) speak.setText(caption);
            speak.setEnabled(service != null && wifi());
            speak.setAlpha(speak.isEnabled() ? 1f : .5f);
            int peak = -1, listening = 0;
            for (Camera c : targets) {
                var rx = service == null ? null : service.receiver(c.id);
                if (rx == null) continue;
                note = rx.listeningStatus();
                if (rx.live) {
                    peak = Math.max(peak, rx.level);
                    listening++;
                }
            }
            if (targets.size() > 1 && listening > 0) note = listening + " listening";
            level.level(peak);
            if (live) note = targets.size() == 1 ? talk.micStatus()
                    : talk.sendingCount() + " of " + targets.size() + " live";
        }
        if (!wifi()) note = "Waiting for Wi-Fi";
        if (!note.contentEquals(status.getText())) status.setText(note);
        status.setTextColor(held == null ? MUTED : MINT);
    }

    private void wifiSettings() {
        try {
            startActivity(new Intent("com.google.android.clockwork.settings.connectivity.wifi.ADD_NETWORK_SETTINGS"));
        } catch (RuntimeException unavailable) {
            toast("Open Settings and connect to your camera Wi-Fi");
        }
    }

    private void receive() {
        page(false);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_SECURE);
        text("Watch code", 15, WHITE);
        TextView code = text("Connecting…", 22, MINT);
        TextView instructions = text("On your phone, tap the pencil, then Watch.", 13, MUTED);
        action("Cancel", this::home);
        receiving = new WatchReceive(this, code, instructions, this::review);
        receiving.start();
    }

    private void review(Backup.Settings settings) {
        page(false);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        text("Replace cameras?", 16, WHITE);
        text("Stops audio and replaces all settings.", 13, MUTED);
        for (Camera c : settings.cameras()) text(c.name + "\n" + c.host, 13, WHITE);
        chip("Restore", MINT, INK, () -> restore(settings));
        action("Cancel", this::home);
    }

    private void manage() {
        page(false);
        text("Edit cameras", 16, WHITE);
        for (Camera c : cameras) action(c.name, () -> setup(c));
        action("Back", this::home);
    }

    // Optional manual setup for sideloaded, unpaired watches. Tapo LAN login requires a password.
    @android.annotation.SuppressLint("WearPasswordInput")
    private void setup(Camera original) {
        page(false);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        editing = true;
        text(original == null ? "Add camera" : "Edit camera", 17, WHITE);
        EditText name = field(body, "Name", "Kitchen", InputType.TYPE_CLASS_TEXT);
        EditText host = field(body, "IP or hostname", "IP address",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        EditText password = field(body, "Tapo password", original == null ? "Password" : "Blank to keep",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setSaveEnabled(false);
        password.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        if (original != null) {
            name.setText(original.name);
            host.setText(original.host);
        }
        Button save = chip("Test & save", MINT, INK, () -> {});
        save.setOnClickListener(v -> {
            String title = name.getText().toString().trim();
            String address = host.getText().toString().trim();
            String pass = password.getText().toString();
            if (title.isEmpty()) { toast("Enter a name"); return; }
            if (!Camera.validHost(address)) { toast("Check the camera address"); return; }
            for (Camera c : cameras) {
                if (c != original && c.host.equalsIgnoreCase(address)) { toast("Camera already added"); return; }
            }
            if (pass.isEmpty() && original != null && address.equalsIgnoreCase(original.host)) pass = original.password;
            if (pass.isEmpty()) { toast("Enter the Tapo password"); return; }
            if (!wifi()) { toast("Connect watch to camera Wi-Fi"); return; }
            Camera item = new Camera(original == null ? UUID.randomUUID().toString() : original.id,
                    title, address, pass, original == null ? TileStyle.initial(cameras.size()) : original.style);
            Tapo connection = new Tapo();
            checking = connection;
            for (View field : new View[]{save, name, host, password}) field.setEnabled(false);
            save.setText(R.string.checking);
            new Thread(() -> {
                boolean valid = false;
                try (connection) {
                    connection.checkLogin(item);
                    valid = true;
                } catch (Exception unavailable) { /* Report on the watch. */ }
                boolean ok = valid;
                runOnUiThread(() -> {
                    if (checking != connection || isDestroyed() || isFinishing()) return;
                    checking = null;
                    for (View field : new View[]{save, name, host, password}) field.setEnabled(true);
                    save.setText(R.string.test_and_save);
                    if (ok) change(original, item);
                    else toast("Check Wi-Fi, camera address and password");
                });
            }, "watch-login").start();
        });
        if (original != null) chip("Remove", CARD, CORAL, () -> {
            page(false);
            text("Remove " + original.name + "?", 16, WHITE);
            chip("Remove", CARD, CORAL, () -> change(original, null));
            action("Cancel", this::home);
        });
        action("Cancel", this::home);
    }

    private void change(Camera old, Camera replacement) {
        List<Camera> updated = new ArrayList<>(cameras);
        if (old == null) updated.add(replacement);
        else if (replacement == null) updated.remove(old);
        else updated.set(updated.indexOf(old), replacement);
        try {
            store.save(updated);
        } catch (Exception e) {
            toast("Couldn’t save camera");
            return;
        }
        if (old != null && service != null) service.forget(old.id);
        cameras = updated;
        RoomTile.update(this);
        home();
        if (old == null && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) permissions();
    }

    private void toast(String message) { Toast.makeText(this, message, Toast.LENGTH_LONG).show(); }
}

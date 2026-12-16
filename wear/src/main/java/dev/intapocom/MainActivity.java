package dev.intapocom;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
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

public final class MainActivity extends IntercomActivity {
    private int width, height;
    private ScrollView scroll;
    private LinearLayout body;
    private boolean home;
    private Button stop;
    private View speak;
    private TextView talkLabel, talkGlyph;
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
        if (speak != null) speak.setPressed(false);
        if (receiving != null) home();
        super.onPause();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        if (!focused && speak != null) speak.setPressed(false);
        super.onWindowFocusChanged(focused);
    }

    @Override protected void onDestroy() {
        cancelSetup();
        super.onDestroy();
    }

    private void page(boolean isHome) {
        page(isHome, null);
    }

    private void page(boolean isHome, CameraPage cameraPage) {
        endLine();
        cancelSetup();
        home = isHome;
        editing = false;
        targets = null;
        status = null;
        level = null;
        stop = null;
        speak = talkLabel = talkGlyph = null;
        if (cameraPage != null) {
            scroll = null;
            body = cameraPage;
            body.setGravity(Gravity.CENTER);
            body.setBackgroundColor(Color.BLACK);
            setContentView(body);
            return;
        }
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
        boolean compact = height < 190;
        pad(body, width / 14, height / 12, width / 14, height / 7);
        LinearLayout heading = row();
        heading.setGravity(Gravity.CENTER);
        heading.addView(glyphs.icon(this, "audio-lines", 17, MINT), dp(23), dp(22));
        TextView brand = label("Intapocom", compact ? 14 : 16, WHITE, true);
        pad(brand, 4, 0, 0, 0);
        heading.addView(brand);
        body.addView(heading, FILL, dp(compact ? 21 : 24));
        if (!cameras.isEmpty()) {
            status = text("", 12, MUTED);
            addStop();
            int diameter = Math.min(96, width * (cameras.size() > 2 ? 35 : 40) / 100);
            int gap = compact ? 4 : 6;
            for (int i = 0; i < cameras.size(); i += 2) {
                LinearLayout pair = row();
                pair.setGravity(Gravity.CENTER);
                for (int j = i; j < Math.min(i + 2, cameras.size()); j++) {
                    var lp = new LinearLayout.LayoutParams(dp(diameter), dp(diameter));
                    if (j != i) lp.setMarginStart(dp(gap));
                    pair.addView(bubble(cameras.get(j), diameter), lp);
                }
                pad(pair, 0, 0, 0, gap);
                body.addView(pair, FILL, WRAP);
            }
            if (cameras.size() > 1) {
                Button group = action("Group talk", this::group);
                group.setLayoutParams(new LinearLayout.LayoutParams(dp(width * 52 / 100), dp(40)));
                if (compact) group.setTextSize(12);
            }
            chip(openLine ? "Mode · Open line" : "Mode · Hold", CARD, MINT, this::mode);
        } else text("Set up your cameras", 13, MUTED);
        chip("Receive from phone", CARD, MINT, this::receive);
        action("Add camera", () -> setup(null));
        if (!cameras.isEmpty()) action("Edit cameras", this::manage);
        action("Wi-Fi settings", this::wifiSettings);
        refresh();
    }

    private RippleDrawable circle(int fill) {
        GradientDrawable disk = new GradientDrawable();
        disk.setShape(GradientDrawable.OVAL);
        disk.setColor(fill);
        return new RippleDrawable(ColorStateList.valueOf(0x44ffffff), disk, null);
    }

    private static int contrast(int fill) {
        return Color.luminance(fill) > .21 ? 0xff0c1721 : WHITE;
    }

    private View bubble(Camera camera, int size) {
        int fill = camera.style.color(), ink = contrast(fill);
        LinearLayout disk = column();
        disk.setGravity(Gravity.CENTER);
        disk.setBackground(circle(fill));
        disk.setContentDescription("Talk to " + camera.name);
        disk.setFocusable(true);
        disk.setOnClickListener(v -> intercom(Collections.singletonList(camera)));
        TileStyle.Display display = camera.style.display();
        if (display != TileStyle.Display.TITLE) {
            int icon = display == TileStyle.Display.GLYPH ? size / 2 : size / 3;
            disk.addView(glyphs.icon(this, camera.style.glyph(), icon, ink), FILL, dp(icon + 5));
        }
        if (display != TileStyle.Display.GLYPH) {
            TextView title = label(camera.name, display == TileStyle.Display.TITLE ? 14 : 12, ink, true);
            title.setMaxLines(display == TileStyle.Display.TITLE ? 2 : 1);
            title.setGravity(Gravity.CENTER);
            title.setEllipsize(TextUtils.TruncateAt.END);
            title.setIncludeFontPadding(false);
            if (display == TileStyle.Display.BOTH) {
                title.setAutoSizeTextTypeUniformWithConfiguration(9, 12, 1, TypedValue.COMPLEX_UNIT_SP);
            }
            disk.addView(title, dp(size * 4 / 5), display == TileStyle.Display.BOTH ? dp(16) : WRAP);
        }
        return disk;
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
        Camera first = rooms.get(0);
        boolean single = rooms.size() == 1;
        boolean compact = single && height < 190;
        if (single) {
            page(false, new CameraPage(this, cameras.indexOf(first), cameras.size(), first.style.color(),
                    index -> intercom(Collections.singletonList(cameras.get(index)))));
        } else {
            page(false);
            pad(body, width / 10, 8, width / 10, 16);
        }
        targets = rooms;
        String title = single ? first.name : rooms.size() + " cameras";
        TextView back = text("‹  " + title, 15, WHITE);
        back.setMaxLines(1);
        back.setEllipsize(TextUtils.TruncateAt.END);
        back.setContentDescription(title + ", back to cameras");
        back.setOnClickListener(v -> home());
        int headerHeight = compact ? 29 : 34;
        int meterHeight = compact ? 10 : 14;
        int stopHeight = compact ? 32 : 34;
        back.setLayoutParams(new LinearLayout.LayoutParams(dp(width * 60 / 100), dp(headerHeight)));
        status = text("", 12, MUTED);
        if (single) {
            status.setMaxLines(1);
            status.setEllipsize(TextUtils.TruncateAt.END);
            pad(status, 0, 0, 0, 0);
            status.setLayoutParams(new LinearLayout.LayoutParams(dp(width * 74 / 100), dp(18)));
            int bottom = compact ? 6 : 8;
            pad(body, 0, 3, 0, bottom);
            int available = height - 3 - headerHeight - 18 - meterHeight - stopHeight - bottom;
            int size = Math.max(48, Math.min(width * 56 / 100, available));
            LinearLayout disk = column();
            disk.setGravity(Gravity.CENTER);
            disk.setFocusable(true);
            talkGlyph = glyphs.icon(this, "mic", size * 2 / 5, INK);
            disk.addView(talkGlyph, FILL, dp(size / 2));
            talkLabel = label("", 12, INK, true);
            talkLabel.setGravity(Gravity.CENTER);
            talkLabel.setIncludeFontPadding(false);
            talkLabel.setMaxLines(1);
            talkLabel.setAutoSizeTextTypeUniformWithConfiguration(9, 13, 1, TypedValue.COMPLEX_UNIT_SP);
            disk.addView(talkLabel, dp(size * 4 / 5), dp(17));
            body.addView(disk, dp(size), dp(size));
            speak = disk;
        } else {
            status.setMaxLines(2);
            Button group = chip("", MINT, INK, () -> {});
            group.setTextSize(17);
            group.getLayoutParams().height = dp(Math.max(52, Math.min(76, height - 147)));
            speak = talkLabel = group;
        }
        // Give a swipe starting on the microphone time to cancel the press.
        bindTalk(speak, rooms, single && cameras.size() > 1 ? 200 : 0);
        level = new LevelMeter(this, meter, MINT);
        body.addView(level, dp(80), dp(single ? meterHeight : 18));
        addStop();
        stop.setLayoutParams(new LinearLayout.LayoutParams(dp(width * (single ? 42 : 50) / 100), dp(single ? stopHeight : 40)));
        refresh();
    }

    private void updateTalkButton(boolean live) {
        String caption = openLine ? (live ? "Close line" : "Open line") : (live ? "Talking…" : "Hold to talk");
        if (caption.contentEquals(talkLabel.getText())) return;
        talkLabel.setText(caption);
        if (talkGlyph == null) return;
        speak.setContentDescription(caption);
        talkGlyph.setText(glyphs.symbol(openLine ? (live ? "phone-off" : "phone") : "mic"));
        int fill = live ? CORAL : targets.get(0).style.color();
        speak.setBackground(circle(fill));
        talkLabel.setTextColor(contrast(fill));
        talkGlyph.setTextColor(contrast(fill));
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
            updateTalkButton(live);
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
        if (home && (cameras.size() > 2 || height < 190)) {
            status.setVisibility(count == 0 && wifi() ? View.GONE : View.VISIBLE);
        }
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

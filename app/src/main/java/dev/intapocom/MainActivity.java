package dev.intapocom;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.provider.Settings;
import android.net.Uri;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

public final class MainActivity extends UiActivity {
    interface LoginCheck {
        void verify(Tapo connection, Camera camera) throws Exception;
    }

    private LoginCheck login = Tapo::checkLogin;
    private Tapo checking;
    private CameraStore store;
    private List<Camera> cameras = new ArrayList<>();
    private final List<Panel> panels = new ArrayList<>();
    private IntercomService service;
    private LinearLayout list;
    private TextView summary;
    private AudioManager audioManager;
    private long nextVolumeCheck;
    private boolean muted;
    private Button stop;
    private TalkSession talk;
    private TalkSession.Factory audio = TalkSession.ANDROID;
    private List<Camera> destinations = Collections.emptyList();
    private final List<Camera> selection = new ArrayList<>();
    private boolean selecting, editing;
    private ScrollView scroll;
    private LinearLayout bar, footer;
    private Button groupTalk, selectAll;
    private TileStyle.Meter meter;
    private BackupFlow backups;
    private boolean openLine;
    private LinearLayout modes;
    private Button pushMode, lineMode;
    private View held;
    private boolean bound;
    private boolean visible;

    private final ServiceConnection binding = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder binder) {
            service = ((IntercomService.LocalBinder) binder).service();
            service.onStopAll = MainActivity.this::stopTalk;
            refresh();
        }

        @Override public void onServiceDisconnected(ComponentName name) {
            service = null;
            stopTalk();
            refresh();
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        audioManager = getSystemService(AudioManager.class);
        store = new CameraStore(this);
        try {
            cameras = store.load();
        } catch (Exception e) {
            new AlertDialog.Builder(this).setTitle("Couldn’t open saved cameras")
                    .setMessage("Unlock your device and try again. Saved settings are unchanged.")
                    .setPositiveButton("Close", (d, w) -> finish()).setCancelable(false).show();
            return;
        }
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0, this::back);
        }
        openLine = store.openLine(getPreferences(MODE_PRIVATE).getBoolean("openLine", false));
        meter = store.meter();
        editing = state != null && state.getBoolean("editing");
        glyphs = new Glyphs(this);
        backups = new BackupFlow(this, this::restore);
        buildScreen();
        bound = bindService(new Intent(this, IntercomService.class), binding, BIND_AUTO_CREATE);
        if (!cameras.isEmpty() && !hasMic() && !getPreferences(MODE_PRIVATE).getBoolean("asked", false)) {
            permissions();
        }
    }

    @SuppressLint("GestureBackNavigation") // API 26–32 only. Newer devices use OnBackInvokedDispatcher above.
    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() { back(); }

    @Override protected void onResume() {
        super.onResume();
        visible = true;
        if (list != null) ticker.run();
    }

    @Override protected void onPause() {
        visible = false;
        if (list != null) list.removeCallbacks(ticker);
        endLine();
        super.onPause();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (!focused) endLine();
    }

    @Override protected void onDestroy() {
        cancelCheck();
        if (service != null) {
            service.onStopAll = null;
            if (isFinishing()) service.stopAll();
        }
        if (bound) unbindService(binding);
        super.onDestroy();
    }

    private boolean hasMic() {
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    private void permissions() {
        List<String> needed = new ArrayList<>();
        if (!hasMic()) needed.add(Manifest.permission.RECORD_AUDIO);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) needed.add(Manifest.permission.POST_NOTIFICATIONS);
        if (!needed.isEmpty()) {
            getPreferences(MODE_PRIVATE).edit().putBoolean("asked", true).apply();
            requestPermissions(needed.toArray(new String[0]), 1);
        }
    }

    @Override public Object onRetainNonConfigurationInstance() {
        return backups == null ? null : backups.pending;
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("editing", editing);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (backups != null) backups.result(requestCode, resultCode, data);
    }

    private void restore(Backup.Settings settings) {
        try {
            store.restore(settings);
        } catch (Exception e) {
            Toast.makeText(this, "Couldn’t save restored cameras", Toast.LENGTH_LONG).show();
            return;
        }
        if (service != null) service.stopAll();
        cameras = settings.cameras();
        meter = settings.meter();
        openLine = settings.openLine();
        setTools(false, false);
        Toast.makeText(this, "Backup restored", Toast.LENGTH_SHORT).show();
        if (!hasMic()) permissions();
    }

    private void setMode(boolean line) {
        if (openLine == line) return;
        endLine();
        openLine = line;
        store.display(meter, line);
        rebuild();
    }

    private void setTools(boolean edit, boolean select) {
        endLine();
        editing = edit;
        selecting = select;
        selection.clear();
        rebuild();
    }

    private void back() {
        if (editing || selecting) setTools(false, false);
        else finish();
    }

    private void press(View button, List<Camera> targets) {
        if (editing || held != null || service == null || !visible || targets.isEmpty()) return;
        if (!hasMic()) {
            if (!openLine) for (Camera c : targets) service.listen(c);
            if (shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) permissions();
            else new AlertDialog.Builder(this).setTitle("Allow microphone access")
                    .setMessage("Allow microphone access to speak, then try again.")
                    .setPositiveButton("Open settings", (d, w) -> startActivity(new Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))))
                    .setNegativeButton("Cancel", null).show();
            return;
        }
        if (!destinations.equals(targets)) {
            stopTalk();
            destinations = new ArrayList<>(targets);
            talk = new TalkSession(destinations, audio, service.echo, (session, error) -> runOnUiThread(() -> {
                if (talk != session) return;
                endLine();
                Toast.makeText(this, error, Toast.LENGTH_LONG).show();
            }));
        }
        held = button;
        for (Camera c : destinations) service.listen(c);
        if (openLine) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        talk.start();
        refresh();
    }

    @SuppressLint("ClickableViewAccessibility")
    private void bindTalk(View button, List<Camera> targets) {
        if (!openLine) {
            button.setOnTouchListener((v, event) -> {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        press(v, targets);
                        break;
                    case MotionEvent.ACTION_MOVE:
                        if (event.getX() >= 0 && event.getX() <= v.getWidth()
                                && event.getY() >= 0 && event.getY() <= v.getHeight()) break;
                        if (held == v) release();
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                    case MotionEvent.ACTION_POINTER_DOWN:
                        if (held == v) release();
                        break;
                }
                return true;
            });
            button.setOnKeyListener((v, key, event) -> {
                if (key != KeyEvent.KEYCODE_ENTER && key != KeyEvent.KEYCODE_DPAD_CENTER
                        && key != KeyEvent.KEYCODE_SPACE) return false;
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) press(v, targets);
                if (event.getAction() == KeyEvent.ACTION_UP && held == v) release();
                return true;
            });
        }
        button.setOnClickListener(v -> {
            if (openLine) {
                boolean closing = held == v;
                endLine();
                if (!closing) press(v, targets);
            } else if (service != null && !editing) {
                for (Camera camera : targets) service.listen(camera);
            }
        });
    }

    private void release() {
        if (talk == null || openLine) return;
        // Closing the talk socket interrupts incoming audio on some C200 firmware.
        talk.pause();
        held = null;
        refresh();
    }

    private void stopTalk() {
        if (talk == null) return;
        talk.close();
        talk = null;
        held = null;
        destinations = Collections.emptyList();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        refresh();
    }

    private void endLine() {
        boolean close = openLine && held != null;
        List<Camera> previous = destinations;
        stopTalk();
        if (close && service != null) {
            for (Camera camera : previous) service.forget(camera.id);
            refresh();
        }
    }

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (!visible) return;
            refresh();
            list.postDelayed(this, 100);
        }
    };

    private void refresh() {
        int count = service == null ? 0 : service.count();
        String text = count == 0 ? "Ready to listen" : count + (count == 1 ? " camera active" : " cameras active");
        if (held != null) {
            text = talk.micStatus() + " · " + (destinations.size() == 1 ? destinations.get(0).name
                    : talk.sendingCount() + " of " + destinations.size() + " live");
        } else if (selecting) {
            text = selection.isEmpty() ? "Select cameras to talk together" : selection.size() + " selected";
        }
        summary.setTextColor(held == null ? MUTED : 0xffffca76);
        if (!text.contentEquals(summary.getText())) summary.setText(text);
        if (selecting && groupTalk != null) {
            String caption = openLine ? (held == null ? "Open group line" : "Close group line")
                    : (held == null ? "Hold to talk to group" : "Talking to group…");
            if (!caption.contentEquals(groupTalk.getText())) groupTalk.setText(caption);
            boolean ready = !selection.isEmpty() && service != null;
            groupTalk.setEnabled(ready);
            groupTalk.setAlpha(ready ? 1f : .45f);
            selectAll.setEnabled(held == null);
            String all = selection.size() == cameras.size() ? "Clear" : "Select all";
            if (!all.contentEquals(selectAll.getText())) selectAll.setText(all);
        }
        stop.setEnabled(count > 0);
        stop.setAlpha(count > 0 ? 1f : .45f);
        if (count > 0 && System.nanoTime() >= nextVolumeCheck) {
            muted = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) == 0;
            nextVolumeCheck = System.nanoTime() + 500_000_000L;
        }
        for (Panel panel : panels) panel.update();
    }

    private void buildScreen() {
        LinearLayout root = column();
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            }
            return insets;
        });
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        bar = row();
        pad(bar, 18, 12, 14, 12);
        root.addView(bar);
        modes = row();
        modes.setBackground(shape(CARD, 18));
        pad(modes, 4, 4, 4, 4);
        pushMode = modeButton("Push to talk", false);
        lineMode = modeButton("Open line", true);
        LinearLayout.LayoutParams modeParams = new LinearLayout.LayoutParams(FILL, WRAP);
        modeParams.setMargins(dp(18), 0, dp(18), dp(10));
        root.addView(modes, modeParams);

        scroll = new ScrollView(this);
        list = column();
        pad(list, 18, 8, 18, 8);
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(FILL, 0, 1));
        footer = column();
        pad(footer, 18, 8, 18, 12);
        summary = label("", 14, MUTED, false);
        summary.setGravity(Gravity.CENTER);
        pad(summary, 0, 0, 0, 10);
        stop = button("Stop all", 0xff36252b, CORAL);
        stop.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.stop, 0, 0, 0);
        stop.setCompoundDrawablePadding(dp(8));
        stop.setOnClickListener(v -> { if (service != null) service.stopAll(); refresh(); });
        root.addView(footer);
        setContentView(root);
        rebuild();
    }

    private Button compact(String title, Runnable action) {
        Button b = button(title, CARD, MINT);
        b.setTextSize(15);
        pad(b, 5, 0, 5, 0);
        b.setOnClickListener(v -> action.run());
        return b;
    }

    private void tool(String symbol, String description, Runnable action) {
        TextView icon = glyphs.icon(this, symbol, 21, WHITE);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        icon.setContentDescription(description);
        icon.setBackground(ripple(CARD));
        icon.setFocusable(true);
        icon.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(48), dp(48));
        lp.setMarginStart(dp(8));
        bar.addView(icon, lp);
    }

    private Button modeButton(String title, boolean line) {
        Button choice = compact(title, () -> setMode(line));
        modes.addView(choice, new LinearLayout.LayoutParams(0, dp(48), 1));
        return choice;
    }

    private void styleMode(Button button, boolean selected) {
        button.setSelected(selected);
        button.setTextColor(selected ? MINT : MUTED);
        button.setBackground(ripple(selected ? 0xff244745 : CARD));
    }

    private void header() {
        bar.removeAllViews();
        if (!editing && !selecting) {
            ImageView mark = new ImageView(this);
            mark.setImageResource(R.drawable.wave);
            mark.setColorFilter(MINT);
            bar.addView(mark, dp(30), dp(32));
            TextView title = label("Intapocom", 24, WHITE, true);
            pad(title, 10, 0, 0, 0);
            bar.addView(title, stretch());
            if (cameras.size() > 1) tool("layers", "Select cameras", () -> setTools(false, true));
            tool("pencil", "Edit tiles", () -> setTools(true, false));
        } else {
            bar.addView(label(editing ? "Edit tiles" : "Group", 23, WHITE, true), stretch());
            if (selecting) {
                selectAll = compact("Select all", () -> {
                    if (held != null) return;
                    stopTalk();
                    boolean all = selection.size() == cameras.size();
                    selection.clear();
                    if (!all) selection.addAll(cameras);
                    refresh();
                });
                bar.addView(selectAll, dp(94), dp(48));
                bar.addView(new View(this), dp(8), 1);
            }
            Button done = button("Done", MINT, INK);
            done.setOnClickListener(v -> setTools(false, false));
            bar.addView(done, WRAP, dp(48));
        }
        modes.setVisibility(cameras.isEmpty() || editing ? View.GONE : View.VISIBLE);
        styleMode(pushMode, !openLine);
        styleMode(lineMode, openLine);
    }

    private void hint(String text) {
        TextView hint = label(text, 14, MUTED, false);
        hint.setGravity(Gravity.CENTER);
        hint.setLineSpacing(dp(2), 1f);
        pad(hint, 0, 4, 0, 14);
        list.addView(hint);
    }

    private void rebuild() {
        header();
        panels.clear();
        list.removeAllViews();
        footer.removeAllViews();
        scroll.setOnDragListener(null);
        if (editing) {
            LinearLayout actions = row();
            actions.addView(compact("Meter", this::chooseMeter), stretch());
            actions.addView(new View(this), dp(8), 1);
            actions.addView(compact("Import", backups::startImport), stretch());
            if (!cameras.isEmpty()) {
                actions.addView(new View(this), dp(8), 1);
                actions.addView(compact("Export", () -> backups.startExport(
                        new Backup.Settings(new ArrayList<>(cameras), meter, openLine))), stretch());
            }
            pad(actions, 0, 0, 0, 10);
            list.addView(actions);
            hint("Tap a tile to edit. Drag its grip to reorder.");
        }
        if (cameras.isEmpty()) {
            LinearLayout empty = column();
            empty.setBackground(shape(CARD, 26));
            pad(empty, 24, 32, 24, 26);
            empty.addView(glyphs.icon(this, "audio-lines", 42, MINT), dp(48), dp(48));
            TextView title = label("Your first intercom", 25, WHITE, true);
            pad(title, 0, 22, 0, 10);
            empty.addView(title);
            TextView intro = label("Add a Tapo C200 on your Wi-Fi or import an encrypted backup.", 17, MUTED, false);
            intro.setLineSpacing(dp(4), 1f);
            empty.addView(intro);
            if (!editing) {
                empty.addView(new View(this), 1, dp(22));
                empty.addView(compact("Import backup", backups::startImport), FILL, dp(48));
            }
            list.addView(empty);
        } else {
            int columns = getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT
                    ? 2 : Math.max(2, Math.min(5, getResources().getConfiguration().screenWidthDp / 176));
            List<TileView> views = new ArrayList<>();
            for (int i = 0; i < cameras.size(); i += columns) {
                LinearLayout row = row();
                for (int col = 0; col < columns; col++) {
                    if (col > 0) row.addView(new View(this), dp(12), 1);
                    View cell = new View(this);
                    if (i + col < cameras.size()) {
                        Panel panel = new Panel(cameras.get(i + col));
                        panels.add(panel);
                        views.add(panel.tile);
                        cell = panel.tile;
                    }
                    row.addView(cell, new LinearLayout.LayoutParams(0, WRAP, 1));
                }
                list.addView(row);
                list.addView(new View(this), 1, dp(12));
            }
            if (editing) new TileOrder(this, scroll, views, cameras, this::move);
            else if (!selecting) hint(openLine ? "Tap to open a line. Tap again to close."
                    : "Hold to speak. Release to keep listening.");
        }
        if (editing || cameras.isEmpty()) {
            Button add = button("+  Add camera", MINT, INK);
            add.setContentDescription("Add camera");
            add.setOnClickListener(v -> edit(null));
            list.addView(add, FILL, dp(54));
        }
        footer.addView(summary);
        groupTalk = null;
        if (selecting) {
            groupTalk = button("", MINT, INK);
            bindTalk(groupTalk, selection);
            footer.addView(groupTalk, FILL, dp(56));
            footer.addView(new View(this), 1, dp(8));
        }
        footer.addView(stop, FILL, dp(54));
        refresh();
    }

    private void chooseMeter() {
        LinearLayout choices = column();
        pad(choices, 18, 8, 18, 8);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Volume meter")
                .setView(choices).setNegativeButton("Cancel", null).create();
        for (TileStyle.Meter type : TileStyle.Meter.values()) {
            LinearLayout item = row();
            String name = switch (type) {
                case BARS -> "Bars";
                case DOTS -> "Dots";
                case LINE -> "Line";
                case HIDDEN -> "Hidden";
            };
            item.setBackground(ripple(type == meter ? 0xff244745 : CARD));
            pad(item, 14, 0, 14, 0);
            item.addView(label(name, 16, type == meter ? MINT : WHITE, true), stretch());
            LevelMeter sample = new LevelMeter(this, type, MINT);
            sample.level(1150);
            item.addView(sample, dp(84), dp(32));
            item.setOnClickListener(v -> {
                meter = type;
                store.display(type, openLine);
                dialog.dismiss();
                rebuild();
            });
            choices.addView(item, FILL, dp(54));
        }
        dialog.show();
    }

    private void move(int from, int to) {
        if (!editing || from == to) return;
        List<Camera> updated = new ArrayList<>(cameras);
        updated.add(to, updated.remove(from));
        persist(updated);
    }

    private final class Panel {
        final Camera camera;
        final TileView tile;
        TextView check;

        Panel(Camera camera) {
            this.camera = camera;
            tile = new TileView(MainActivity.this, camera.name, camera.style, meter, editing);
            if (editing) {
                tile.setContentDescription("Edit " + camera.name);
                tile.setOnClickListener(v -> edit(camera));
            } else if (selecting) {
                check = glyphs.icon(MainActivity.this, "circle", 22, TileView.foreground(camera.style.color()));
                tile.addView(check, new android.widget.FrameLayout.LayoutParams(dp(46), dp(46), Gravity.TOP | Gravity.END));
                tile.setOnClickListener(v -> {
                    if (held != null) return;
                    stopTalk();
                    if (!selection.remove(camera)) selection.add(camera);
                    refresh();
                });
            } else bindTalk(tile, Collections.singletonList(camera));
        }

        void update() {
            if (editing) return;
            IntercomService.Receiver receiver = service == null ? null : service.receiver(camera.id);
            boolean live = receiver != null && receiver.live;
            boolean talking = held != null && destinations.contains(camera);
            String status = receiver == null ? "" : receiver.listeningStatus();
            if (live && muted) status = "Phone media muted";
            if (talking && (selecting || "Listening".equals(status))) status = talk.status(camera);
            String action;
            if (selecting) {
                boolean included = selection.contains(camera);
                action = included ? "Deselect " : "Select ";
                String mark = glyphs.symbol(included ? "circle-check" : "circle");
                if (!mark.contentEquals(check.getText())) check.setText(mark);
                tile.setAlpha(included ? 1f : .63f);
            } else action = openLine ? (talking ? "Close line to " : "Open line to ") : "Hold to talk to ";
            String description = action + camera.name;
            if (!android.text.TextUtils.equals(description, tile.getContentDescription())) tile.setContentDescription(description);
            if (Build.VERSION.SDK_INT >= 30 && !android.text.TextUtils.equals(status, tile.getStateDescription())) {
                tile.setStateDescription(status);
            }
            tile.setEnabled(service != null && (!selecting || held == null));
            tile.update(status, talking, live, live ? receiver.level : -1);
        }
    }

    private void cancelCheck() {
        if (checking != null) checking.close();
        checking = null;
    }

    private void verifyLogin(AlertDialog dialog, Camera original, Camera camera,
                             EditText name, EditText host, EditText pass, Button appearance, TextView feedback) {
        if (checking != null) return;
        Tapo connection = new Tapo();
        checking = connection;
        Button save = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        Button remove = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        View[] controls = {name, host, pass, appearance, save, remove};
        for (View control : controls) if (control != null) control.setEnabled(false);
        save.setText(R.string.checking);
        feedback.setTextColor(MINT);
        feedback.setText(R.string.testing_login);
        new Thread(() -> {
            String error = null;
            try (connection) {
                login.verify(connection, camera);
            } catch (Tapo.Rejected e) {
                error = getString(R.string.login_rejected);
            } catch (Exception e) {
                error = getString(R.string.login_unreachable);
            }
            String result = error;
            runOnUiThread(() -> {
                if (checking != connection || !dialog.isShowing() || isFinishing() || isDestroyed()) return;
                checking = null;
                for (View control : controls) if (control != null) control.setEnabled(true);
                save.setText(R.string.test_and_save);
                if (result != null) {
                    feedback.setTextColor(CORAL);
                    feedback.setText(result);
                } else if (change(original, camera)) {
                    dialog.dismiss();
                    Toast.makeText(this, R.string.login_saved, Toast.LENGTH_SHORT).show();
                    if (original == null && cameras.size() == 1) permissions();
                } else {
                    feedback.setTextColor(CORAL);
                    feedback.setText(R.string.login_save_failed);
                }
            });
        }, "tapo-login").start();
    }

    private void edit(Camera original) {
        endLine();
        boolean adding = original == null;
        LinearLayout form = column();
        pad(form, 24, 8, 24, 4);
        EditText name = field(form, "Camera name", "Kitchen", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        TileStyle[] draft = {adding ? TileStyle.initial(cameras.size()) : original.style};
        Button appearance = button("Tile style", draft[0].color(), TileView.foreground(draft[0].color()));
        appearance.setOnClickListener(v -> new Appearance(this, name.getText().toString().trim(), draft[0], meter,
                style -> {
                    draft[0] = style;
                    appearance.setBackground(ripple(style.color()));
                    appearance.setTextColor(TileView.foreground(style.color()));
                }).show());
        form.addView(appearance, FILL, dp(48));
        EditText host = field(form, "Local IP or hostname", "192.168.1.20", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        EditText pass = field(form, "Tapo account password", adding ? "Password" : "Leave blank to keep",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        pass.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        if (!adding) {
            name.setText(original.name);
            host.setText(original.host);
        }
        TextView feedback = label("Checks the login directly with your camera. Saves credentials encrypted on this device.", 14, MUTED, false);
        feedback.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        form.addView(feedback);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);
        AlertDialog.Builder builder = new AlertDialog.Builder(this).setTitle(adding ? "Add camera" : "Edit camera")
                .setView(scroll).setPositiveButton(R.string.test_and_save, null).setNegativeButton("Cancel", null);
        if (!adding) builder.setNeutralButton("Remove", (d, w) -> new AlertDialog.Builder(this)
                .setTitle("Remove " + original.name + "?")
                .setMessage("This deletes the saved login and stops listening to this camera.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Remove", (dialog, which) -> change(original, null)).show());
        AlertDialog dialog = builder.create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.setOnDismissListener(d -> cancelCheck());
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String title = name.getText().toString().trim();
            String address = host.getText().toString().trim();
            String password = pass.getText().toString();
            if (title.isEmpty()) { name.setError("Enter a name"); return; }
            if (!Camera.validHost(address)) {
                host.setError("Enter an IP or hostname without a port or URL");
                return;
            }
            for (Camera c : cameras) {
                if (c != original && c.host.equalsIgnoreCase(address)) {
                    host.setError("Already added as " + c.name);
                    return;
                }
            }
            if (password.isEmpty()) {
                if (adding || !address.equalsIgnoreCase(original.host)) {
                    pass.setError("Enter the password for this camera");
                    return;
                }
                password = original.password;
            }
            String id = adding ? UUID.randomUUID().toString() : original.id;
            verifyLogin(dialog, original, new Camera(id, title, address, password, draft[0]), name, host, pass, appearance, feedback);
        });
    }

    private boolean change(Camera original, Camera replacement) {
        List<Camera> updated = new ArrayList<>(cameras);
        if (replacement == null) updated.remove(original);
        else if (original == null) updated.add(replacement);
        else updated.set(updated.indexOf(original), replacement);
        if (!persist(updated)) return false;
        if (service != null && original != null && service.receiver(original.id) != null) {
            if (replacement == null) {
                service.forget(original.id);
            } else if (!replacement.host.equals(original.host) || !replacement.password.equals(original.password)) {
                service.forget(original.id);
                service.listen(replacement);
            }
        }
        return true;
    }

    private boolean persist(List<Camera> updated) {
        try {
            store.save(updated);
        } catch (Exception e) {
            Toast.makeText(this, "Couldn’t save camera securely", Toast.LENGTH_LONG).show();
            return false;
        }
        cameras = updated;
        rebuild();
        return true;
    }

}

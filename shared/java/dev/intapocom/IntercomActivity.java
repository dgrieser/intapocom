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
import android.text.InputFilter;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

abstract class IntercomActivity extends UiActivity {
    abstract void initialize(Bundle state);
    abstract void refresh();
    abstract void back();
    abstract void restored();

    boolean editing, openLine, visible;
    CameraStore store;
    List<Camera> cameras = new ArrayList<>();
    List<CameraGroup> groups = Collections.emptyList();
    IntercomService service;
    AudioManager audioManager;
    TalkSession talk;
    TalkSession.Factory audio = TalkSession.ANDROID;
    List<Camera> destinations = Collections.emptyList();
    TileStyle.Meter meter;
    View held;
    private boolean bound;
    private final ServiceConnection binding = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder binder) {
            service = ((IntercomService.LocalBinder) binder).service();
            service.onStopAll = IntercomActivity.this::stopTalk;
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
            CameraStore.Rooms rooms = store.loadRooms();
            cameras = rooms.cameras();
            groups = rooms.groups();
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
        glyphs = new Glyphs(this);
        initialize(state);
        if (!cameras.isEmpty() && !hasMic() && !getPreferences(MODE_PRIVATE).getBoolean("asked", false)) {
            permissions();
        }
    }

    @Override protected void onStart() {
        super.onStart();
        if (glyphs != null) bound = bindService(new Intent(this, IntercomService.class), binding, BIND_AUTO_CREATE);
    }

    @Override protected void onStop() {
        if (service != null) {
            service.onStopAll = null;
            if (isFinishing()) service.stopAll();
            service = null;
        }
        if (bound) unbindService(binding);
        bound = false;
        super.onStop();
    }

    @SuppressLint("GestureBackNavigation") // API 26–32 only. Newer devices use OnBackInvokedDispatcher above.
    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() { back(); }

    @Override protected void onResume() {
        super.onResume();
        visible = true;
        if (glyphs != null) ticker.run();
    }

    @Override protected void onPause() {
        visible = false;
        getWindow().getDecorView().removeCallbacks(ticker);
        endLine();
        super.onPause();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (!focused) endLine();
    }

    private boolean hasMic() {
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    void permissions() {
        List<String> needed = new ArrayList<>();
        if (!hasMic()) needed.add(Manifest.permission.RECORD_AUDIO);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) needed.add(Manifest.permission.POST_NOTIFICATIONS);
        if (!needed.isEmpty()) {
            getPreferences(MODE_PRIVATE).edit().putBoolean("asked", true).apply();
            requestPermissions(needed.toArray(new String[0]), 1);
        }
    }

    void restore(Backup.Settings settings) {
        try {
            store.restore(settings);
        } catch (Exception e) {
            Toast.makeText(this, "Couldn’t save restored cameras", Toast.LENGTH_LONG).show();
            return;
        }
        if (service != null) service.stopAll();
        cameras = settings.cameras();
        groups = settings.groups();
        meter = settings.meter();
        openLine = settings.openLine();
        restored();
        Toast.makeText(this, "Backup restored", Toast.LENGTH_SHORT).show();
        if (!hasMic()) permissions();
    }

    List<TalkTarget> grid() {
        return TalkTarget.ordered(cameras, groups);
    }

    boolean moveTile(int from, int to) {
        List<TalkTarget> order = grid();
        order.add(to, order.remove(from));
        return saveOrder(order);
    }

    boolean changeCamera(Camera original, Camera replacement) {
        List<TalkTarget> order = grid();
        if (replacement == null) order.remove(original);
        else if (original == null) order.add(replacement);
        else order.set(order.indexOf(original), replacement);
        return saveOrder(order);
    }

    abstract void tilesChanged();

    private boolean saveOrder(List<TalkTarget> order) {
        CameraStore.Rooms rooms = CameraStore.Rooms.fromOrder(order);
        try {
            store.save(rooms.cameras(), rooms.groups());
        } catch (Exception e) {
            Toast.makeText(this, "Couldn’t save cameras and groups securely", Toast.LENGTH_LONG).show();
            return false;
        }
        cameras = rooms.cameras();
        groups = rooms.groups();
        tilesChanged();
        return true;
    }

    EditText groupNameField(LinearLayout parent, CameraGroup original) {
        EditText name = field(parent, "Group name", "Downstairs", InputType.TYPE_CLASS_TEXT);
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(CameraGroup.NAME_LIMIT)});
        if (original != null) name.setText(original.name());
        return name;
    }

    boolean saveGroup(CameraGroup original, String name, List<Camera> members, TileStyle style) {
        name = name.trim();
        if (members.size() < 2 || name.isEmpty() || name.length() > CameraGroup.NAME_LIMIT) {
            Toast.makeText(this, "Choose at least two cameras and a name up to 40 characters", Toast.LENGTH_LONG).show();
            return false;
        }
        for (CameraGroup group : groups) {
            if (group != original && group.name().equalsIgnoreCase(name)) {
                Toast.makeText(this, "Group name already used", Toast.LENGTH_SHORT).show();
                return false;
            }
        }
        List<TalkTarget> order = grid();
        CameraGroup group = original == null ? CameraGroup.from(name, members) : original;
        CameraGroup edited = group.edited(name, members, style);
        if (original == null) order.add(edited);
        else order.set(order.indexOf(original), edited);
        return saveOrder(order);
    }

    boolean deleteGroup(CameraGroup group) {
        List<TalkTarget> order = grid();
        order.remove(group);
        return saveOrder(order);
    }

    private void press(View button, List<Camera> targets) {
        if (editing || held != null || service == null || !visible || targets.isEmpty()) return;
        if (!hasMic()) {
            if (!openLine) for (Camera c : targets) service.listen(c);
            if (!getPreferences(MODE_PRIVATE).getBoolean("asked", false) || shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) permissions();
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

    void bindTalk(View button, List<Camera> targets) {
        bindTalk(button, targets, 0);
    }

    @SuppressLint("ClickableViewAccessibility")
    void bindTalk(View button, List<Camera> targets, int holdDelayMs) {
        if (!openLine) {
            Runnable start = () -> {
                if (button.isAttachedToWindow() && button.isEnabled() && button.isPressed()) {
                    press(button, targets);
                }
            };
            button.setOnTouchListener((v, event) -> {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        if (holdDelayMs == 0) press(v, targets);
                        else {
                            v.setPressed(true);
                            v.postDelayed(start, holdDelayMs);
                        }
                        break;
                    case MotionEvent.ACTION_MOVE:
                        if (event.getX() >= 0 && event.getX() <= v.getWidth()
                                && event.getY() >= 0 && event.getY() <= v.getHeight()) break;
                        // Fall through when the finger leaves the control.
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                    case MotionEvent.ACTION_POINTER_DOWN:
                        if (holdDelayMs > 0) {
                            v.removeCallbacks(start);
                            v.setPressed(false);
                        }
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

    void stopTalk() {
        if (talk == null) return;
        talk.close();
        talk = null;
        held = null;
        destinations = Collections.emptyList();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        refresh();
    }

    void endLine() {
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
            getWindow().getDecorView().postDelayed(this, 100);
        }
    };

}

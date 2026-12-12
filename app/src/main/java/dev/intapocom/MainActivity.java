package dev.intapocom;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.provider.Settings;
import android.net.Uri;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class MainActivity extends Activity {
    private static final int MINT = 0xff64e7c3, INK = 0xff092921, WHITE = 0xfff0f5fc;
    private static final int CARD = 0xff19232f, MUTED = 0xffa4b4c6, CORAL = 0xffff968a;
    private static final int FILL = -1, WRAP = -2;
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
    private Panel owner;
    private boolean openLine;
    private LinearLayout modes;
    private Button pushMode, lineMode;
    private Panel held;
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
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0, this::finish);
        }
        openLine = getPreferences(MODE_PRIVATE).getBoolean("openLine", false);
        buildScreen();
        bound = bindService(new Intent(this, IntercomService.class), binding, BIND_AUTO_CREATE);
        if (!cameras.isEmpty() && !hasMic() && !getPreferences(MODE_PRIVATE).getBoolean("asked", false)) {
            permissions();
        }
    }

    @SuppressLint("GestureBackNavigation") // API 26–32 only. Newer devices use OnBackInvokedDispatcher above.
    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() { finish(); }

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

    private void setMode(boolean line) {
        if (openLine == line) return;
        endLine();
        openLine = line;
        getPreferences(MODE_PRIVATE).edit().putBoolean("openLine", line).apply();
        rebuild();
    }

    private void toggle(Panel panel) {
        boolean closing = held == panel;
        endLine();
        if (!closing) press(panel);
    }

    private void press(Panel panel) {
        if (held != null || service == null || !visible) return;
        if (!hasMic()) {
            if (!openLine) service.listen(panel.camera);
            if (shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) permissions();
            else new AlertDialog.Builder(this).setTitle("Allow microphone access")
                    .setMessage("Allow microphone access to speak, then try again.")
                    .setPositiveButton("Open settings", (d, w) -> startActivity(new Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))))
                    .setNegativeButton("Cancel", null).show();
            return;
        }
        if (owner != panel) {
            stopTalk();
            owner = panel;
            talk = new TalkSession(panel.camera, audio, service.echo, (session, error) -> runOnUiThread(() -> {
                if (talk != session) return;
                endLine();
                Toast.makeText(this, error, Toast.LENGTH_LONG).show();
            }));
        }
        held = panel;
        service.listen(panel.camera);
        if (openLine) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        talk.start();
        refresh();
    }

    private void release() {
        if (talk == null || openLine) return;
        // Closing the talk socket interrupts incoming audio on some C200 firmware.
        // Leave it idle until the user switches camera, exits or stops listening.
        talk.pause();
        held = null;
        refresh();
    }

    private void stopTalk() {
        if (talk == null) return;
        talk.close();
        talk = null;
        held = null;
        owner = null;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        refresh();
    }

    private void endLine() {
        Panel previous = held;
        stopTalk();
        if (openLine && previous != null && service != null) {
            service.forget(previous.camera.id);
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
            String state = talk.micStatus();
            text = state + " · " + held.camera.name;
        }
        summary.setTextColor(held == null ? MUTED : 0xffffca76);
        if (!text.contentEquals(summary.getText())) summary.setText(text);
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
        LinearLayout bar = row();
        pad(bar, 20, 20, 16, 16);
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.wave);
        mark.setColorFilter(MINT);
        bar.addView(mark, dp(30), dp(32));
        TextView title = label("Intapocom", 24, WHITE, true);
        pad(title, 10, 0, 0, 0);
        bar.addView(title, stretch());
        Button add = button("+ Add", 0xff1a3736, MINT);
        add.setContentDescription("Add camera");
        add.setOnClickListener(v -> edit(null));
        bar.addView(add, WRAP, dp(48));
        root.addView(bar);

        modes = row();
        modes.setBackground(shape(CARD, 18));
        pad(modes, 4, 4, 4, 4);
        pushMode = modeButton("Push to talk", false);
        lineMode = modeButton("Open line", true);
        LinearLayout.LayoutParams modeParams = new LinearLayout.LayoutParams(FILL, WRAP);
        modeParams.setMargins(dp(18), 0, dp(18), dp(10));
        root.addView(modes, modeParams);

        ScrollView scroll = new ScrollView(this);
        list = column();
        pad(list, 18, 8, 18, 8);
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(FILL, 0, 1));
        LinearLayout footer = column();
        pad(footer, 18, 10, 18, 16);
        summary = label("", 14, MUTED, false);
        summary.setGravity(Gravity.CENTER);
        pad(summary, 0, 0, 0, 12);
        footer.addView(summary);
        stop = button("Stop all", 0xff36252b, CORAL);
        stop.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.stop, 0, 0, 0);
        stop.setCompoundDrawablePadding(dp(8));
        stop.setOnClickListener(v -> { if (service != null) service.stopAll(); refresh(); });
        footer.addView(stop, FILL, dp(58));
        root.addView(footer);
        setContentView(root);
        rebuild();
    }

    private Button modeButton(String title, boolean line) {
        Button choice = button(title, CARD, WHITE);
        choice.setTextSize(15);
        pad(choice, 4, 0, 4, 0);
        choice.setOnClickListener(v -> setMode(line));
        modes.addView(choice, new LinearLayout.LayoutParams(0, dp(48), 1));
        return choice;
    }

    private void styleMode(Button button, boolean selected) {
        button.setSelected(selected);
        button.setTextColor(selected ? MINT : MUTED);
        button.setBackground(ripple(selected ? 0xff244745 : CARD));
    }

    private void rebuild() {
        modes.setVisibility(cameras.isEmpty() ? View.GONE : View.VISIBLE);
        styleMode(pushMode, !openLine);
        styleMode(lineMode, openLine);
        panels.clear();
        list.removeAllViews();
        if (cameras.isEmpty()) {
            LinearLayout empty = column();
            empty.setBackground(shape(CARD, 26));
            pad(empty, 24, 36, 24, 26);
            ImageView mark = new ImageView(this);
            mark.setImageResource(R.drawable.wave);
            mark.setColorFilter(MINT);
            empty.addView(mark, dp(48), dp(48));
            TextView title = label("Your first intercom", 25, WHITE, true);
            pad(title, 0, 24, 0, 10);
            empty.addView(title);
            TextView intro = label("Add a Tapo C200 on your Wi-Fi. Hold to talk or open a hands-free line.", 17, MUTED, false);
            intro.setLineSpacing(dp(4), 1f);
            pad(intro, 0, 0, 0, 26);
            empty.addView(intro);
            Button add = button("Add camera", MINT, INK);
            add.setOnClickListener(v -> edit(null));
            empty.addView(add, FILL, dp(58));
            list.addView(empty);
        } else {
            for (Camera c : cameras) panels.add(new Panel(c));
            TextView hint = label(openLine
                    ? "Tap once to listen and speak hands-free.\nTap again to close the line."
                    : "Hold to speak. Release to keep listening.\nStop all ends every connection.", 14, MUTED, false);
            hint.setGravity(Gravity.CENTER);
            hint.setLineSpacing(dp(3), 1f);
            pad(hint, 6, 8, 6, 12);
            list.addView(hint);
        }
        refresh();
    }

    private final class Panel {
        final Camera camera;
        final Button ptt;
        final TextView state;
        final Meter meter;
        boolean pressed;

        @SuppressLint("ClickableViewAccessibility")
        Panel(Camera camera) {
            this.camera = camera;
            LinearLayout box = column();
            box.setBackground(shape(CARD, 24));
            pad(box, 18, 14, 18, 18);
            LinearLayout header = row();
            LinearLayout details = column();
            details.addView(label(camera.name, 21, WHITE, true));
            state = label("", 14, MUTED, false);
            details.addView(state);
            header.addView(details, stretch());
            meter = new Meter();
            header.addView(meter, dp(48), dp(36));
            ImageButton edit = new ImageButton(MainActivity.this);
            edit.setImageResource(R.drawable.edit);
            edit.setContentDescription("Edit " + camera.name);
            edit.setBackground(ripple(0x00000000));
            edit.setOnClickListener(v -> edit(camera));
            header.addView(edit, dp(48), dp(48));
            box.addView(header);
            ptt = button("Hold to talk", MINT, INK);
            ptt.setContentDescription((openLine ? "Open line to " : "Hold to talk to ") + camera.name);
            ptt.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.mic, 0, 0, 0);
            if (!openLine) ptt.setOnTouchListener((v, event) -> {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        v.getParent().requestDisallowInterceptTouchEvent(true);
                        press(this);
                        break;
                    case MotionEvent.ACTION_MOVE:
                        if (event.getX() >= 0 && event.getX() <= v.getWidth()
                                && event.getY() >= 0 && event.getY() <= v.getHeight()) break;
                        if (held == this) release();
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                    case MotionEvent.ACTION_POINTER_DOWN:
                        if (held == this) release();
                        break;
                }
                return true;
            });
            if (!openLine) ptt.setOnKeyListener((v, key, event) -> {
                if (key != KeyEvent.KEYCODE_ENTER && key != KeyEvent.KEYCODE_DPAD_CENTER
                        && key != KeyEvent.KEYCODE_SPACE) return false;
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) press(this);
                if (event.getAction() == KeyEvent.ACTION_UP && held == this) release();
                return true;
            });
            ptt.setOnClickListener(v -> {
                if (openLine) toggle(this);
                else if (service != null) service.listen(camera);
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(FILL, dp(76));
            params.topMargin = dp(16);
            box.addView(ptt, params);
            LinearLayout.LayoutParams outer = new LinearLayout.LayoutParams(FILL, WRAP);
            outer.bottomMargin = dp(14);
            list.addView(box, outer);
        }

        void update() {
            IntercomService.Receiver receiver = service == null ? null : service.receiver(camera.id);
            String text = receiver == null ? "Standby" : receiver.listeningStatus();
            if (receiver != null && receiver.live && muted) text = "Phone media muted";
            if (!text.contentEquals(state.getText())) state.setText(text);
            boolean live = receiver != null && receiver.live;
            state.setTextColor(live ? (muted ? CORAL : MINT) : MUTED);
            meter.level(live ? receiver.level : -1);
            ptt.setEnabled(service != null);
            if (pressed != (held == this)) {
                pressed = held == this;
                if (openLine) ptt.setContentDescription((pressed ? "Close line to " : "Open line to ") + camera.name);
                ptt.setBackground(ripple(pressed ? 0xffffca76 : MINT));
            }
            String caption;
            if (openLine) caption = pressed ? "Close line" : "Open line";
            else if (!pressed) caption = "Hold to talk";
            else caption = talk.sending ? "Talking…" : (talk.retrying ? "Retrying talk…" : "Connecting…");
            if (!caption.contentEquals(ptt.getText())) ptt.setText(caption);
        }
    }

    private final class Meter extends View {
        final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        int bars = -1;
        Meter() { super(MainActivity.this); }
        void level(int peak) {
            int value = peak < 0 ? -1 : Math.min(7, (int) Math.sqrt(peak / 48.0));
            if (value != bars) { bars = value; invalidate(); }
        }
        @Override protected void onDraw(android.graphics.Canvas canvas) {
            int middle = getHeight() / 2;
            for (int i = 0; i < 7; i++) {
                int x = dp(i * 6 + 2);
                int h = dp(3 + i);
                paint.setColor(i < bars ? MINT : 0xff3d5060);
                canvas.drawRoundRect(x, middle - h, x + dp(3), middle + h, dp(2), dp(2), paint);
            }
        }
    }

    private void cancelCheck() {
        if (checking != null) checking.close();
        checking = null;
    }

    private void verifyLogin(AlertDialog dialog, Camera original, Camera camera,
                             EditText name, EditText host, EditText pass, TextView feedback) {
        if (checking != null) return;
        Tapo connection = new Tapo();
        checking = connection;
        Button save = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        Button remove = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        View[] controls = {name, host, pass, save, remove};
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
            if (!address.matches("[a-zA-Z0-9][a-zA-Z0-9.-]{0,252}") || address.contains("..")) {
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
            verifyLogin(dialog, original, new Camera(id, title, address, password), name, host, pass, feedback);
        });
    }

    private boolean change(Camera original, Camera replacement) {
        List<Camera> updated = new ArrayList<>(cameras);
        if (replacement == null) updated.remove(original);
        else if (original == null) updated.add(replacement);
        else updated.set(updated.indexOf(original), replacement);
        try {
            store.save(updated);
        } catch (Exception e) {
            Toast.makeText(this, "Couldn’t save camera securely", Toast.LENGTH_LONG).show();
            return false;
        }
        if (service != null && original != null && service.receiver(original.id) != null) {
            if (replacement == null) {
                service.forget(original.id);
            } else if (!replacement.host.equals(original.host) || !replacement.password.equals(original.password)) {
                service.forget(original.id);
                service.listen(replacement);
            }
        }
        cameras = updated;
        rebuild();
        return true;
    }

    private EditText field(LinearLayout parent, String title, String hint, int input) {
        TextView label = label(title, 14, MUTED, true);
        pad(label, 0, 12, 0, 0);
        parent.addView(label);
        EditText field = new EditText(this);
        field.setId(View.generateViewId());
        label.setLabelFor(field.getId());
        field.setSingleLine();
        field.setInputType(input);
        field.setHint(hint);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(255)});
        parent.addView(field, FILL, WRAP);
        return field;
    }

    private LinearLayout column() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        return box;
    }

    private LinearLayout row() {
        LinearLayout box = new LinearLayout(this);
        box.setGravity(Gravity.CENTER_VERTICAL);
        return box;
    }

    private TextView label(String text, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextColor(color);
        view.setTextSize(size);
        if (bold) view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return view;
    }

    private Button button(String text, int fill, int color) {
        Button view = new Button(this);
        view.setAllCaps(false);
        view.setText(text);
        view.setTextSize(17);
        view.setTextColor(color);
        view.setBackground(ripple(fill));
        view.setStateListAnimator(null);
        pad(view, 18, 0, 18, 0);
        return view;
    }

    private GradientDrawable shape(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    private RippleDrawable ripple(int fill) {
        return new RippleDrawable(ColorStateList.valueOf(0x33ffffff), shape(fill, 16), null);
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private void pad(View v, int l, int t, int r, int b) { v.setPadding(dp(l), dp(t), dp(r), dp(b)); }
    private LinearLayout.LayoutParams stretch() { return new LinearLayout.LayoutParams(0, WRAP, 1); }
}

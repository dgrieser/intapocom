package dev.intapocom;

import android.app.AlertDialog;
import android.content.Intent;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class MainActivity extends IntercomActivity {
    interface LoginCheck {
        void verify(Tapo connection, Camera camera) throws Exception;
    }

    private LoginCheck login = Tapo::checkLogin;
    CameraPicker.Source discovery = found -> CameraPicker.scanLan(getSystemService(ConnectivityManager.class), found);
    private CameraPicker cameraPicker;
    private Tapo checking;
    private final List<Panel> panels = new ArrayList<>();
    private LinearLayout list;
    private TextView summary;
    private long nextVolumeCheck;
    private boolean muted;
    private Button stop;
    private final List<Camera> selection = new ArrayList<>();
    private boolean selecting;
    private ScrollView scroll;
    private LinearLayout bar, footer;
    private Button groupTalk, selectAll, groupSaveButton;
    private CameraGroup activeGroup;
    private BackupFlow backups;
    private LinearLayout modes;
    private Button pushMode, lineMode;

    @Override void initialize(Bundle state) {
        editing = state != null && state.getBoolean("editing");
        backups = new BackupFlow(this, this::restore);
        buildScreen();
        if (state == null) focusWidget(getIntent());
    }

    @Override void tilesChanged() {
        RoomWidget.refresh(this, grid());
    }

    @Override void restored() {
        tilesChanged();
        setTools(false, false);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (scroll != null) focusWidget(intent);
    }

    private void focusWidget(Intent intent) {
        String id = intent.getStringExtra(RoomWidget.ROOM);
        if (id == null) return;
        if (editing || selecting) setTools(false, false);
        for (Panel panel : panels) {
            if (!panel.target.id().equals(id)) continue;
            TileView tile = panel.tile;
            tile.post(() -> {
                if (!tile.isAttachedToWindow()) return;
                tile.requestRectangleOnScreen(new android.graphics.Rect(0, 0,
                        tile.getWidth(), tile.getHeight()), true);
                tile.animate().alpha(.55f).setDuration(150)
                        .withEndAction(() -> tile.animate().alpha(1f).setDuration(250).start()).start();
            });
            return;
        }
        tilesChanged();
    }

    @Override protected void onStop() {
        dismissPicker();
        super.onStop();
    }

    private void dismissPicker() {
        if (cameraPicker != null) cameraPicker.dismiss();
        cameraPicker = null;
    }

    @Override protected void onDestroy() {
        cancelCheck();
        super.onDestroy();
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

    private void setMode(boolean line) {
        if (openLine == line) return;
        endLine();
        openLine = line;
        store.display(meter, line);
        rebuild();
    }

    private void setTools(boolean edit, boolean select) {
        setTools(edit, select, null);
    }

    private void setTools(boolean edit, boolean select, Camera first) {
        endLine();
        editing = edit;
        selecting = select;
        activeGroup = null;
        selection.clear();
        if (first != null) selection.add(first);
        rebuild();
    }

    @Override void back() {
        if (editing || selecting) setTools(false, false);
        else finish();
    }

    @Override void refresh() {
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
            groupSaveButton.setEnabled(held == null && (activeGroup != null || selection.size() >= 2));
            groupSaveButton.setAlpha(groupSaveButton.isEnabled() ? 1f : .45f);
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
            if (cameras.size() > 1) tool("radio", "Select cameras", () -> setTools(false, true));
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

    private void selectGroup(CameraGroup group) {
        endLine();
        editing = false;
        activeGroup = group;
        selecting = true;
        selection.clear();
        selection.addAll(group.members(cameras));
        rebuild();
    }

    private void editGroup(CameraGroup original, List<Camera> members) {
        if (held != null) return;
        LinearLayout form = column();
        pad(form, 24, 0, 24, 8);
        EditText name = groupNameField(form, original);
        TileStyle[] draft = {original == null ? TileStyle.group() : original.style()};
        form.addView(styleButton(name, draft, true), FILL, dp(48));
        if (editing) {
            for (Camera c : cameras) {
                android.widget.CheckBox item = new android.widget.CheckBox(this);
                item.setText(c.name);
                item.setChecked(members.contains(c));
                item.setOnCheckedChangeListener((v, checked) -> {
                    if (checked) members.add(c);
                    else members.remove(c);
                });
                form.addView(item, FILL, dp(48));
            }
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);
        var builder = new AlertDialog.Builder(this).setTitle(original == null ? "Save group" : "Edit group")
                .setView(scroll).setPositiveButton("Save", null).setNegativeButton("Cancel", null);
        if (original != null) {
            builder.setNeutralButton("Delete", (d, w) -> new AlertDialog.Builder(this)
                    .setMessage("Delete " + original.name() + "? Cameras will be kept.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Delete", (dialog, which) -> {
                        if (deleteGroup(original)) setTools(editing, false);
                    }).show());
        }
        AlertDialog dialog = builder.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (saveGroup(original, name.getText().toString(), members, draft[0])) {
                dialog.dismiss();
                setTools(editing, false);
            }
        });
    }

    private void rebuild() {
        header();
        panels.clear();
        list.removeAllViews();
        footer.removeAllViews();
        scroll.setOnDragListener(null);
        if (editing) {
            LinearLayout actions = row();
            actions.addView(compact("Import", backups::startImport), stretch());
            Button export = compact("Export", () -> backups.startExport(settings()));
            Button watch = compact("Watch", () -> new WatchTransfer(this, settings()).choose());
            for (Button button : new Button[]{export, watch}) {
                actions.addView(new View(this), dp(8), 1);
                button.setEnabled(!cameras.isEmpty());
                button.setAlpha(button.isEnabled() ? 1f : .45f);
                actions.addView(button, stretch());
            }
            pad(actions, 0, 0, 0, 8);
            list.addView(actions);
            LinearLayout meterButton = row();
            meterButton.setContentDescription("Meter");
            meterButton.setFocusable(true);
            meterButton.setBackground(ripple(CARD));
            pad(meterButton, 16, 0, 14, 0);
            meterButton.addView(label("Meter", 15, MINT, true), stretch());
            TextView current = label(meterName(meter), 14, WHITE, false);
            pad(current, 0, 0, 12, 0);
            meterButton.addView(current);
            if (Build.VERSION.SDK_INT >= 30) meterButton.setStateDescription(meterName(meter));
            meterButton.addView(sample(meter), dp(84), dp(24));
            meterButton.addView(glyphs.icon(this, "chevron-right", 18, MUTED), dp(30), dp(24));
            meterButton.setOnClickListener(v -> chooseMeter());
            list.addView(meterButton, FILL, dp(52));
            list.addView(new View(this), 1, dp(8));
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
            TextView intro = label("Tap Add camera to scan your Wi-Fi or enter an address. You can also import an encrypted backup.", 17, MUTED, false);
            intro.setLineSpacing(dp(4), 1f);
            empty.addView(intro);
            if (!editing) {
                empty.addView(new View(this), 1, dp(22));
                empty.addView(compact("Import backup", backups::startImport), FILL, dp(48));
            }
            list.addView(empty);
        } else {
            if (selecting) {
                groupSaveButton = compact(activeGroup == null ? "Save group" : "Edit group · " + activeGroup.name(),
                        () -> editGroup(activeGroup, new ArrayList<>(selection)));
                groupSaveButton.setSingleLine(true);
                groupSaveButton.setEllipsize(android.text.TextUtils.TruncateAt.END);
                list.addView(groupSaveButton, FILL, dp(48));
                list.addView(new View(this), 1, dp(10));
            }
            List<TalkTarget> targets = selecting ? new ArrayList<>(cameras) : grid();
            int columns = getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT
                    ? 2 : Math.max(2, Math.min(5, getResources().getConfiguration().screenWidthDp / 176));
            List<TileView> views = new ArrayList<>();
            for (int i = 0; i < targets.size(); i += columns) {
                LinearLayout row = row();
                for (int col = 0; col < columns; col++) {
                    if (col > 0) row.addView(new View(this), dp(12), 1);
                    View cell = new View(this);
                    if (i + col < targets.size()) {
                        Panel panel = new Panel(targets.get(i + col));
                        panels.add(panel);
                        views.add(panel.tile);
                        cell = panel.tile;
                    }
                    row.addView(cell, new LinearLayout.LayoutParams(0, WRAP, 1));
                }
                list.addView(row);
                list.addView(new View(this), 1, dp(12));
            }
            if (editing) new TileOrder(this, scroll, views, targets, this::move);
            else if (!selecting) {
                String help = openLine ? "Tap to open a line. Tap again to close."
                        : "Hold to speak. Release to keep listening.";
                if (cameras.size() > 1) help += openLine ? "\nLong-press a tile to select a group."
                        : "\nLong-press the top of a tile to select a group.";
                hint(help);
            }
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

    private Backup.Settings settings() {
        return new Backup.Settings(new ArrayList<>(cameras), meter, openLine, new ArrayList<>(groups));
    }

    private String meterName(TileStyle.Meter type) {
        return switch (type) {
            case DOTS -> "Dots";
            case BARS -> "Bars";
            case LINE -> "Line";
            case WAVE -> "Wave";
            case SEGMENTS -> "Segments";
            case SPLIT -> "Split";
            case HIDDEN -> "Hidden";
        };
    }

    private LevelMeter sample(TileStyle.Meter type) {
        LevelMeter sample = new LevelMeter(this, type, MINT);
        sample.preview();
        return sample;
    }

    private void chooseMeter() {
        LinearLayout choices = column();
        pad(choices, 18, 8, 18, 8);
        ScrollView picker = new ScrollView(this);
        picker.addView(choices);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Volume meter")
                .setView(picker).setNegativeButton("Cancel", null).create();
        for (TileStyle.Meter type : TileStyle.Meter.values()) {
            LinearLayout item = row();
            item.setFocusable(true);
            item.setSelected(type == meter);
            item.setBackground(ripple(type == meter ? 0xff244745 : CARD));
            pad(item, 14, 0, 14, 0);
            item.addView(label(meterName(type), 16, type == meter ? MINT : WHITE, true), stretch());
            item.addView(sample(type), dp(84), dp(24));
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
        if (moveTile(from, to)) rebuild();
    }

    private final class Panel {
        final TalkTarget target;
        final List<Camera> members;
        final TileView tile;
        BroadcastMark check;

        Panel(TalkTarget target) {
            this.target = target;
            members = target.members(cameras);
            tile = new TileView(MainActivity.this, target.name(), target.style(), meter, editing,
                    target instanceof CameraGroup);
            if (editing) {
                tile.setContentDescription("Edit " + target.label());
                tile.setOnClickListener(v -> {
                    if (target instanceof CameraGroup group) editGroup(group, new ArrayList<>(members));
                    else edit((Camera) target);
                });
            } else if (selecting) {
                Camera camera = (Camera) target;
                int color = camera.style.color();
                check = new BroadcastMark(24, TileView.foreground(color), color);
                FrameLayout.LayoutParams mark = new FrameLayout.LayoutParams(dp(36), dp(36), Gravity.TOP | Gravity.END);
                mark.topMargin = dp(10);
                mark.setMarginEnd(dp(10));
                tile.addView(check.view, mark);
                tile.setOnClickListener(v -> {
                    if (held != null) return;
                    stopTalk();
                    if (!selection.remove(camera)) selection.add(camera);
                    refresh();
                });
            } else {
                bindTalk(tile, members);
                if (cameras.size() > 1) tile.enableGroupShortcut(openLine, () -> {
                    if (target instanceof CameraGroup group) selectGroup(group);
                    else setTools(false, true, (Camera) target);
                });
            }
        }

        void update() {
            if (editing) return;
            if (target instanceof CameraGroup group) {
                int live = 0, peak = -1;
                for (Camera member : members) {
                    var receiver = service == null ? null : service.receiver(member.id);
                    if (receiver != null && receiver.live) {
                        live++;
                        peak = Math.max(peak, receiver.level);
                    }
                }
                boolean talking = held == tile;
                String status = talking ? talk.sendingCount() + " of " + members.size() + " live"
                        : live == 0 ? "" : muted ? "Phone media muted" : live + " listening";
                String action = openLine ? (talking ? "Close line to " : "Open line to ") : "Hold to talk to ";
                show(action + "group " + group.name(), status, talking, live > 0, peak);
                return;
            }
            Camera camera = (Camera) target;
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
                check.setChecked(included);
                tile.setAlpha(included ? 1f : .63f);
            } else action = openLine ? (held == tile ? "Close line to " : "Open line to ") : "Hold to talk to ";
            show(action + camera.name, status, talking, live, live ? receiver.level : -1);
        }

        private void show(String description, String status, boolean talking, boolean live, int peak) {
            if (!android.text.TextUtils.equals(description, tile.getContentDescription())) tile.setContentDescription(description);
            if (Build.VERSION.SDK_INT >= 30 && !android.text.TextUtils.equals(status, tile.getStateDescription())) {
                tile.setStateDescription(status);
            }
            tile.setEnabled(service != null && (!selecting || held == null));
            tile.update(status, talking, live, peak);
        }
    }

    private void cancelCheck() {
        if (checking != null) checking.close();
        checking = null;
    }

    private void verifyLogin(AlertDialog dialog, Camera original, Camera camera,
                             EditText name, EditText host, EditText pass, Button appearance, Button scan, TextView feedback) {
        if (checking != null) return;
        Tapo connection = new Tapo();
        checking = connection;
        Button save = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        Button remove = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        View[] controls = {name, host, pass, appearance, scan, save, remove};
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

    private Button styleButton(EditText name, TileStyle[] draft, boolean group) {
        Button appearance = button("Tile style", draft[0].color(), TileView.foreground(draft[0].color()));
        appearance.setOnClickListener(v -> new Appearance(this, name.getText().toString().trim(), draft[0], meter, group,
                style -> {
                    draft[0] = style;
                    appearance.setBackground(ripple(style.color()));
                    appearance.setTextColor(TileView.foreground(style.color()));
                }).show());
        return appearance;
    }

    private void edit(Camera original) {
        endLine();
        boolean adding = original == null;
        LinearLayout form = column();
        pad(form, 24, 8, 24, 4);
        Button scan = button("Scan for cameras", 0xff244745, MINT);
        form.addView(scan, FILL, dp(48));
        EditText name = field(form, "Camera name", "Kitchen", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        TileStyle[] draft = {adding ? TileStyle.initial(cameras.size()) : original.style};
        Button appearance = styleButton(name, draft, false);
        form.addView(appearance, FILL, dp(48));
        EditText host = field(form, "Local IP or hostname", "192.168.1.20", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        EditText pass = field(form, "Tapo account password", adding ? "Password" : "Leave blank to keep",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        pass.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        TextView feedback = label("Checks the login directly with your camera. Saves credentials encrypted on this device.", 14, MUTED, false);
        scan.setOnClickListener(v -> {
            dismissPicker();
            cameraPicker = new CameraPicker(this, original, found -> {
                if (!host.getText().toString().trim().equals(found.host())) pass.setText("");
                pass.setHint(adding || !original.host.equals(found.host()) ? "Password" : "Leave blank to keep");
                host.setText(found.host());
                String title = name.getText().toString().trim();
                if (adding && (title.isEmpty() || title.equals(name.getTag()))) {
                    String suggestion = found.model() + " · " + found.host().substring(found.host().lastIndexOf('.') + 1);
                    name.setTag(suggestion);
                    name.setText(suggestion);
                }
                feedback.setTextColor(MUTED);
                feedback.setText(R.string.scan_confirm);
            });
            cameraPicker.show();
        });
        if (!adding) {
            name.setText(original.name);
            host.setText(original.host);
        }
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
        dialog.setOnDismissListener(d -> {
            dismissPicker();
            cancelCheck();
        });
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
            verifyLogin(dialog, original, new Camera(id, title, address, password, draft[0]), name, host, pass, appearance, scan, feedback);
        });
    }

    private boolean change(Camera original, Camera replacement) {
        if (!changeCamera(original, replacement)) return false;
        rebuild();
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
}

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
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

public final class MainActivity extends IntercomActivity {
    private int width, height;
    private ScrollView scroll;
    private LinearLayout body;
    private boolean home;
    private Button stop, speak;
    private TextView status;
    private LevelMeter level;
    private List<Camera> targets;
    private TalkTarget current;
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
            for (TalkTarget target : grid()) {
                if (id.equals(target.id())) {
                    open(target);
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

    private void editTiles() {
        page(false);
        text("Edit tiles", 17, WHITE);
        for (TalkTarget item : grid()) action(item.label(), () -> editTile(item));
        action("Back", this::home);
    }

    private void editTile(TalkTarget item) {
        page(false);
        text(item.label(), 16, WHITE);
        chip("Tile style", item.style().color(), Honeycomb.ink(item.style().color()), () ->
                styleEditor(item.name(), item instanceof CameraGroup, item.style(), style -> {
                    if (item instanceof CameraGroup group) {
                        if (saveGroup(group, group.name(), group.members(cameras), style)) home();
                    } else {
                        Camera c = (Camera) item;
                        if (changeCamera(c, new Camera(c.id, c.name, c.host, c.password, style))) home();
                    }
                }, () -> editTile(item)));
        action("Move", () -> {
            page(false);
            text("Move " + item.name() + " to", 15, WHITE);
            List<TalkTarget> order = grid();
            int from = order.indexOf(item);
            for (int i = 0; i < order.size(); i++) {
                int to = i;
                action((i + 1) + " · " + order.get(i).label(), () -> {
                    if (from == to || moveTile(from, to)) home();
                });
            }
            action("Cancel", () -> editTile(item));
        });
        if (item instanceof CameraGroup saved) action("Edit group", () -> group(saved));
        else action("Edit camera", () -> setup((Camera) item));
        action("Back", this::editTiles);
    }

    private void styleEditor(String title, boolean group, TileStyle style,
                             Consumer<TileStyle> apply, Runnable cancel) {
        page(false);
        new WatchAppearance(this, body, style, value -> {
            int size = switch (value.size()) {
                case SMALL -> 54;
                case STANDARD -> 66;
                case LARGE -> 78;
                case XL -> 90;
            };
            View preview = face(title.isEmpty() ? "Group" : title, value, group, size);
            preview.setLayoutParams(new LinearLayout.LayoutParams(dp(size), dp(size)));
            return preview;
        }, apply, cancel);
    }

    private void tiles() {
        page(false);
        text("Watch tiles", 17, WHITE);
        for (int i = 0; i < RoomTile.SLOTS.size(); i++) {
            int slot = i;
            action("Intapocom " + (i + 1), () -> pickTile(slot));
        }
        action("Back", this::home);
    }

    private void pickTile(int slot) {
        if (cameras.isEmpty()) {
            home();
            toast("Add or receive cameras first");
            return;
        }
        page(false);
        text("Intapocom " + (slot + 1), 16, WHITE);
        text("Choose up to " + Honeycomb.CAPACITY + " in order. Tap again to remove.", 12, MUTED);
        List<TalkTarget> all = grid();
        List<TalkTarget> selected = RoomTile.rooms(this, slot, all);
        List<Button> choices = new ArrayList<>();
        Button save = chip("Save", MINT, INK, () -> {
            RoomTile.assign(this, slot, selected);
            tiles();
        });
        save.setEnabled(!selected.isEmpty());
        for (TalkTarget c : all) {
            Button item = action(c.label(), () -> {});
            choices.add(item);
            markRoom(item, c, selected.indexOf(c));
            item.setOnClickListener(v -> {
                if (!selected.remove(c)) {
                    if (selected.size() == Honeycomb.CAPACITY) {
                        toast("Unselect a room first");
                        return;
                    }
                    selected.add(c);
                }
                for (int i = 0; i < all.size(); i++) {
                    markRoom(choices.get(i), all.get(i), selected.indexOf(all.get(i)));
                }
                save.setEnabled(!selected.isEmpty());
            });
        }
        action("Clear selection", () -> {
            selected.clear();
            for (int i = 0; i < all.size(); i++) markRoom(choices.get(i), all.get(i), -1);
            save.setEnabled(false);
        });
        action("Automatic", () -> {
            RoomTile.assign(this, slot, Collections.emptyList());
            tiles();
        });
        action("Cancel", this::tiles);
    }

    private void markRoom(Button item, TalkTarget target, int index) {
        boolean on = index >= 0;
        item.setSelected(on);
        item.setText(on ? getString(R.string.selected_room, index + 1, target.label()) : target.label());
        item.setBackground(ripple(on ? 0xff244745 : CARD));
        item.setTextColor(on ? MINT : WHITE);
    }

    private boolean wifi() {
        return !(getApplication() instanceof WatchApp app) || app.ready();
    }

    @Override void back() {
        if (home) finish();
        else home();
    }

    @Override void tilesChanged() { RoomTile.update(this); }

    @Override void restored() { tilesChanged(); home(); }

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
        current = null;
        status = null;
        level = null;
        stop = speak = null;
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
        Button b = makeChip(caption, fill, ink, action);
        body.addView(b);
        return b;
    }

    private Button makeChip(String caption, int fill, int ink, Runnable action) {
        Button b = button(caption, fill, ink);
        b.setTextSize(14);
        b.setMaxLines(2);
        b.setEllipsize(TextUtils.TruncateAt.END);
        b.setMinWidth(0);
        b.setMinHeight(0);
        pad(b, 7, 0, 7, 0);
        b.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(home ? dp(width * 6 / 7) : FILL, dp(48));
        lp.topMargin = dp(5);
        b.setLayoutParams(lp);
        return b;
    }

    private Button action(String label, Runnable task) { return chip(label, CARD, WHITE, task); }

    private void addStop() {
        stop = chip(glyphs.symbol("circle-stop"), 0xff402125, CORAL, () -> {
            if (service != null) service.stopAll();
            refresh();
        });
        glyphs.styleIcon(stop, 23);
        stop.setContentDescription("Stop all");
    }

    private void home() {
        page(true);
        boolean compact = height < 190;
        int side = Math.min(width, height);
        List<TalkTarget> items = grid();
        Honeycomb grid = new Honeycomb(side, items);
        boolean headingFits = grid.height < side * .75f;
        int top = headingFits ? height / 12 : (height - grid.firstScreenHeight) / 2;
        pad(body, 0, top, 0, height / 7);
        if (headingFits) {
            LinearLayout heading = row();
            heading.setGravity(Gravity.CENTER);
            heading.addView(glyphs.icon(this, "audio-lines", 17, MINT), dp(23), dp(22));
            TextView brand = label("Intapocom", compact ? 14 : 16, WHITE, true);
            pad(brand, 4, 0, 0, 0);
            heading.addView(brand);
            body.addView(heading, FILL, dp(compact ? 21 : 24));
        }
        if (!cameras.isEmpty()) {
            status = text("", 12, MUTED);
            addStop();
            FrameLayout bubbles = new FrameLayout(this);
            for (int i = 0; i < items.size(); i++) {
                Honeycomb.Cell cell = grid.cells.get(i);
                int size = dp(cell.touch());
                var lp = new FrameLayout.LayoutParams(size, size, Gravity.TOP | Gravity.START);
                lp.setMarginStart(dp(cell.left()));
                lp.topMargin = dp(cell.top());
                bubbles.addView(bubble(items.get(i), cell.diameter()), lp);
            }
            body.addView(bubbles, dp(side), dp(grid.height));
            if (items.size() >= 3) {
                scroll.setOnScrollChangeListener((v, x, y, oldX, oldY) -> scaleBubbles(bubbles, grid));
                bubbles.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> scaleBubbles(bubbles, grid));
            }
            body.addView(new View(this), FILL, dp(6));
            if (cameras.size() > 1) {
                Button group = action("Group talk", this::group);
                group.setLayoutParams(new LinearLayout.LayoutParams(dp(width * 52 / 100), dp(40)));
                if (compact) group.setTextSize(12);
            }
            chip(openLine ? "Mode · Open line" : "Mode · Hold", CARD, MINT, this::mode);
            action("Edit tiles", this::editTiles);
            action("Watch tiles", this::tiles);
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

    private void scaleBubbles(FrameLayout bubbles, Honeycomb grid) {
        if (!home || scroll == null) return;
        float density = getResources().getDisplayMetrics().density;
        double center = (scroll.getScrollY() + scroll.getHeight() / 2.0 - bubbles.getTop()) / density;
        for (int i = 0; i < grid.cells.size(); i++) {
            View face = ((FrameLayout) bubbles.getChildAt(i)).getChildAt(0);
            float scale = grid.scale(grid.cells.get(i), center);
            face.setScaleX(scale);
            face.setScaleY(scale);
        }
    }

    private View bubble(TalkTarget target, int size) {
        FrameLayout cell = new FrameLayout(this);
        boolean group = target instanceof CameraGroup;
        cell.setContentDescription((group ? "Talk to group " : "Talk to ") + target.name());
        cell.setFocusable(true);
        cell.setOnClickListener(v -> open(target));
        cell.setOnLongClickListener(v -> {
            if (target instanceof CameraGroup saved) group(saved);
            else editTile(target);
            return true;
        });
        cell.addView(face(target.name(), target.style(), group, size),
                new FrameLayout.LayoutParams(dp(size), dp(size), Gravity.CENTER));
        return cell;
    }

    private View face(String name, TileStyle style, boolean group, int size) {
        int fill = style.color(), ink = Honeycomb.ink(fill);
        LinearLayout disk = column();
        disk.setGravity(Gravity.CENTER);
        disk.setBackground(circle(fill));
        TileStyle.Display display = style.display();
        if (display != TileStyle.Display.TITLE) {
            int icon = Honeycomb.iconSize(size, display);
            disk.addView(glyphs.icon(this, style.glyph(), icon, ink), FILL, dp(icon + (group ? 2 : 5)));
        }
        if (display != TileStyle.Display.GLYPH) {
            TextView title = label(name, display == TileStyle.Display.TITLE ? 14 : 12, ink, true);
            title.setMaxLines(display == TileStyle.Display.TITLE ? 2 : 1);
            title.setGravity(Gravity.CENTER);
            title.setEllipsize(TextUtils.TruncateAt.END);
            title.setIncludeFontPadding(false);
            boolean both = display == TileStyle.Display.BOTH;
            title.setAutoSizeTextTypeUniformWithConfiguration(9, both ? 12 : 14, 1, TypedValue.COMPLEX_UNIT_SP);
            disk.addView(title, dp(Honeycomb.labelWidth(size, group)), dp(both ? 16 : Math.min(size - 12, 36)));
        }
        if (group) {
            var ring = getDrawable(R.drawable.group_ring).mutate();
            ring.setTint(ink);
            disk.setForeground(ring);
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
        endLine();
        openLine = line;
        store.display(meter, openLine);
        if (current == null) home();
        else open(current);
    }

    private String groupAction(List<Camera> selected) {
        return selected.isEmpty() ? "All cameras" : "Use selected (" + selected.size() + ")";
    }

    private void group() { group(null); }

    private void group(CameraGroup original) {
        group(original, original == null ? new ArrayList<>() : original.members(cameras));
    }

    private void group(CameraGroup original, List<Camera> selected) {
        page(false);
        text(original == null ? "Group talk" : original.name(), 17, WHITE);
        Button ready = chip(groupAction(selected), MINT, INK,
                () -> intercom(new ArrayList<>(selected.isEmpty() ? cameras : selected)));
        Button save = makeChip(original == null ? "Save group" : "Edit group", CARD, WHITE,
                () -> nameGroup(original, selected));
        save.setEnabled(selected.size() >= 2);
        save.setAlpha(save.isEnabled() ? 1f : .45f);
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
            Runnable update = () -> {
                boolean on = selected.contains(c);
                item.setSelected(on);
                item.setBackground(ripple(on ? 0xff244745 : CARD));
                title.setTextColor(on ? MINT : WHITE);
                mark.setChecked(on);
            };
            update.run();
            item.setOnClickListener(v -> {
                if (!selected.remove(c)) selected.add(c);
                update.run();
                ready.setText(groupAction(selected));
                save.setEnabled(selected.size() >= 2);
                save.setAlpha(save.isEnabled() ? 1f : .45f);
            });
        }
        body.addView(save);
        if (original == null && !groups.isEmpty()) {
            text("Edit groups", 15, WHITE);
            for (CameraGroup saved : groups) action(saved.name(), () -> group(saved));
        }
        action("Back", this::home);
    }

    private void nameGroup(CameraGroup original, List<Camera> selected) {
        nameGroup(original, selected, original == null ? "" : original.name(),
                original == null ? TileStyle.group() : original.style());
    }

    private void nameGroup(CameraGroup original, List<Camera> selected, String title, TileStyle style) {
        page(false);
        EditText name = groupNameField(body, original);
        name.setText(title);
        chip("Tile style", style.color(), Honeycomb.ink(style.color()), () -> {
            String draft = name.getText().toString();
            styleEditor(draft, true, style, value -> nameGroup(original, selected, draft, value),
                    () -> nameGroup(original, selected, draft, style));
        });
        chip("Save", MINT, INK, () -> {
            if (saveGroup(original, name.getText().toString(), selected, style)) home();
        });
        if (original != null) chip("Delete group", CARD, CORAL, () -> {
            page(false);
            text("Delete " + original.name() + "?", 16, WHITE);
            text("Cameras will be kept.", 13, MUTED);
            chip("Delete", CARD, CORAL, () -> { if (deleteGroup(original)) home(); });
            action("Cancel", () -> group(original, selected));
        });
        action("Cancel", () -> group(original, selected));
    }

    private void open(TalkTarget target) {
        intercom(target.members(cameras), target);
    }

    private void intercom(List<Camera> rooms) {
        intercom(rooms, rooms.size() == 1 ? rooms.get(0) : null);
    }

    private void intercom(List<Camera> rooms, TalkTarget target) {
        boolean single = target != null;
        boolean compact = single && height < 190;
        if (single) {
            List<TalkTarget> order = grid();
            page(false, new CameraPage(this, order.indexOf(target), order.size(), target.style().color(),
                    index -> open(order.get(index)), () -> choose(!openLine)));
        } else {
            page(false);
            pad(body, width / 10, 8, width / 10, 16);
        }
        current = target;
        targets = rooms;
        String title = single ? target.name() : rooms.size() + " cameras";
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
            speak = button("", target.style().color(), INK);
            pad(speak, 0, 0, 0, 0);
            glyphs.styleIcon(speak, size / 2);
            body.addView(speak, dp(size), dp(size));
        } else {
            status.setMaxLines(2);
            speak = chip("", MINT, INK, () -> {});
            glyphs.styleIcon(speak, 32);
            speak.getLayoutParams().height = dp(Math.max(52, Math.min(76, height - 147)));
        }
        // Give a swipe starting on the microphone time to cancel the press.
        bindTalk(speak, rooms, single ? 200 : 0);
        level = new LevelMeter(this, meter, MINT);
        body.addView(level, dp(80), dp(single ? meterHeight : 18));
        addStop();
        stop.setLayoutParams(new LinearLayout.LayoutParams(dp(width * (single ? 42 : 50) / 100), dp(single ? stopHeight : 40)));
        refresh();
    }

    private void updateTalkButton(boolean live) {
        String caption = openLine ? (live ? "Close line" : "Open line") : (live ? "Talking…" : "Hold to talk");
        if (caption.equals(speak.getContentDescription())) return;
        speak.setContentDescription(caption);
        speak.setText(glyphs.symbol(openLine ? (live ? "phone-off" : "phone") : "mic"));
        boolean single = current != null;
        int fill = live ? CORAL : single ? current.style().color() : MINT;
        speak.setBackground(single ? circle(fill) : ripple(fill));
        speak.setTextColor(Honeycomb.ink(fill));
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
            else if (current instanceof CameraGroup && "Ready".equals(note)) note = targets.size() + " cameras";
            level.level(peak);
            if (live) note = targets.size() == 1 ? talk.micStatus()
                    : talk.sendingCount() + " of " + targets.size() + " live";
        }
        if (!wifi()) note = "Waiting for Wi-Fi";
        if (home && (cameras.size() + groups.size() > 2 || height < 190)) {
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
        text("Stops audio and replaces cameras, groups and settings.", 13, MUTED);
        for (Camera c : settings.cameras()) text(c.name + "\n" + c.host, 13, WHITE);
        for (CameraGroup group : settings.groups()) text("Group · " + group.name(), 13, MINT);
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
        if (!changeCamera(old, replacement)) return;
        if (old != null && service != null) service.forget(old.id);
        home();
        if (old == null && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) permissions();
    }

    private void toast(String message) { Toast.makeText(this, message, Toast.LENGTH_LONG).show(); }
}

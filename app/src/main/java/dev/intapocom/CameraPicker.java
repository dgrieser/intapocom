package dev.intapocom;

import android.app.AlertDialog;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.IOException;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.util.function.Consumer;

import static dev.intapocom.UiActivity.*;

final class CameraPicker {
    interface Source {
        void scan(Consumer<TapoDiscovery.Found> found) throws Exception;
    }

    private static final class NoLan extends IOException {}

    static void scanLan(ConnectivityManager manager, Consumer<TapoDiscovery.Found> found) throws Exception {
        Network network = manager.getActiveNetwork();
        if (network == null) throw new NoLan();
        NetworkCapabilities caps = manager.getNetworkCapabilities(network);
        LinkProperties links = manager.getLinkProperties(network);
        if (caps == null || links == null || !(caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))) throw new NoLan();
        for (LinkAddress link : links.getLinkAddresses()) {
            int prefix = link.getPrefixLength();
            if (!(link.getAddress() instanceof Inet4Address ip) || prefix < 1 || prefix > 30) continue;
            try (DatagramSocket socket = new DatagramSocket()) {
                network.bindSocket(socket);
                new TapoDiscovery(ip, prefix).scan(socket, found);
            }
            return;
        }
        throw new NoLan();
    }

    private final MainActivity ui;
    private final Camera original;
    private final Consumer<TapoDiscovery.Found> select;
    private final AlertDialog dialog;
    private final LinearLayout results;
    private final TextView status;
    private final ProgressBar progress;
    private Thread worker;

    CameraPicker(MainActivity ui, Camera original, Consumer<TapoDiscovery.Found> select) {
        this.ui = ui;
        this.original = original;
        this.select = select;
        LinearLayout content = ui.column();
        ui.pad(content, 20, 12, 20, 0);
        LinearLayout header = ui.row();
        progress = new ProgressBar(ui, null, android.R.attr.progressBarStyleSmall);
        header.addView(progress, ui.dp(22), ui.dp(22));
        status = ui.label("", 15, MUTED, false);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        ui.pad(status, 8, 0, 0, 0);
        header.addView(status, ui.stretch());
        content.addView(header);
        ScrollView scroll = new ScrollView(ui);
        results = ui.column();
        scroll.addView(results);
        content.addView(scroll, FILL, WRAP);
        dialog = new AlertDialog.Builder(ui).setTitle("Nearby cameras").setView(content)
                .setNegativeButton("Cancel", null).setPositiveButton("Scan again", null).create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.setOnDismissListener(d -> stop());
    }

    void show() {
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> start());
        start();
    }

    void dismiss() {
        stop();
        dialog.dismiss();
    }

    private void stop() {
        if (worker != null) worker.interrupt();
        worker = null;
    }

    private void start() {
        stop();
        results.removeAllViews();
        status.setText(R.string.scanning);
        progress.setVisibility(View.VISIBLE);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        worker = new Thread(() -> {
            Thread current = Thread.currentThread();
            int error = 0;
            try {
                ui.discovery.scan(camera -> ui.runOnUiThread(() -> {
                    if (current == worker && dialog.isShowing()) add(camera);
                }));
            } catch (NoLan e) {
                error = R.string.scan_no_network;
            } catch (Exception e) {
                error = R.string.scan_failed;
            }
            int result = error;
            ui.runOnUiThread(() -> {
                if (current != worker || !dialog.isShowing()) return;
                worker = null;
                progress.setVisibility(View.GONE);
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                int count = results.getChildCount();
                if (count > 0) status.setText(ui.getResources().getQuantityString(R.plurals.cameras_found, count, count));
                else status.setText(result == 0 ? R.string.scan_empty : result);
            });
        }, "tapo-discovery");
        worker.start();
    }

    private void add(TapoDiscovery.Found camera) {
        Camera saved = null;
        for (Camera c : ui.cameras) {
            if (c.host.equals(camera.host())) saved = c;
        }
        boolean available = saved == null || saved == original;
        LinearLayout row = ui.row();
        row.setBackground(ui.ripple(0xff23313f));
        ui.pad(row, 12, 10, 12, 10);
        row.addView(ui.glyphs.icon(ui, "cctv", 22, available ? MINT : MUTED), ui.dp(28), ui.dp(30));
        LinearLayout details = ui.column();
        ui.pad(details, 10, 0, 4, 0);
        details.addView(ui.label(camera.model(), 16, WHITE, true));
        details.addView(ui.label(camera.host(), 14, MUTED, false));
        if (saved != null) details.addView(ui.label(saved == original ? "Current address"
                : "Already added · " + saved.name, 13, MUTED, false));
        row.addView(details, ui.stretch());
        row.addView(ui.glyphs.icon(ui, available ? "chevron-right" : "check", 18, MUTED), ui.dp(22), ui.dp(24));
        if (available) {
            row.setFocusable(true);
            row.setOnClickListener(v -> {
                dismiss();
                select.accept(camera);
            });
        } else {
            row.setEnabled(false);
            row.setAlpha(.7f);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(FILL, WRAP);
        lp.topMargin = ui.dp(8);
        results.addView(row, lp);
    }
}

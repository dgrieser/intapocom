package dev.intapocom;

import android.app.AlertDialog;
import android.text.InputFilter;
import android.text.InputType;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import com.google.android.gms.wearable.Node;
import com.google.android.gms.wearable.Wearable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class WatchTransfer {
    private final UiActivity ui;
    private final Backup.Settings settings;

    WatchTransfer(UiActivity ui, Backup.Settings settings) {
        this.ui = ui;
        this.settings = settings;
    }

    void choose() {
        Wearable.getNodeClient(ui).getConnectedNodes().addOnSuccessListener(ui, nodes -> {
            List<Node> nearby = new ArrayList<>();
            for (Node node : nodes) if (node.isNearby()) nearby.add(node);
            if (nearby.isEmpty()) {
                message("No nearby watch. Check the Bluetooth connection.");
            } else if (nearby.size() == 1) {
                ask(nearby.get(0));
            } else {
                String[] names = new String[nearby.size()];
                for (int i = 0; i < names.length; i++) names[i] = nearby.get(i).getDisplayName();
                new AlertDialog.Builder(ui).setTitle("Choose watch")
                        .setItems(names, (d, i) -> ask(nearby.get(i))).show();
            }
        }).addOnFailureListener(ui, e -> message("Wear OS unavailable. Check Google Play services and pairing."));
    }

    private void ask(Node node) {
        LinearLayout form = ui.column();
        ui.pad(form, 24, 10, 24, 4);
        form.addView(ui.label("Open Intapocom on " + node.getDisplayName()
                + " and tap Receive from phone. Enter the code to send all groups and camera settings, including passwords.", 15, UiActivity.MUTED, false));
        EditText code = ui.field(form, "Watch code", "8 digits", InputType.TYPE_CLASS_NUMBER);
        code.setFilters(new InputFilter[]{new InputFilter.LengthFilter(8)});
        code.setSaveEnabled(false);
        code.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        AlertDialog dialog = new AlertDialog.Builder(ui).setTitle("Send to watch").setView(form)
                .setPositiveButton("Send", null).setNegativeButton("Cancel", null).create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (code.length() != 8) { code.setError("Enter all eight digits"); return; }
            char[] password = new char[8];
            code.getText().getChars(0, 8, password, 0);
            code.getText().clear();
            dialog.dismiss();
            new Thread(() -> {
                try {
                    byte[] encrypted = Backup.encrypt(settings, password);
                    if (encrypted.length > Backup.MESSAGE_LIMIT) {
                        message("Too many settings to send in one watch message");
                        return;
                    }
                    Wearable.getMessageClient(ui).sendMessage(node.getId(), Backup.WATCH_PATH, encrypted)
                            .addOnSuccessListener(id -> message("Sent. Check your watch to finish."))
                            .addOnFailureListener(e -> message("Couldn’t send. Open Receive from phone and try again."));
                } catch (Exception e) {
                    message("Couldn’t prepare watch transfer");
                } finally {
                    Arrays.fill(password, (char) 0);
                }
            }, "watch-transfer").start();
        });
    }

    private void message(String text) {
        ui.runOnUiThread(() -> Toast.makeText(ui.getApplicationContext(), text, Toast.LENGTH_LONG).show());
    }
}

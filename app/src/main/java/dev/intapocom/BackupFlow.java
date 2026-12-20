package dev.intapocom;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.function.Consumer;

import static dev.intapocom.UiActivity.*;

final class BackupFlow {
    private static final int EXPORT = 401, IMPORT = 402;
    private final UiActivity ui;
    private final Consumer<Backup.Settings> restore;
    byte[] pending;

    BackupFlow(UiActivity ui, Consumer<Backup.Settings> restore) {
        this.ui = ui;
        this.restore = restore;
        if (ui.getLastNonConfigurationInstance() instanceof byte[] data) pending = data;
    }

    void startExport(Backup.Settings settings) { password(settings, null); }

    void startImport() {
        choose(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*"), IMPORT);
    }

    private void choose(Intent intent, int request) {
        try {
            ui.startActivityForResult(intent.addCategory(Intent.CATEGORY_OPENABLE), request);
        } catch (RuntimeException e) {
            pending = null;
            message("File picker unavailable");
        }
    }

    void result(int request, int code, Intent data) {
        if (request != EXPORT && request != IMPORT) return;
        byte[] encrypted = pending;
        pending = null;
        if (code != Activity.RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (!"content".equals(uri.getScheme())) {
            message("Select a document with the Android file picker");
        } else if (request == IMPORT) {
            password(null, uri);
        } else if (encrypted == null) {
            message("Export interrupted. Please export again.");
        } else {
            new Thread(() -> {
                try (OutputStream out = ui.getContentResolver().openOutputStream(uri, "wt")) {
                    if (out == null) throw new java.io.IOException();
                    out.write(encrypted);
                } catch (Exception e) {
                    message("Couldn’t write backup. Try a different location.");
                    return;
                }
                message("Encrypted backup saved");
            }, "backup-write").start();
        }
    }

    private void message(String text) {
        ui.runOnUiThread(() -> Toast.makeText(ui.getApplicationContext(), text, Toast.LENGTH_LONG).show());
    }

    private EditText secret(LinearLayout form, String title) {
        EditText field = ui.field(form, title, "Password", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        field.setSaveEnabled(false);
        return field;
    }

    private void password(Backup.Settings settings, Uri source) {
        boolean export = settings != null;
        LinearLayout form = ui.column();
        ui.pad(form, 24, 12, 24, 4);
        form.addView(ui.label(export
                ? "Includes camera passwords, tile order and appearance. Use a long, unique password. It cannot be recovered."
                : "Enter the password used to export this file. You can review it before replacing your cameras.", 15, MUTED, false));
        EditText pass = secret(form, "Backup password");
        EditText again = export ? secret(form, "Confirm password") : null;
        TextView status = ui.label("", 14, CORAL, false);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        form.addView(status);
        ScrollView scroll = new ScrollView(ui);
        scroll.addView(form);
        String action = export ? "Choose file" : "Unlock";
        AlertDialog dialog = new AlertDialog.Builder(ui).setTitle(export ? "Export backup" : "Import backup")
                .setView(scroll).setPositiveButton(action, null).setNegativeButton("Cancel", null).create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.setOnDismissListener(d -> {
            pass.getText().clear();
            if (again != null) again.getText().clear();
        });
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (pass.length() == 0) { pass.setError("Enter a password"); return; }
            if (again != null && !android.text.TextUtils.equals(pass.getText(), again.getText())) {
                again.setError("Passwords don’t match");
                return;
            }
            char[] chars = new char[pass.length()];
            pass.getText().getChars(0, chars.length, chars, 0);
            v.setEnabled(false);
            pass.setEnabled(false);
            if (again != null) again.setEnabled(false);
            status.setTextColor(MINT);
            status.setText(export ? "Encrypting…" : "Checking backup…");
            new Thread(() -> {
                try {
                    if (export) {
                        byte[] bytes = Backup.encrypt(settings, chars);
                        ui.runOnUiThread(() -> {
                            if (!valid(dialog)) return;
                            dialog.dismiss();
                            pending = bytes;
                            choose(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/octet-stream")
                                    .putExtra(Intent.EXTRA_TITLE, "Intapocom.intapocom"), EXPORT);
                        });
                    } else {
                        Backup.Settings decoded;
                        try (InputStream input = ui.getContentResolver().openInputStream(source)) {
                            decoded = Backup.decrypt(input, chars);
                        }
                        ui.runOnUiThread(() -> {
                            if (!valid(dialog)) return;
                            dialog.dismiss();
                            confirm(decoded);
                        });
                    }
                } catch (Exception e) {
                    ui.runOnUiThread(() -> {
                        if (!valid(dialog)) return;
                        v.setEnabled(true);
                        pass.setEnabled(true);
                        if (again != null) again.setEnabled(true);
                        status.setTextColor(CORAL);
                        status.setText(export ? "Couldn’t encrypt backup."
                                : "Wrong password or unreadable backup. No changes made.");
                    });
                } finally {
                    Arrays.fill(chars, (char) 0);
                }
            }, "backup-crypto").start();
        });
    }

    private boolean valid(AlertDialog dialog) {
        return dialog.isShowing() && !ui.isFinishing() && !ui.isDestroyed();
    }

    private void confirm(Backup.Settings settings) {
        StringBuilder text = new StringBuilder("This stops all audio and replaces all cameras, groups, passwords and tile settings. Only restore trusted files.\n");
        for (Camera c : settings.cameras()) text.append("\n•  ").append(c.name).append("  ·  ").append(c.host);
        for (CameraGroup group : settings.groups()) text.append("\n•  Group · ").append(group.name());
        AlertDialog dialog = new AlertDialog.Builder(ui).setTitle("Restore backup?").setMessage(text)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Replace all", (d, w) -> restore.accept(settings)).create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.show();
    }
}

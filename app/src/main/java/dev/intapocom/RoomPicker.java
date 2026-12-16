package dev.intapocom;

import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import java.util.List;

public final class RoomPicker extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setResult(RESULT_CANCELED);
        int id = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        var manager = AppWidgetManager.getInstance(this);
        var info = manager.getAppWidgetInfo(id);
        if (info == null || !new ComponentName(this, RoomWidget.class).equals(info.provider)) {
            finish();
            return;
        }
        List<Camera> cameras;
        try {
            cameras = new CameraStore(this).load();
        } catch (Exception unavailable) {
            Toast.makeText(this, "Unlock and try again", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        if (cameras.isEmpty()) {
            Toast.makeText(this, "Add a camera in Intapocom first", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        String[] names = cameras.stream().map(c -> c.name).toArray(String[]::new);
        new AlertDialog.Builder(this).setTitle(R.string.widget_choose)
                .setItems(names, (dialog, index) -> {
                    RoomWidget.bindings(this).edit().putString(String.valueOf(id), cameras.get(index).id).apply();
                    RoomWidget.render(this, manager, id, cameras);
                    setResult(RESULT_OK, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id));
                    finish();
                }).setOnCancelListener(dialog -> finish()).show();
    }
}

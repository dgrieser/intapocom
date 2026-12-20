package dev.intapocom;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.widget.RemoteViews;

import java.util.Collections;
import java.util.List;

public final class RoomWidget extends AppWidgetProvider {
    static final String ROOM = "dev.intapocom.WIDGET_ROOM";

    static SharedPreferences bindings(Context context) {
        return context.getSharedPreferences("roomWidgets", Context.MODE_PRIVATE);
    }

    static void refresh(Context context, List<TalkTarget> targets) {
        var manager = AppWidgetManager.getInstance(context);
        for (int id : manager.getAppWidgetIds(new ComponentName(context, RoomWidget.class))) {
            render(context, manager, id, targets);
        }
    }

    static void render(Context context, AppWidgetManager manager, int id, List<TalkTarget> targets) {
        String selected = bindings(context).getString(String.valueOf(id), null);
        TalkTarget room = null;
        for (TalkTarget c : targets) if (c.id().equals(selected)) room = c;
        RemoteViews view = new RemoteViews(context.getPackageName(), R.layout.room_widget);
        Intent open;
        if (room == null) {
            view.setTextViewText(R.id.room_widget, context.getString(R.string.widget_choose));
            open = new Intent(context, RoomPicker.class).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
        } else {
            view.setTextViewText(R.id.room_widget, room.label());
            open = new Intent(context, MainActivity.class).putExtra(ROOM, room.id())
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        }
        view.setOnClickPendingIntent(R.id.room_widget, PendingIntent.getActivity(context, id, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        manager.updateAppWidget(id, view);
    }

    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        var result = goAsync();
        new Thread(() -> {
            try {
                List<TalkTarget> rooms;
                try {
                    rooms = new CameraStore(context).targets();
                } catch (Exception unavailable) {
                    rooms = Collections.emptyList();
                }
                for (int id : ids) render(context, manager, id, rooms);
            } finally {
                result.finish();
            }
        }, "widget-refresh").start();
    }

    @Override public void onDeleted(Context context, int[] ids) {
        var edit = bindings(context).edit();
        for (int id : ids) edit.remove(String.valueOf(id));
        edit.apply();
    }
}

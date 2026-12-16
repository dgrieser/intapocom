package dev.intapocom;

import android.app.PendingIntent;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.RemoteException;

import androidx.wear.watchface.complications.data.*;
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceService;
import androidx.wear.watchface.complications.datasource.ComplicationRequest;

public final class IntercomShortcut extends ComplicationDataSourceService {
    private ComplicationData icon(boolean live) {
        var image = new MonochromaticImage.Builder(Icon.createWithResource(this, R.drawable.wave)).build();
        var label = new PlainComplicationText.Builder("Open Intapocom").build();
        var builder = new MonochromaticImageComplicationData.Builder(image, label);
        if (live) {
            Intent open = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            builder.setTapAction(PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE));
        }
        return builder.build();
    }

    @Override public ComplicationData getPreviewData(ComplicationType type) {
        return type == ComplicationType.MONOCHROMATIC_IMAGE ? icon(false) : null;
    }

    @Override public void onComplicationRequest(ComplicationRequest request, ComplicationRequestListener listener) {
        try {
            listener.onComplicationData(icon(true));
        } catch (RemoteException disconnected) {
            // The watch face stopped listening before the result arrived.
        }
    }
}

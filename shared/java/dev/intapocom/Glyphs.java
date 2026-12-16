package dev.intapocom;

import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Scanner;

final class Glyphs {
    private final Typeface font;
    private final Map<String, String> symbols = new HashMap<>();
    private final List<String> names;
    private static final String COMMON = "mic house door-open sofa bed-double baby cooking-pot armchair "
            + "lamp-desk monitor bath car trees flower-2 cat dog blocks gamepad-2 washing-machine "
            + "warehouse bike hammer fence bell music heart coffee book-open store cctv building-2";

    Glyphs(Context context) {
        font = Typeface.createFromAsset(context.getAssets(), "lucide.ttf");
        try (InputStream stream = context.getAssets().open("glyphs.json");
             Scanner scanner = new Scanner(stream, "UTF-8")) {
            JSONObject codes = new JSONObject(scanner.useDelimiter("\\A").next());
            for (var it = codes.keys(); it.hasNext();) {
                String name = it.next();
                symbols.put(name, new String(Character.toChars(codes.getInt(name))));
            }
        } catch (Exception e) {
            throw new IllegalStateException("Missing glyph assets", e);
        }
        names = new ArrayList<>(symbols.keySet());
        Collections.sort(names);
        int position = 0;
        for (String name : COMMON.split(" ")) {
            if (names.remove(name)) names.add(position++, name);
        }
    }

    List<String> search(String query) {
        // Match aliases too, but only show each drawing once.
        Map<String, String> matches = new LinkedHashMap<>();
        for (String name : names) {
            if (name.contains(query)) matches.putIfAbsent(symbols.get(name), name);
        }
        return new ArrayList<>(matches.values());
    }

    String symbol(String key) { return symbols.getOrDefault(key, symbols.get("mic")); }

    void styleIcon(TextView view, int size) {
        view.setGravity(Gravity.CENTER);
        view.setIncludeFontPadding(false);
        view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, size);
        view.setTypeface(font);
    }

    TextView icon(Context context, String key, int size, int color) {
        TextView view = new TextView(context);
        styleIcon(view, size);
        view.setTextColor(color);
        view.setText(symbol(key));
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }
}

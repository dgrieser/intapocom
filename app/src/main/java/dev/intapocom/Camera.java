package dev.intapocom;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

final class Camera {
    final String id, name, host, password;
    final TileStyle style;

    Camera(String id, String name, String host, String password) {
        this(id, name, host, password, TileStyle.initial(0));
    }

    Camera(String id, String name, String host, String password, TileStyle style) {
        this.id = id;
        this.name = name;
        this.host = host;
        this.password = password;
        this.style = style;
    }

    static boolean validHost(String host) {
        return host.matches("[a-zA-Z0-9][a-zA-Z0-9.-]{0,252}") && !host.contains("..");
    }

    static JSONArray encode(List<Camera> cameras) throws JSONException {
        JSONArray array = new JSONArray();
        for (Camera c : cameras) {
            array.put(new JSONObject().put("id", c.id).put("name", c.name)
                    .put("host", c.host).put("password", c.password)
                    .put("color", c.style.color()).put("glyph", c.style.glyph())
                    .put("display", c.style.display().name()));
        }
        return array;
    }

    static List<Camera> decode(JSONArray array, boolean allowLegacy) throws JSONException {
        List<Camera> cameras = new ArrayList<>();
        Set<String> hosts = new HashSet<>(), ids = new HashSet<>();
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.getJSONObject(i);
            String id = string(item, "id"), name = string(item, "name");
            String host = string(item, "host"), password = string(item, "password");
            if (!validHost(host) || !hosts.add(host.toLowerCase(Locale.ROOT)) || !ids.add(id)
                    || name.trim().isEmpty()) throw new JSONException("Invalid or duplicate camera");
            TileStyle style = TileStyle.initial(i);
            if (!allowLegacy || item.has("color")) {
                String glyph = string(item, "glyph");
                if (!glyph.matches("[a-z0-9-]+")) throw new JSONException("Invalid glyph");
                style = new TileStyle(item.getInt("color") | 0xff000000, glyph,
                        TileStyle.Display.valueOf(string(item, "display")));
            }
            cameras.add(new Camera(id, name, host, password, style));
        }
        return cameras;
    }

    private static String string(JSONObject item, String key) throws JSONException {
        if (item.get(key) instanceof String value && !value.isEmpty() && value.length() <= 255) return value;
        throw new JSONException("Invalid camera field");
    }
}

package dev.intapocom;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.security.KeyStore;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

class CameraStore {
    private static final String ALIAS = "intapocom.cameras";
    private final SharedPreferences preferences;

    CameraStore(Context context) {
        preferences = context.getSharedPreferences("intercom", Context.MODE_PRIVATE);
    }

    private SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(ALIAS)) return (SecretKey) store.getKey(ALIAS, null);
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return generator.generateKey();
    }

    record Rooms(List<Camera> cameras, List<CameraGroup> groups) {
        static Rooms fromOrder(List<TalkTarget> order) {
            List<Camera> updated = new ArrayList<>();
            Set<String> valid = new HashSet<>();
            for (TalkTarget target : order) {
                if (target instanceof Camera c) {
                    updated.add(c);
                    valid.add(c.id);
                }
            }
            List<CameraGroup> saved = new ArrayList<>();
            int position = 0;
            for (TalkTarget target : order) {
                if (target instanceof CameraGroup group) {
                    List<String> remaining = new ArrayList<>(group.ids());
                    remaining.retainAll(valid);
                    if (remaining.size() < 2) continue;
                    saved.add(new CameraGroup(group.id(), group.name(), remaining, group.style(), position));
                }
                position++;
            }
            return new Rooms(updated, saved);
        }
    }

    List<TalkTarget> targets() throws Exception {
        Rooms rooms = loadRooms();
        return TalkTarget.ordered(rooms.cameras(), rooms.groups());
    }

    Rooms loadRooms() throws Exception {
        String data = preferences.getString("data", null);
        if (data == null) return new Rooms(Collections.emptyList(), Collections.emptyList());
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128,
                Base64.decode(preferences.getString("nonce", ""), Base64.NO_WRAP)));
        return decode(new String(cipher.doFinal(Base64.decode(data, Base64.NO_WRAP)), "UTF-8"));
    }

    static Rooms decode(String json) throws Exception {
        Object value = new JSONTokener(json).nextValue();
        // Releases through 1.4.0 stored only the camera array.
        if (value instanceof JSONArray array) return new Rooms(Camera.decode(array, true), Collections.emptyList());
        if (!(value instanceof JSONObject data)) throw new org.json.JSONException("Invalid rooms");
        List<Camera> cameras = Camera.decode(data.getJSONArray("cameras"), true);
        return new Rooms(cameras, CameraGroup.decode(data, cameras));
    }

    void save(List<Camera> cameras, List<CameraGroup> groups) throws Exception {
        encrypted(cameras, groups).apply();
    }

    void restore(Backup.Settings settings) throws Exception {
        encrypted(settings.cameras(), settings.groups()).putString("meter", settings.meter().name())
                .putBoolean("openLine", settings.openLine()).apply();
    }

    TileStyle.Meter meter() {
        return TileStyle.Meter.fromStored(preferences.getString("meter", TileStyle.Meter.DOTS.name()));
    }

    boolean openLine(boolean previous) {
        return preferences.getBoolean("openLine", previous);
    }

    void display(TileStyle.Meter meter, boolean openLine) {
        preferences.edit().putString("meter", meter.name()).putBoolean("openLine", openLine).apply();
    }

    private SharedPreferences.Editor encrypted(List<Camera> cameras, List<CameraGroup> groups) throws Exception {
        JSONObject rooms = new JSONObject().put("cameras", Camera.encode(cameras))
                .put("groups", CameraGroup.encode(groups));
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key());
        byte[] data = cipher.doFinal(rooms.toString().getBytes("UTF-8"));
        return preferences.edit().putString("nonce", Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP))
                .putString("data", Base64.encodeToString(data, Base64.NO_WRAP));
    }
}

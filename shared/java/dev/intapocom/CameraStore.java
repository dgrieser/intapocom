package dev.intapocom;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.json.JSONArray;

import java.security.KeyStore;
import java.util.ArrayList;
import java.util.List;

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

    List<Camera> load() throws Exception {
        List<Camera> cameras = new ArrayList<>();
        String data = preferences.getString("data", null);
        if (data == null) return cameras;
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128,
                Base64.decode(preferences.getString("nonce", ""), Base64.NO_WRAP)));
        JSONArray array = new JSONArray(new String(cipher.doFinal(Base64.decode(data, Base64.NO_WRAP)), "UTF-8"));
        return Camera.decode(array, true);
    }

    void save(List<Camera> cameras) throws Exception {
        encrypted(cameras).apply();
    }

    void restore(Backup.Settings settings) throws Exception {
        encrypted(settings.cameras()).putString("meter", settings.meter().name())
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

    private SharedPreferences.Editor encrypted(List<Camera> cameras) throws Exception {
        JSONArray array = Camera.encode(cameras);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key());
        byte[] data = cipher.doFinal(array.toString().getBytes("UTF-8"));
        return preferences.edit().putString("nonce", Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP))
                .putString("data", Base64.encodeToString(data, Base64.NO_WRAP));
    }
}

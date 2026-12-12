package dev.intapocom;

import org.json.JSONArray;
import org.json.JSONException;
import org.junit.Test;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

public class BackupTest {
    private final Camera room = new Camera("one", "Playroom", "kids.local", "secret-alpha",
            new TileStyle(0xff3d789a, "baby", TileStyle.Display.GLYPH));
    private final Camera hall = new Camera("two", "Hall", "hall.local", "secret-beta");
    private final Backup.Settings layout = new Backup.Settings(List.of(hall, room), TileStyle.Meter.HIDDEN, true);
    private final char[] password = "Å very long passphrase!".toCharArray();

    @Test public void exportProtectsAndRestoresLoginsAndLayout() throws Exception {
        byte[] file = Backup.encrypt(layout, password);
        assertFalse(Arrays.equals(file, Backup.encrypt(layout, password)));
        String raw = new String(file, StandardCharsets.ISO_8859_1);
        for (String value : new String[]{room.name, room.host, room.password, hall.password, String.valueOf(password)})
            assertFalse(raw.contains(value));
        var result = Backup.decrypt(new ByteArrayInputStream(file), password);
        assertTrue(result.openLine());
        assertEquals(layout.meter(), result.meter());
        assertEquals(Camera.encode(layout.cameras()).toString(), Camera.encode(result.cameras()).toString());
        assertThrows(GeneralSecurityException.class,
                () -> Backup.decrypt(new ByteArrayInputStream(file), "incorrect".toCharArray()));
        file[file.length - 1] ^= 1;
        assertThrows(GeneralSecurityException.class, () -> Backup.decrypt(new ByteArrayInputStream(file), password));
    }

    @Test public void invalidFilesAndDuplicateCamerasAreRejected() throws Exception {
        for (int size : new int[]{0, 17, 200, Backup.MAX_BYTES + 1}) {
            assertThrows(java.io.IOException.class, () -> Backup.decrypt(new ByteArrayInputStream(new byte[size]), password));
        }
        assertThrows(IllegalArgumentException.class, () -> Backup.encrypt(layout, new char[0]));
        JSONArray array = Camera.encode(layout.cameras());
        array.getJSONObject(0).put("host", "bad/host");
        assertThrows(JSONException.class, () -> Camera.decode(array, false));
        array.getJSONObject(0).put("host", room.host.toUpperCase(java.util.Locale.ROOT));
        assertThrows(JSONException.class, () -> Camera.decode(array, false));
    }

    @Test public void existingCamerasKeepTheirPasswordsAndOrder() throws Exception {
        JSONArray array = Camera.encode(layout.cameras());
        for (int i = 0; i < array.length(); i++) {
            for (String field : new String[]{"glyph","display","color"}) array.getJSONObject(i).remove(field);
        }
        List<Camera> items = Camera.decode(array, true);
        assertEquals("Hall", items.get(0).name);
        assertEquals(room.password, items.get(1).password);
        assertEquals(TileStyle.initial(1), items.get(1).style);
    }
}

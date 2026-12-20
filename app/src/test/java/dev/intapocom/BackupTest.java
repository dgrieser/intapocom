package dev.intapocom;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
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

    @Test public void mediumRetainsStandardStorageAndXlTransfersWithCamerasAndGroups() throws Exception {
        JSONObject standard = TileStyle.group().encode(new JSONObject());
        assertEquals("STANDARD", standard.getString("size"));
        assertEquals("Medium", TileStyle.decode(standard).size().label());

        TileStyle xl = new TileStyle(0xff345678, "house", TileStyle.Display.BOTH, TileStyle.Size.XL);
        Camera desk = new Camera("desk", "Desk", "desk.local", "demo", xl);
        CameraGroup group = new CameraGroup("group:test", "Office", List.of(hall.id, desk.id), xl, 1);
        String json = new JSONObject().put("cameras", Camera.encode(List.of(hall, desk)))
                .put("groups", CameraGroup.encode(List.of(group))).toString();
        var loaded = CameraStore.decode(json);
        assertEquals(xl, loaded.cameras().get(1).style);
        assertEquals(xl, loaded.groups().get(0).style());
    }

    @Test public void groupsRoundTripAndFollowIdsAcrossRenameAndRemoval() throws Exception {
        Camera desk = new Camera("three", "Desk", "desk.local", "demo");
        List<Camera> all = List.of(hall, room, desk);
        TileStyle style = new TileStyle(0xff345678, "house", TileStyle.Display.GLYPH, TileStyle.Size.SMALL);
        CameraGroup group = new CameraGroup("group:test", "Upstairs", List.of(hall.id, room.id, desk.id), style, 1);
        var saved = new Backup.Settings(all, TileStyle.Meter.DOTS, false, List.of(group));
        byte[] file = Backup.encrypt(saved, password);
        assertFalse(new String(file, StandardCharsets.ISO_8859_1).contains(group.name()));
        assertEquals(saved.groups(), Backup.decrypt(new ByteArrayInputStream(file), password).groups());
        Camera renamed = new Camera(desk.id, "Office", "new.local", "demo");
        var remaining = CameraStore.Rooms.fromOrder(List.of(renamed, group, room)).groups();
        assertEquals(style, remaining.get(0).style());
        assertEquals(group.id(), remaining.get(0).id());
        assertEquals(1, remaining.get(0).position());
        assertEquals(List.of(renamed, room), remaining.get(0).members(List.of(renamed, room)));
        assertTrue(CameraStore.Rooms.fromOrder(List.of(group, room)).groups().isEmpty());
    }

    @Test public void legacyGroupsHaveStableIdsAcrossReadersAndMixedOrderSurvivesRemoval() throws Exception {
        JSONArray cameras = Camera.encode(layout.cameras());
        for (int i = 0; i < cameras.length(); i++) cameras.getJSONObject(i).remove("size");
        JSONObject old = new JSONObject().put("name", "Upstairs").put("ids", new JSONArray(List.of(hall.id, room.id)));
        String json = new JSONObject().put("cameras", cameras).put("groups", new JSONArray().put(old)).toString();
        var loaded = CameraStore.decode(json);
        var group = loaded.groups().get(0);
        assertEquals(group, CameraStore.decode(json).groups().get(0));
        assertEquals(TileStyle.Size.STANDARD, loaded.cameras().get(0).style.size());
        assertEquals(TileStyle.group(), group.style());
        var second = CameraGroup.from("House", layout.cameras());
        var order = CameraStore.Rooms.fromOrder(List.of(second, room, group, hall));
        assertEquals(0, order.groups().get(0).position());
        assertEquals(2, order.groups().get(1).position());
        assertEquals(group.ids(), order.groups().get(1).ids());
        assertEquals(List.of(second.id(), room.id, group.id(), hall.id),
                TalkTarget.ordered(order.cameras(), order.groups()).stream().map(TalkTarget::id).toList());
        var removed = CameraStore.Rooms.fromOrder(List.of(room, order.groups().get(1), hall));
        assertEquals(1, removed.groups().get(0).position());
        assertEquals(group.id(), removed.groups().get(0).id());
    }

    @Test public void oldLocalDataLoadsAndMalformedMembershipsAreRejected() throws Exception {
        JSONArray cameras = Camera.encode(layout.cameras());
        assertTrue(CameraStore.decode(cameras.toString()).groups().isEmpty());
        JSONObject data = new JSONObject().put("cameras", cameras);
        assertTrue(CameraStore.decode(data.toString()).groups().isEmpty());
        var group = CameraGroup.from("Office", layout.cameras());
        data.put("groups", CameraGroup.encode(List.of(group)));
        assertEquals(List.of(group), CameraStore.decode(data.toString()).groups());
        for (List<String> ids : List.of(List.of("one", "one"), List.of("one", "missing"), List.of("one"))) {
            data.put("groups", CameraGroup.encode(List.of(new CameraGroup("Test", ids))));
            assertThrows(JSONException.class, () -> CameraStore.decode(data.toString()));
        }
    }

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

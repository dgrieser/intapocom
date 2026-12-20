package dev.intapocom;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

record CameraGroup(String id, String name, List<String> ids, TileStyle style, int position)
        implements TalkTarget {
    static final int NAME_LIMIT = 40;

    CameraGroup {
        ids = Collections.unmodifiableList(new ArrayList<>(ids));
    }

    CameraGroup(String name, List<String> ids) {
        this("group:" + UUID.randomUUID(), name, ids, TileStyle.group(), Integer.MAX_VALUE);
    }

    static CameraGroup from(String name, List<Camera> members) {
        return new CameraGroup(name, memberIds(members));
    }

    private static List<String> memberIds(List<Camera> members) {
        List<String> ids = new ArrayList<>();
        for (Camera c : members) ids.add(c.id);
        return ids;
    }

    CameraGroup edited(String title, List<Camera> members, TileStyle appearance) {
        return new CameraGroup(id, title, memberIds(members), appearance, position);
    }

    @Override public List<Camera> members(List<Camera> cameras) {
        List<Camera> result = new ArrayList<>();
        for (Camera c : cameras) if (ids.contains(c.id)) result.add(c);
        return result;
    }

    static JSONArray encode(List<CameraGroup> groups) throws JSONException {
        JSONArray array = new JSONArray();
        for (CameraGroup group : groups) {
            array.put(group.style.encode(new JSONObject().put("name", group.name).put("id", group.id)
                    .put("position", group.position).put("ids", new JSONArray(group.ids))));
        }
        return array;
    }

    static List<CameraGroup> decode(JSONObject data, List<Camera> cameras) throws JSONException {
        if (!data.has("groups")) return Collections.emptyList();
        JSONArray array = data.getJSONArray("groups");
        Set<String> valid = new HashSet<>();
        for (Camera camera : cameras) valid.add(camera.id);
        Set<String> used = new HashSet<>(valid);
        List<CameraGroup> groups = new ArrayList<>();
        Set<String> names = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.getJSONObject(i);
            if (!(item.get("name") instanceof String name) || name.trim().isEmpty()
                    || name.length() > NAME_LIMIT || !names.add(name.trim())) {
                throw new JSONException("Invalid group name");
            }
            JSONArray ids = item.getJSONArray("ids");
            List<String> members = new ArrayList<>();
            if (ids.length() < 2) throw new JSONException("Group requires two cameras");
            for (int j = 0; j < ids.length(); j++) {
                if (!(ids.get(j) instanceof String id) || !valid.contains(id) || members.contains(id)) {
                    throw new JSONException("Invalid group member");
                }
                members.add(id);
            }
            // v1.5.0 groups had no ID. Independent widget, tile and activity loads must agree.
            String id = item.has("id") ? item.getString("id") : "group:" +
                    UUID.nameUUIDFromBytes(new JSONArray().put(name).put(ids).toString().getBytes(StandardCharsets.UTF_8));
            int position = item.optInt("position", Integer.MAX_VALUE);
            if (!id.startsWith("group:") || id.length() > 255 || !used.add(id) || position < 0) {
                throw new JSONException("Invalid group tile");
            }
            TileStyle style = item.has("color") ? TileStyle.decode(item) : TileStyle.group();
            groups.add(new CameraGroup(id, name.trim(), members, style, position));
        }
        return groups;
    }
}

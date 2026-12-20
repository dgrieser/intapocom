package dev.intapocom;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

record CameraGroup(String name, List<String> ids) {
    static final int NAME_LIMIT = 40;

    CameraGroup {
        ids = Collections.unmodifiableList(new ArrayList<>(ids));
    }

    static CameraGroup from(String name, List<Camera> members) {
        List<String> ids = new ArrayList<>();
        for (Camera c : members) ids.add(c.id);
        return new CameraGroup(name, ids);
    }

    List<Camera> members(List<Camera> cameras) {
        List<Camera> result = new ArrayList<>();
        for (Camera c : cameras) if (ids.contains(c.id)) result.add(c);
        return result;
    }

    static List<CameraGroup> retain(List<CameraGroup> groups, List<Camera> cameras) {
        List<CameraGroup> result = new ArrayList<>();
        for (CameraGroup group : groups) {
            List<Camera> remaining = group.members(cameras);
            if (remaining.size() >= 2) result.add(from(group.name, remaining));
        }
        return result;
    }

    static JSONArray encode(List<CameraGroup> groups) throws JSONException {
        JSONArray array = new JSONArray();
        for (CameraGroup group : groups) {
            array.put(new JSONObject().put("name", group.name).put("ids", new JSONArray(group.ids)));
        }
        return array;
    }

    static List<CameraGroup> decode(JSONObject data, List<Camera> cameras) throws JSONException {
        if (!data.has("groups")) return Collections.emptyList();
        JSONArray array = data.getJSONArray("groups");
        Set<String> valid = new HashSet<>();
        for (Camera camera : cameras) valid.add(camera.id);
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
            groups.add(new CameraGroup(name.trim(), members));
        }
        return groups;
    }
}

package com.coviespark.meetpilot;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * A copy of the signed-in user's meetings kept on the phone. Firestore is the source of truth;
 * this cache lets the boot receiver restore alarms without waiting for the network.
 */
public final class MeetingStore {

    private static final String PREFS = "meetpilot";
    private static final String KEY = "meetings";

    private MeetingStore() {
    }

    public static List<Meeting> load(Context context) {
        List<Meeting> out = new ArrayList<>();
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String json = prefs.getString(KEY, "[]");
        try {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                JSONObject o = array.getJSONObject(i);
                // Older versions stored a numeric id and no owner: optString copes with both.
                out.add(new Meeting(o.optString("id"), o.getString("link"),
                        o.getString("code"), o.getLong("start"), o.optString("title", ""),
                        o.optString("ownerId", ""), o.optString("ownerName", ""),
                        o.optString("groupId", ""), o.optString("groupName", "")));
            }
        } catch (JSONException ignored) {
            // corrupted data: start fresh rather than crash
        }
        sort(out);
        return out;
    }

    public static void save(Context context, List<Meeting> meetings) {
        JSONArray array = new JSONArray();
        try {
            for (Meeting m : meetings) {
                JSONObject o = new JSONObject();
                o.put("id", m.id);
                o.put("link", m.link);
                o.put("code", m.code);
                o.put("start", m.startMillis);
                o.put("title", m.title);
                o.put("ownerId", m.ownerId);
                o.put("ownerName", m.ownerName);
                o.put("groupId", m.groupId);
                o.put("groupName", m.groupName);
                array.put(o);
            }
        } catch (JSONException ignored) {
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY, array.toString()).apply();
    }

    public static void clear(Context context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply();
    }

    public static void sort(List<Meeting> meetings) {
        Collections.sort(meetings, new Comparator<Meeting>() {
            @Override
            public int compare(Meeting a, Meeting b) {
                return Long.compare(a.startMillis, b.startMillis);
            }
        });
    }
}

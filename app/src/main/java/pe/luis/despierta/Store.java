package pe.luis.despierta;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Guarda alarmas y ajustes en SharedPreferences (JSON). */
public class Store {
    private static final String PREFS = "despierta";

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static List<Alarm> load(Context c) {
        List<Alarm> list = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs(c).getString("alarms", "[]"));
            for (int i = 0; i < arr.length(); i++) list.add(Alarm.fromJson(arr.getJSONObject(i)));
        } catch (Exception ignored) {
        }
        Collections.sort(list, (a, b) -> (a.hour * 60 + a.minute) - (b.hour * 60 + b.minute));
        return list;
    }

    public static void save(Context c, List<Alarm> list) {
        JSONArray arr = new JSONArray();
        try {
            for (Alarm a : list) arr.put(a.toJson());
        } catch (Exception ignored) {
        }
        prefs(c).edit().putString("alarms", arr.toString()).apply();
    }

    public static Alarm get(Context c, int id) {
        for (Alarm a : load(c)) if (a.id == id) return a;
        return null;
    }

    public static void put(Context c, Alarm alarm) {
        List<Alarm> list = load(c);
        if (alarm.id == 0) {
            int next = prefs(c).getInt("nextId", 1);
            alarm.id = next;
            prefs(c).edit().putInt("nextId", next + 1).apply();
        }
        boolean found = false;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id == alarm.id) {
                list.set(i, alarm);
                found = true;
            }
        }
        if (!found) list.add(alarm);
        save(c, list);
    }

    public static void delete(Context c, int id) {
        List<Alarm> list = load(c);
        List<Alarm> out = new ArrayList<>();
        for (Alarm a : list) if (a.id != id) out.add(a);
        save(c, out);
    }

    public static String getName(Context c) {
        return prefs(c).getString("name", "Luis");
    }

    public static void setName(Context c, String name) {
        prefs(c).edit().putString("name", name).apply();
    }
}

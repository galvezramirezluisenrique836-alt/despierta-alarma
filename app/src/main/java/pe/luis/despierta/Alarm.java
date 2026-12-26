package pe.luis.despierta;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Calendar;
import java.util.Locale;

/** Una alarma guardada. days: bit 0 = lunes ... bit 6 = domingo. 0 = una sola vez. */
public class Alarm {
    public int id;
    public int hour = 6;
    public int minute = 0;
    public int days = 0;
    public boolean enabled = true;
    public int difficulty = 1;   // 0 fácil, 1 media, 2 difícil
    public int checkMinutes = 5; // 0 = sin comprobación
    public int steps = 30;       // pasos a caminar para apagarla (0 = no)
    public String label = "";

    static final String[] DAY_SHORT = {"L", "M", "X", "J", "V", "S", "D"};

    JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", id);
        o.put("hour", hour);
        o.put("minute", minute);
        o.put("days", days);
        o.put("enabled", enabled);
        o.put("difficulty", difficulty);
        o.put("checkMinutes", checkMinutes);
        o.put("steps", steps);
        o.put("label", label);
        return o;
    }

    static Alarm fromJson(JSONObject o) {
        Alarm a = new Alarm();
        a.id = o.optInt("id");
        a.hour = o.optInt("hour", 6);
        a.minute = o.optInt("minute", 0);
        a.days = o.optInt("days", 0);
        a.enabled = o.optBoolean("enabled", true);
        a.difficulty = o.optInt("difficulty", 1);
        a.checkMinutes = o.optInt("checkMinutes", 5);
        a.steps = o.optInt("steps", 30);
        a.label = o.optString("label", "");
        return a;
    }

    /** Índice 0..6 (lunes..domingo) a partir de Calendar.DAY_OF_WEEK. */
    static int dayIndex(Calendar c) {
        return (c.get(Calendar.DAY_OF_WEEK) + 5) % 7;
    }

    /** Próximo disparo en milisegundos. */
    long nextTrigger(long now) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        c.set(Calendar.HOUR_OF_DAY, hour);
        c.set(Calendar.MINUTE, minute);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        for (int i = 0; i < 8; i++) {
            if (c.getTimeInMillis() > now && (days == 0 || (days & (1 << dayIndex(c))) != 0)) {
                return c.getTimeInMillis();
            }
            c.add(Calendar.DAY_OF_MONTH, 1);
        }
        return c.getTimeInMillis();
    }

    String timeText() {
        return String.format(Locale.US, "%02d:%02d", hour, minute);
    }

    String daysText() {
        if (days == 0) return "Una vez";
        if (days == 0x7F) return "Todos los días";
        if (days == 0x1F) return "Lunes a viernes";
        if (days == 0x3F) return "Lunes a sábado";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 7; i++) {
            if ((days & (1 << i)) != 0) {
                if (sb.length() > 0) sb.append(" ");
                sb.append(DAY_SHORT[i]);
            }
        }
        return sb.toString();
    }

    static String difficultyText(int d) {
        switch (d) {
            case 0: return "Fácil";
            case 2: return "Difícil";
            default: return "Media";
        }
    }
}

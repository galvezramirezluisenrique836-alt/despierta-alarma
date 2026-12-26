package pe.luis.despierta;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/** Programa las alarmas en el sistema con AlarmManager.setAlarmClock (máxima prioridad). */
public class Scheduler {
    public static final int KIND_NORMAL = 0;
    public static final int KIND_CHECK = 1;
    public static final int KIND_TEST = 2;

    static final int REQ_CHECK = 100000;
    static final int REQ_TEST = 100001;

    private static PendingIntent receiverIntent(Context c, int requestCode, int id, int kind, int diff, int check) {
        return receiverIntent(c, requestCode, id, kind, diff, check, 0);
    }

    private static PendingIntent receiverIntent(Context c, int requestCode, int id, int kind, int diff, int check,
                                                int steps) {
        Intent i = new Intent(c, AlarmReceiver.class);
        i.setAction("pe.luis.despierta.ALARM_" + requestCode);
        i.putExtra("id", id);
        i.putExtra("kind", kind);
        i.putExtra("diff", diff);
        i.putExtra("check", check);
        i.putExtra("steps", steps);
        return PendingIntent.getBroadcast(c, requestCode, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent showIntent(Context c) {
        Intent i = new Intent(c, MainActivity.class);
        return PendingIntent.getActivity(c, 0, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    public static boolean canExact(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (Build.VERSION.SDK_INT >= 31) return am.canScheduleExactAlarms();
        return true;
    }

    private static void setAt(Context c, long when, PendingIntent pi) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        try {
            am.setAlarmClock(new AlarmManager.AlarmClockInfo(when, showIntent(c)), pi);
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
        }
    }

    public static void schedule(Context c, Alarm a) {
        cancel(c, a.id);
        if (!a.enabled) return;
        long when = a.nextTrigger(System.currentTimeMillis());
        setAt(c, when, receiverIntent(c, a.id, a.id, KIND_NORMAL, a.difficulty, a.checkMinutes));
    }

    public static void cancel(Context c, int id) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        am.cancel(receiverIntent(c, id, id, KIND_NORMAL, 0, 0));
    }

    public static void scheduleAll(Context c) {
        for (Alarm a : Store.load(c)) schedule(c, a);
    }

    public static void scheduleCheck(Context c, int minutes, int steps) {
        long when = System.currentTimeMillis() + minutes * 60_000L;
        setAt(c, when, receiverIntent(c, REQ_CHECK, -1, KIND_CHECK, 0, 0, steps));
    }

    public static void scheduleTest(Context c, int seconds, int diff, int steps) {
        long when = System.currentTimeMillis() + seconds * 1000L;
        setAt(c, when, receiverIntent(c, REQ_TEST, -2, KIND_TEST, diff, 0, steps));
    }
}

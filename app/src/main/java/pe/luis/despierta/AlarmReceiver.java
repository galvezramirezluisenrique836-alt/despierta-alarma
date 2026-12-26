package pe.luis.despierta;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Recibe el disparo de la alarma y arranca el servicio que suena y habla. */
public class AlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        int id = intent.getIntExtra("id", 0);
        int kind = intent.getIntExtra("kind", Scheduler.KIND_NORMAL);
        int diff = intent.getIntExtra("diff", 1);
        int check = intent.getIntExtra("check", 0);
        int steps = intent.getIntExtra("steps", 0);
        String label = "";

        if (kind == Scheduler.KIND_NORMAL) {
            Alarm a = Store.get(context, id);
            if (a == null || !a.enabled) return;
            diff = a.difficulty;
            check = a.checkMinutes;
            steps = a.steps;
            label = a.label;
            if (a.days == 0) {
                a.enabled = false;
                Store.put(context, a);
            } else {
                Scheduler.schedule(context, a);
            }
        }

        Intent s = new Intent(context, AlarmService.class);
        s.putExtra("kind", kind);
        s.putExtra("diff", diff);
        s.putExtra("check", check);
        s.putExtra("steps", steps);
        s.putExtra("label", label);
        context.startForegroundService(s);
    }
}

package pe.luis.despierta;

import android.app.Activity;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TimePicker;
import android.widget.Toast;

public class EditActivity extends Activity {

    private Alarm alarm;
    private TimePicker picker;
    private int days;
    private final Button[] dayButtons = new Button[7];
    private RadioButton[] diffButtons;
    private RadioButton[] checkButtons;
    private static final int[] CHECK_VALUES = {0, 5, 10};
    private EditText label;
    private RadioButton[] stepButtons;
    private static final int[] STEP_VALUES = {0, 20, 30, 50};

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        int id = getIntent().getIntExtra("id", 0);
        alarm = id == 0 ? null : Store.get(this, id);
        if (alarm == null) alarm = new Alarm();
        days = alarm.days;

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 18);
        root.setPadding(p, Ui.dp(this, 24), p, p);
        sv.addView(root);

        root.addView(Ui.text(this, alarm.id == 0 ? "Nueva alarma" : "Editar alarma", 26, Ui.ACCENT, true));

        picker = new TimePicker(this);
        picker.setIs24HourView(DateFormat.is24HourFormat(this));
        picker.setHour(alarm.hour);
        picker.setMinute(alarm.minute);
        root.addView(picker, Ui.matchWrap(this, 8));

        // Días
        root.addView(Ui.text(this, "Repetir (sin marcar = una sola vez)", 14, Ui.MUTED, false), Ui.matchWrap(this, 12));
        LinearLayout dayRow = new LinearLayout(this);
        for (int i = 0; i < 7; i++) {
            final int idx = i;
            Button b = Ui.button(this, Alarm.DAY_SHORT[i], Ui.CARD, Ui.TEXT);
            b.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
            b.setMinWidth(0);
            b.setMinimumWidth(0);
            b.setOnClickListener(v -> {
                days ^= (1 << idx);
                paintDays();
            });
            dayButtons[i] = b;
            dayRow.addView(b, Ui.weight(this, 2));
        }
        root.addView(dayRow, Ui.matchWrap(this, 4));

        LinearLayout presets = new LinearLayout(this);
        String[] names = {"Lun-Vie", "Lun-Sáb", "Todos", "Una vez"};
        int[] masks = {0x1F, 0x3F, 0x7F, 0};
        for (int i = 0; i < names.length; i++) {
            final int m = masks[i];
            Button b = Ui.button(this, names[i], Ui.CARD, Ui.MUTED);
            b.setTextSize(13);
            b.setOnClickListener(v -> {
                days = m;
                paintDays();
            });
            presets.addView(b, Ui.weight(this, 2));
        }
        root.addView(presets, Ui.matchWrap(this, 2));
        paintDays();

        // Dificultad
        root.addView(Ui.text(this, "Dificultad para apagarla", 14, Ui.MUTED, false), Ui.matchWrap(this, 14));
        RadioGroup dg = new RadioGroup(this);
        String[] dn = {"Fácil — 2 sumas simples (8 + 5)", "Media — 2 cuentas (18 × 4, 215 − 68)", "Difícil — 3 cuentas (27 × 14, 504 ÷ 7, (23 + 31) × 6)"};
        diffButtons = new RadioButton[3];
        for (int i = 0; i < 3; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setText(dn[i]);
            rb.setTextColor(Ui.TEXT);
            rb.setTextSize(16);
            dg.addView(rb);
            diffButtons[i] = rb;
        }
        diffButtons[Math.max(0, Math.min(2, alarm.difficulty))].setChecked(true);
        root.addView(dg);

        // Comprobación
        root.addView(Ui.text(this, "Volver a llamar para comprobar que sigues de pie", 14, Ui.MUTED, false),
                Ui.matchWrap(this, 14));
        RadioGroup cg = new RadioGroup(this);
        cg.setOrientation(RadioGroup.HORIZONTAL);
        String[] cn = {"No", "5 min", "10 min"};
        checkButtons = new RadioButton[3];
        for (int i = 0; i < 3; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setText(cn[i]);
            rb.setTextColor(Ui.TEXT);
            rb.setTextSize(16);
            cg.addView(rb);
            checkButtons[i] = rb;
        }
        int ci = 0;
        for (int i = 0; i < CHECK_VALUES.length; i++) if (CHECK_VALUES[i] == alarm.checkMinutes) ci = i;
        checkButtons[ci].setChecked(true);
        root.addView(cg);

        // Pasos
        root.addView(Ui.text(this, "Pasos que debes caminar para apagarla (después de las cuentas)", 14, Ui.MUTED,
                false), Ui.matchWrap(this, 14));
        RadioGroup sg = new RadioGroup(this);
        sg.setOrientation(RadioGroup.HORIZONTAL);
        String[] sn = {"No", "20", "30", "50"};
        stepButtons = new RadioButton[4];
        for (int i = 0; i < 4; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setText(sn[i]);
            rb.setTextColor(Ui.TEXT);
            rb.setTextSize(16);
            sg.addView(rb);
            stepButtons[i] = rb;
        }
        int si = 2;
        for (int i = 0; i < STEP_VALUES.length; i++) if (STEP_VALUES[i] == alarm.steps) si = i;
        stepButtons[si].setChecked(true);
        root.addView(sg);

        // Nota
        root.addView(Ui.text(this, "Nota que te dirá la voz (opcional)", 14, Ui.MUTED, false), Ui.matchWrap(this, 14));
        label = new EditText(this);
        label.setText(alarm.label);
        label.setHint("Ej.: reunión en obra a las 8");
        label.setHintTextColor(Ui.MUTED);
        label.setTextColor(Ui.TEXT);
        root.addView(label, Ui.matchWrap(this, 0));

        Button save = Ui.button(this, "Guardar", Ui.ACCENT, Ui.BG);
        save.setOnClickListener(v -> save());
        root.addView(save, Ui.matchWrap(this, 18));

        if (alarm.id != 0) {
            Button del = Ui.button(this, "Eliminar", Ui.RED, Ui.TEXT);
            del.setOnClickListener(v -> {
                Scheduler.cancel(this, alarm.id);
                Store.delete(this, alarm.id);
                finish();
            });
            root.addView(del, Ui.matchWrap(this, 10));
        }

        setContentView(sv);
    }

    private void paintDays() {
        for (int i = 0; i < 7; i++) {
            boolean on = (days & (1 << i)) != 0;
            dayButtons[i].setBackground(Ui.round(this, on ? Ui.ACCENT : Ui.CARD, 12));
            dayButtons[i].setTextColor(on ? Ui.BG : Ui.TEXT);
        }
    }

    private void save() {
        alarm.hour = picker.getHour();
        alarm.minute = picker.getMinute();
        alarm.days = days;
        alarm.enabled = true;
        for (int i = 0; i < 3; i++) if (diffButtons[i].isChecked()) alarm.difficulty = i;
        for (int i = 0; i < 3; i++) if (checkButtons[i].isChecked()) alarm.checkMinutes = CHECK_VALUES[i];
        for (int i = 0; i < 4; i++) if (stepButtons[i].isChecked()) alarm.steps = STEP_VALUES[i];
        alarm.label = label.getText().toString().trim();
        Store.put(this, alarm);
        Scheduler.schedule(this, alarm);

        long mins = Math.max(1, (alarm.nextTrigger(System.currentTimeMillis()) - System.currentTimeMillis() + 59_999) / 60_000);
        Toast.makeText(this, "Sonará en " + (mins / 60) + " h " + (mins % 60) + " min", Toast.LENGTH_LONG).show();
        finish();
    }
}

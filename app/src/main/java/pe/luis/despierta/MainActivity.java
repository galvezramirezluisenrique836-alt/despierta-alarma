package pe.luis.despierta;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

public class MainActivity extends Activity {

    private LinearLayout warnBox;
    private LinearLayout listBox;
    private TextView voiceStatus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        sv.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 18);
        root.setPadding(p, Ui.dp(this, 28), p, p);
        sv.addView(root);

        root.addView(Ui.text(this, "Despierta", 32, Ui.ACCENT, true));
        root.addView(Ui.text(this, "La alarma que te habla y no se calla hasta que resuelvas la cuenta.",
                15, Ui.MUTED, false), Ui.matchWrap(this, 2));

        root.addView(Ui.text(this, "Tu nombre (para saludarte)", 14, Ui.MUTED, false), Ui.matchWrap(this, 18));
        EditText name = new EditText(this);
        name.setText(Store.getName(this));
        name.setTextColor(Ui.TEXT);
        name.setTextSize(18);
        name.setSingleLine(true);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        name.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                String v = s.toString().trim();
                Store.setName(MainActivity.this, v.isEmpty() ? "Luis" : v);
            }
        });
        root.addView(name, Ui.matchWrap(this, 0));

        voiceStatus = Ui.text(this, "🎤 Preparando reconocimiento de voz sin internet…", 14, Ui.MUTED, false);
        root.addView(voiceStatus, Ui.matchWrap(this, 10));

        warnBox = new LinearLayout(this);
        warnBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(warnBox, Ui.matchWrap(this, 8));

        root.addView(Ui.text(this, "Mis alarmas", 20, Ui.TEXT, true), Ui.matchWrap(this, 16));
        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(listBox, Ui.matchWrap(this, 4));

        Button add = Ui.button(this, "+  Nueva alarma", Ui.ACCENT, Ui.BG);
        add.setOnClickListener(v -> startActivity(new Intent(this, EditActivity.class)));
        root.addView(add, Ui.matchWrap(this, 14));

        Button test = Ui.button(this, "Probar: sonar en 20 segundos", Ui.CARD, Ui.TEXT);
        test.setOnClickListener(v -> {
            Scheduler.scheduleTest(this, 20, 1, 10);
            Toast.makeText(this, "Bloquea el celular y espera 20 segundos (prueba con 10 pasos)",
                    Toast.LENGTH_LONG).show();
        });
        root.addView(test, Ui.matchWrap(this, 10));

        Button voice = Ui.button(this, "Ajustes de voz (texto a voz)", Ui.CARD, Ui.TEXT);
        voice.setOnClickListener(v -> {
            try {
                Intent i = new Intent("com.android.settings.TTS_SETTINGS");
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            } catch (Exception e) {
                Toast.makeText(this, "Busca \"Texto a voz\" en Ajustes", Toast.LENGTH_LONG).show();
            }
        });
        root.addView(voice, Ui.matchWrap(this, 10));

        TextView tip = Ui.text(this,
                "El reconocimiento de tus respuestas ya viene incluido y funciona sin internet. "
                        + "Si la voz que te habla no sale en español: Ajustes de voz → \"Speech Services by Google\" → instala Español.",
                13, Ui.MUTED, false);
        root.addView(tip, Ui.matchWrap(this, 14));

        setContentView(sv);

        java.util.List<String> ask = new java.util.ArrayList<>();
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            ask.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ask.add(Manifest.permission.RECORD_AUDIO);
        }
        if (Build.VERSION.SDK_INT >= 29
                && checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) != PackageManager.PERMISSION_GRANTED) {
            ask.add(Manifest.permission.ACTIVITY_RECOGNITION);
        }
        if (!ask.isEmpty()) requestPermissions(ask.toArray(new String[0]), 1);

        VoskEngine.prepare(this, () -> {
            if (VoskEngine.ready()) {
                voiceStatus.setText("🎤 Reconocimiento de voz sin internet: listo ✅");
                voiceStatus.setTextColor(Ui.GREEN);
            } else {
                voiceStatus.setText("🎤 Voz offline no disponible (" + VoskEngine.error() + "). Se usará la de Google.");
                voiceStatus.setTextColor(Ui.RED);
            }
        });
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        renderWarnings();
    }

    @Override
    protected void onResume() {
        super.onResume();
        Scheduler.scheduleAll(this);
        renderWarnings();
        renderList();
    }

    private void addWarning(String msg, String btn, Runnable action) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.round(this, Ui.CARD, 14));
        int p = Ui.dp(this, 12);
        card.setPadding(p, p, p, p);
        card.addView(Ui.text(this, "⚠ " + msg, 14, Ui.TEXT, false));
        Button b = Ui.button(this, btn, Ui.RED, Ui.TEXT);
        b.setOnClickListener(v -> action.run());
        card.addView(b, Ui.matchWrap(this, 8));
        warnBox.addView(card, Ui.matchWrap(this, 8));
    }

    private void openSettings(String action, boolean withPackage) {
        try {
            Intent i = new Intent(action);
            if (withPackage) i.setData(Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Exception e) {
            try {
                Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName()));
                startActivity(i);
            } catch (Exception ignored) {
            }
        }
    }

    private void renderWarnings() {
        warnBox.removeAllViews();

        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            addWarning("Sin permiso de notificaciones la alarma no puede mostrarse.", "Permitir notificaciones",
                    () -> requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1));
        }

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            addWarning("Sin micrófono no podrás responder las cuentas hablando.", "Permitir micrófono",
                    () -> requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 2));
        }

        if (Build.VERSION.SDK_INT >= 34) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (!nm.canUseFullScreenIntent()) {
                addWarning("Permite que la alarma aparezca en pantalla completa sobre el bloqueo.",
                        "Permitir pantalla completa",
                        () -> openSettings(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, true));
            }
        }

        if (!Scheduler.canExact(this) && Build.VERSION.SDK_INT >= 31) {
            addWarning("Permite \"Alarmas y recordatorios\" para que suene a la hora exacta.",
                    "Permitir alarmas exactas",
                    () -> openSettings(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, true));
        }

        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (!pm.isIgnoringBatteryOptimizations(getPackageName())) {
            addWarning("El ahorro de batería puede bloquear la alarma. Quita la restricción para esta app.",
                    "Quitar restricción de batería",
                    () -> openSettings(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, true));
        }
    }

    private String inText(long millis) {
        long mins = Math.max(1, (millis - System.currentTimeMillis() + 59_999) / 60_000);
        long h = mins / 60, m = mins % 60;
        if (h >= 24) return "en " + (h / 24) + " d " + (h % 24) + " h";
        if (h > 0) return "en " + h + " h " + m + " min";
        return "en " + m + " min";
    }

    private void renderList() {
        listBox.removeAllViews();
        List<Alarm> list = Store.load(this);
        if (list.isEmpty()) {
            listBox.addView(Ui.text(this, "Aún no tienes alarmas. Crea una con el botón de abajo.",
                    15, Ui.MUTED, false), Ui.matchWrap(this, 6));
            return;
        }
        for (Alarm a : list) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setBackground(Ui.round(this, Ui.CARD, 16));
            int p = Ui.dp(this, 14);
            card.setPadding(p, p, p, p);

            LinearLayout left = new LinearLayout(this);
            left.setOrientation(LinearLayout.VERTICAL);
            left.addView(Ui.text(this, a.timeText(), 34, a.enabled ? Ui.TEXT : Ui.MUTED, true));
            String sub = a.daysText() + " · " + Alarm.difficultyText(a.difficulty)
                    + (a.steps > 0 ? " · " + a.steps + " pasos" : "")
                    + (a.checkMinutes > 0 ? " · comprueba a los " + a.checkMinutes + " min" : "");
            if (a.enabled) sub += "\nSuena " + inText(a.nextTrigger(System.currentTimeMillis()));
            if (!a.label.trim().isEmpty()) sub += "\n“" + a.label.trim() + "”";
            left.addView(Ui.text(this, sub, 13, Ui.MUTED, false));
            card.addView(left, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            Switch sw = new Switch(this);
            sw.setChecked(a.enabled);
            sw.setOnCheckedChangeListener((btn, checked) -> {
                a.enabled = checked;
                Store.put(this, a);
                Scheduler.schedule(this, a);
                renderList();
            });
            card.addView(sw);

            card.setOnClickListener(v -> {
                Intent i = new Intent(this, EditActivity.class);
                i.putExtra("id", a.id);
                startActivity(i);
            });
            listBox.addView(card, Ui.matchWrap(this, 8));
        }
    }
}

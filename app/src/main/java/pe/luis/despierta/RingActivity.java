package pe.luis.despierta;

import android.app.Activity;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Pantalla que aparece sobre el bloqueo: hay que resolver la cuenta para apagar. */
public class RingActivity extends Activity implements AlarmService.Listener {

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final StringBuilder typed = new StringBuilder();
    private TextView clock, progress, question, input, spoken;
    private boolean closed;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            clock.setText(new SimpleDateFormat("HH:mm", Locale.US).format(new Date()));
            handler.postDelayed(this, 10_000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        int p = Ui.dp(this, 20);
        root.setPadding(p, Ui.dp(this, 36), p, p);
        root.setGravity(Gravity.CENTER_HORIZONTAL);

        clock = Ui.text(this, "", 56, Ui.TEXT, true);
        clock.setGravity(Gravity.CENTER);
        root.addView(clock, Ui.matchWrap(this, 0));

        progress = Ui.text(this, "", 16, Ui.MUTED, false);
        progress.setGravity(Gravity.CENTER);
        root.addView(progress, Ui.matchWrap(this, 4));

        question = Ui.text(this, "", 40, Ui.ACCENT, true);
        question.setGravity(Gravity.CENTER);
        root.addView(question, Ui.matchWrap(this, 18));

        input = Ui.text(this, "_", 40, Ui.TEXT, true);
        input.setGravity(Gravity.CENTER);
        input.setBackground(Ui.round(this, Ui.CARD, 14));
        input.setPadding(p, Ui.dp(this, 8), p, Ui.dp(this, 8));
        root.addView(input, Ui.matchWrap(this, 14));

        spoken = Ui.text(this, "", 14, Ui.MUTED, false);
        spoken.setGravity(Gravity.CENTER);
        spoken.setMaxLines(3);
        root.addView(spoken, Ui.matchWrap(this, 10));

        String[][] keys = {{"1", "2", "3"}, {"4", "5", "6"}, {"7", "8", "9"}, {"⌫", "0", "OK"}};
        LinearLayout pad = new LinearLayout(this);
        pad.setOrientation(LinearLayout.VERTICAL);
        for (String[] row : keys) {
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            for (String k : row) {
                int bg = "OK".equals(k) ? Ui.GREEN : Ui.CARD;
                Button b = Ui.button(this, k, bg, Ui.TEXT);
                b.setTextSize(28);
                b.setMinHeight(Ui.dp(this, 64));
                b.setOnClickListener(v -> onKey(k));
                r.addView(b, Ui.weight(this, 5));
            }
            pad.addView(r);
        }
        LinearLayout.LayoutParams padLp = Ui.matchWrap(this, 16);
        root.addView(pad, padLp);

        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        AlarmService.listener = this;
        if (AlarmService.instance == null) {
            finish();
            return;
        }
        handler.post(tick);
        render();
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(tick);
    }

    @Override
    protected void onDestroy() {
        if (AlarmService.listener == this) AlarmService.listener = null;
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        // Sin escape: hay que responder.
    }

    private void onKey(String k) {
        AlarmService s = AlarmService.instance;
        if (s == null) {
            finish();
            return;
        }
        if ("⌫".equals(k)) {
            if (typed.length() > 0) typed.setLength(typed.length() - 1);
        } else if ("OK".equals(k)) {
            if (typed.length() == 0) return;
            int value;
            try {
                value = Integer.parseInt(typed.toString());
            } catch (NumberFormatException e) {
                typed.setLength(0);
                render();
                return;
            }
            typed.setLength(0);
            int res = s.submit(value);
            if (res == 0) {
                input.setTextColor(Ui.RED);
                input.setText("✗ Incorrecto");
                handler.postDelayed(() -> {
                    input.setTextColor(Ui.TEXT);
                    render();
                }, 900);
                return;
            }
            if (res == 2) {
                showDone();
                return;
            }
        } else if (typed.length() < 6) {
            typed.append(k);
        }
        render();
    }

    private void render() {
        AlarmService s = AlarmService.instance;
        if (s == null || closed) return;
        if (s.finishing) {
            showDone();
            return;
        }
        progress.setText("Pregunta " + Math.min(s.solved + 1, s.total) + " de " + s.total);
        question.setText(s.questionText + " = ?");
        input.setText(typed.length() == 0 ? "_" : typed.toString());
        spoken.setText(s.lastMessage);
    }

    private void showDone() {
        if (closed) return;
        closed = true;
        question.setText("¡Listo!");
        question.setTextColor(Ui.GREEN);
        input.setText("☀");
        handler.postDelayed(this::finish, 1800);
    }

    @Override
    public void onUpdate() {
        runOnUiThread(this::render);
    }

    @Override
    public void onFinished() {
        runOnUiThread(this::showDone);
    }
}

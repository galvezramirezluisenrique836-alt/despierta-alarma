package pe.luis.despierta;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Servicio que suena, vibra y habla con voz (texto a voz del teléfono)
 * hasta que se responden correctamente las preguntas.
 */
public class AlarmService extends Service implements TextToSpeech.OnInitListener {

    public interface Listener {
        void onUpdate();
        void onFinished();
        /** ¿La pantalla está visible y hay micrófono disponible? */
        boolean canListen();
        /** Empezar a escuchar la respuesta hablada. */
        void onListen();
        /** Cortar la escucha (se acabó el tiempo). */
        void onCancelListen();
    }

    static AlarmService instance;
    static Listener listener;

    private static final String CHANNEL = "alarma_v1";
    private static final long MAX_RING_MS = 30 * 60_000L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random rnd = new Random();

    private MediaPlayer player;
    private Vibrator vibrator;
    private TextToSpeech tts;
    private boolean ttsReady;
    private PowerManager.WakeLock wakeLock;

    private boolean started;
    private boolean cleaned;
    boolean finishing;

    int kind;
    int difficulty;
    int checkMinutes;
    String label = "";

    int total;
    int solved;
    String questionText = "";
    private String questionSpoken = "";
    private int answer;
    private int speakCount;
    String lastMessage = "";
    boolean listening;
    int stepsRequired;
    int stepsDone;
    boolean stepPhase;
    private float baseVolume = 1f;
    private SensorManager sensorManager;
    private SensorEventListener stepListener;
    private float accelFiltered = SensorManager.GRAVITY_EARTH;
    private boolean accelAbove;
    private long lastStepMs;
    private int failedListens;

    private static final String[] FRASES = {
            "Hoy es un buen día para avanzar.",
            "Lo que hagas hoy se nota mañana.",
            "Primero te levantas, después negocias con el sueño.",
            "La disciplina le gana al talento.",
            "Un día más para construir algo grande.",
            "Arriba, que el día ya empezó."
    };

    private final Runnable nagRunnable = new Runnable() {
        @Override
        public void run() {
            if (finishing) return;
            if (!ttsReady) {
                handler.postDelayed(this, 3000);
                return;
            }
            say(nagText(), "nag");
        }
    };

    private final Runnable stopRunnable = this::stopAll;

    private final Runnable listenTimeout = () -> {
        if (!listening) return;
        Listener l = listener;
        if (l != null) l.onCancelListen();
        onListenEnded(null);
    };

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (started) return START_NOT_STICKY;
        started = true;
        instance = this;

        if (intent != null) {
            kind = intent.getIntExtra("kind", Scheduler.KIND_NORMAL);
            difficulty = intent.getIntExtra("diff", 1);
            checkMinutes = intent.getIntExtra("check", 0);
            stepsRequired = Math.max(0, intent.getIntExtra("steps", 0));
            String l = intent.getStringExtra("label");
            label = l == null ? "" : l.trim();
        }

        startForegroundNow();

        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "despierta:alarma");
        wakeLock.acquire(MAX_RING_MS + 60_000L);

        total = (kind == Scheduler.KIND_CHECK) ? 1 : (difficulty >= 2 ? 3 : 2);
        solved = 0;
        newQuestion();
        lastMessage = "Resuelve para apagar la alarma";

        startSound();
        startVibration();
        tts = new TextToSpeech(this, this);

        handler.postDelayed(stopRunnable, MAX_RING_MS);
        // Si la voz no arranca, igual seguimos sonando; reintenta hablar en 4 s.
        handler.postDelayed(nagRunnable, 4000);

        try {
            Intent ring = new Intent(this, RingActivity.class);
            ring.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_USER_ACTION);
            startActivity(ring);
        } catch (Exception ignored) {
        }
        return START_NOT_STICKY;
    }

    // ---------- Notificación en primer plano (abre la pantalla de alarma) ----------

    private void startForegroundNow() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Alarma sonando",
                NotificationManager.IMPORTANCE_HIGH);
        ch.setSound(null, null);
        ch.enableVibration(false);
        ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(ch);

        Intent ring = new Intent(this, RingActivity.class);
        ring.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_USER_ACTION);
        PendingIntent pi = PendingIntent.getActivity(this, 7, ring,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(kind == Scheduler.KIND_CHECK ? "¿Sigues despierto?" : "¡Despierta!")
                .setContentText("Toca aquí y resuelve la pregunta para apagarla")
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setFullScreenIntent(pi, true)
                .setContentIntent(pi)
                .setOngoing(true)
                .build();

        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else {
            startForeground(1, n);
        }
    }

    // ---------- Sonido y vibración ----------

    private AudioAttributes alarmAttrs() {
        return new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
    }

    private void startSound() {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        try {
            am.setStreamVolume(AudioManager.STREAM_ALARM,
                    am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0);
        } catch (Exception ignored) {
        }
        Uri uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        if (uri == null) uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
        if (uri == null) return;
        try {
            player = new MediaPlayer();
            player.setAudioAttributes(alarmAttrs());
            player.setDataSource(this, uri);
            player.setLooping(true);
            player.prepare();
            player.start();
        } catch (Exception e) {
            player = null;
        }
    }

    private void setPlayerVolume(float v) {
        if (player != null) {
            try {
                player.setVolume(v, v);
            } catch (Exception ignored) {
            }
        }
    }

    private void startVibration() {
        vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
        if (vibrator != null && vibrator.hasVibrator()) {
            try {
                vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 800, 700}, 0), alarmAttrs());
            } catch (Exception ignored) {
            }
        }
    }

    private void stopSound() {
        if (player != null) {
            try {
                player.stop();
            } catch (Exception ignored) {
            }
            try {
                player.release();
            } catch (Exception ignored) {
            }
            player = null;
        }
        if (vibrator != null) {
            try {
                vibrator.cancel();
            } catch (Exception ignored) {
            }
        }
    }

    // ---------- Voz ----------

    @Override
    public void onInit(int status) {
        if (status != TextToSpeech.SUCCESS || tts == null) return;
        int r = tts.setLanguage(new Locale("es", "PE"));
        if (r < 0) r = tts.setLanguage(new Locale("es", "US"));
        if (r < 0) r = tts.setLanguage(new Locale("es", "ES"));
        if (r < 0) tts.setLanguage(new Locale("es"));
        tts.setAudioAttributes(alarmAttrs());
        tts.setSpeechRate(0.95f);
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override
            public void onStart(String utteranceId) {
            }

            @Override
            public void onDone(String utteranceId) {
                handler.post(() -> afterSpeech(utteranceId));
            }

            @Override
            public void onError(String utteranceId) {
                handler.post(() -> afterSpeech(utteranceId));
            }
        });
        ttsReady = true;
        handler.removeCallbacks(nagRunnable);
        handler.postDelayed(nagRunnable, 1500);
    }

    private void say(String text, String id) {
        lastMessage = text;
        notifyListener();
        handler.removeCallbacks(nagRunnable);
        boolean fin = "fin".equals(id);
        if (!ttsReady) {
            if (fin) handler.postDelayed(stopRunnable, 1500);
            else handler.postDelayed(nagRunnable, 10000);
            return;
        }
        setPlayerVolume(0.12f);
        Bundle p = new Bundle();
        p.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1f);
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, p, id);
        // Respaldo por si el motor de voz no avisa que terminó.
        if (fin) {
            handler.removeCallbacks(stopRunnable);
            handler.postDelayed(stopRunnable, 15000);
        } else {
            handler.postDelayed(nagRunnable, 25000);
        }
    }

    private void afterSpeech(String id) {
        if ("fin".equals(id)) {
            stopAll();
            return;
        }
        if (finishing) return;
        handler.removeCallbacks(nagRunnable);
        if (stepPhase) {
            setPlayerVolume(baseVolume);
            handler.postDelayed(nagRunnable, 15000);
            return;
        }
        Listener l = listener;
        if (l != null && l.canListen() && failedListens < 3) {
            startListening();
            return;
        }
        setPlayerVolume(baseVolume);
        handler.postDelayed(nagRunnable, 9000);
    }

    // ---------- Escucha de la respuesta hablada ----------

    private void startListening() {
        Listener l = listener;
        if (l == null || finishing) return;
        listening = true;
        setPlayerVolume(0f);
        lastMessage = "🎤 Te escucho… di el número";
        notifyListener();
        handler.removeCallbacks(listenTimeout);
        handler.postDelayed(listenTimeout, 10000);
        l.onListen();
    }

    /** Botón "Hablar" de la pantalla: callar la voz y escuchar ya. */
    void requestListen() {
        if (finishing || listening) return;
        if (tts != null) {
            try {
                tts.stop();
            } catch (Exception ignored) {
            }
        }
        handler.removeCallbacks(nagRunnable);
        failedListens = 0;
        startListening();
    }

    /**
     * Resultado del reconocimiento de voz.
     * @return -1 = no se entendió, 0 = incorrecto, 1 = correcto y faltan, 2 = apagada
     */
    int onListenEnded(List<String> heard) {
        if (!listening) return -1;
        listening = false;
        handler.removeCallbacks(listenTimeout);
        if (finishing) return 2;
        Integer first = null;
        boolean right = false;
        if (heard != null) {
            for (String h : heard) {
                Integer n = Numeros.parse(h);
                if (n == null) continue;
                if (first == null) first = n;
                if (n == answer) right = true;
            }
        }
        if (first == null) {
            failedListens++;
            setPlayerVolume(1f);
            if (heard == null || heard.isEmpty()) {
                lastMessage = "No te escuché. Responde con el teclado o toca 🎤";
                notifyListener();
                handler.postDelayed(nagRunnable, 6000);
            } else {
                say("No te entendí. Dime solo el número. ¿Cuánto es " + questionSpoken + "?", "nag");
            }
            return -1;
        }
        failedListens = 0;
        return submit(right ? answer : first);
    }

    private String horaHablada() {
        Calendar c = Calendar.getInstance();
        int h24 = c.get(Calendar.HOUR_OF_DAY);
        int m = c.get(Calendar.MINUTE);
        int h = h24 % 12 == 0 ? 12 : h24 % 12;
        String base = (h == 1) ? "Es la una" : "Son las " + h;
        String min = (m == 0) ? " en punto" : " y " + m;
        String parte = h24 < 12 ? " de la mañana" : (h24 < 19 ? " de la tarde" : " de la noche");
        return base + min + parte;
    }

    private String nagText() {
        String name = Store.getName(this);
        if (stepPhase) {
            int faltan = Math.max(0, stepsRequired - stepsDone);
            String[] n = {"Camina, " + name + ". ", "No te acuestes, " + name + ". ", "Sigue caminando. ",
                    "Sal de la cama, " + name + ". "};
            return n[rnd.nextInt(n.length)] + "Te faltan " + faltan + " pasos.";
        }
        String q = "¿Cuánto es " + questionSpoken + "?";
        speakCount++;
        if (speakCount == 1) {
            if (kind == Scheduler.KIND_CHECK) {
                return name + ", ¿sigues despierto? Demuéstramelo. " + q;
            }
            String nota = label.isEmpty() ? "" : " Recuerda: " + label + ".";
            return "Buenos días " + name + ". " + horaHablada() + "." + nota + " "
                    + FRASES[rnd.nextInt(FRASES.length)] + " Para apagarme, resuelve esto. " + q;
        }
        String[] nags = {
                name + ", sigo aquí. No me voy a callar. ",
                "Vamos " + name + ", arriba. ",
                "No te vuelvas a dormir, " + name + ". ",
                "Abre los ojos y responde. ",
                name + ", despierta. ",
                "El día ya empezó, " + name + ". "
        };
        String extra = (speakCount % 4 == 0) ? horaHablada() + ". " : "";
        return nags[rnd.nextInt(nags.length)] + extra + q;
    }

    // ---------- Preguntas ----------

    private int r(int lo, int hi) {
        return lo + rnd.nextInt(hi - lo + 1);
    }

    private void setQ(int ans, String text, String spoken) {
        answer = ans;
        questionText = text;
        questionSpoken = spoken;
    }

    /**
     * Fácil: sumas simples. Media: operaciones de dos pasos moderadas.
     * Difícil: multiplicaciones de dos cifras, divisiones y operaciones combinadas.
     */
    private void newQuestion() {
        int d = (kind == Scheduler.KIND_CHECK) ? 0 : difficulty;
        int a, b, c;
        if (d <= 0) {
            a = r(3, 19);
            b = r(2, 15);
            setQ(a + b, a + " + " + b, a + " más " + b);
        } else if (d == 1) {
            switch (rnd.nextInt(4)) {
                case 0:
                    a = r(12, 25);
                    b = r(3, 7);
                    setQ(a * b, a + " × " + b, a + " por " + b);
                    break;
                case 1:
                    a = r(120, 300);
                    b = r(25, 95);
                    setQ(a - b, a + " − " + b, a + " menos " + b);
                    break;
                case 2:
                    a = r(15, 60);
                    b = r(12, 45);
                    c = r(3, 9);
                    setQ(a + b + c, a + " + " + b + " + " + c, a + " más " + b + " más " + c);
                    break;
                default:
                    a = r(4, 9);
                    b = r(3, 8);
                    c = r(5, 20);
                    setQ(a * b + c, a + " × " + b + " + " + c, a + " por " + b + ", más " + c);
                    break;
            }
        } else {
            switch (rnd.nextInt(4)) {
                case 0:
                    a = r(13, 39);
                    b = r(11, 19);
                    setQ(a * b, a + " × " + b, a + " por " + b);
                    break;
                case 1:
                    b = r(6, 9);
                    c = r(24, 99);
                    a = b * c;
                    setQ(c, a + " ÷ " + b, a + " dividido entre " + b);
                    break;
                case 2:
                    a = r(18, 39);
                    b = r(6, 9);
                    c = r(25, 99);
                    setQ(a * b - c, a + " × " + b + " − " + c, a + " por " + b + ", menos " + c);
                    break;
                default:
                    a = r(12, 35);
                    b = r(14, 48);
                    c = r(3, 7);
                    setQ((a + b) * c, "(" + a + " + " + b + ") × " + c,
                            a + " más " + b + ", todo por " + c);
                    break;
            }
        }
    }

    /** @return 0 = incorrecto, 1 = correcto y faltan preguntas, 2 = alarma apagada */
    int submit(int value) {
        if (finishing) return 2;
        if (listening) {
            listening = false;
            handler.removeCallbacks(listenTimeout);
            Listener l = listener;
            if (l != null) l.onCancelListen();
        }
        if (value != answer) {
            say("No, esa no es. Otra vez: ¿cuánto es " + questionSpoken + "?", "nag");
            return 0;
        }
        solved++;
        if (solved < total) {
            newQuestion();
            say("Bien. Ahora la siguiente: ¿cuánto es " + questionSpoken + "?", "nag");
            return 1;
        }
        if (stepsRequired > 0 && !stepPhase) {
            startStepPhase();
            return 1;
        }
        finishAlarm();
        return 2;
    }

    // ---------- Fase de pasos: hay que levantarse y caminar ----------

    private void startStepPhase() {
        stepPhase = true;
        stepsDone = 0;
        baseVolume = 0.45f;
        setPlayerVolume(baseVolume);
        registerSteps();
        String name = Store.getName(this);
        say("Muy bien " + name + ". Ahora levántate y camina " + stepsRequired
                + " pasos. No me apago hasta que camines.", "nag");
    }

    private void registerSteps() {
        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        if (sensorManager == null) return;
        Sensor detector = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR);
        boolean allowed = Build.VERSION.SDK_INT < 29
                || checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED;
        if (detector != null && allowed) {
            stepListener = new SensorEventListener() {
                @Override
                public void onSensorChanged(SensorEvent e) {
                    onStep();
                }

                @Override
                public void onAccuracyChanged(Sensor sensor, int accuracy) {
                }
            };
            sensorManager.registerListener(stepListener, detector, SensorManager.SENSOR_DELAY_FASTEST, 0);
            return;
        }
        // Respaldo: detectar pasos con el acelerómetro (picos de la aceleración al caminar).
        Sensor acc = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (acc == null) {
            stepsDone = stepsRequired; // sin sensores: no bloquear la alarma
            handler.post(this::onStep);
            return;
        }
        stepListener = new SensorEventListener() {
            @Override
            public void onSensorChanged(SensorEvent e) {
                float x = e.values[0], y = e.values[1], z = e.values[2];
                float m = (float) Math.sqrt(x * x + y * y + z * z);
                accelFiltered = accelFiltered * 0.8f + m * 0.2f;
                long now = System.currentTimeMillis();
                if (!accelAbove && accelFiltered > SensorManager.GRAVITY_EARTH + 1.6f) {
                    accelAbove = true;
                    if (now - lastStepMs > 320) {
                        lastStepMs = now;
                        onStep();
                    }
                } else if (accelAbove && accelFiltered < SensorManager.GRAVITY_EARTH + 0.4f) {
                    accelAbove = false;
                }
            }

            @Override
            public void onAccuracyChanged(Sensor sensor, int accuracy) {
            }
        };
        sensorManager.registerListener(stepListener, acc, SensorManager.SENSOR_DELAY_GAME);
    }

    private void unregisterSteps() {
        if (sensorManager != null && stepListener != null) {
            try {
                sensorManager.unregisterListener(stepListener);
            } catch (Exception ignored) {
            }
        }
        stepListener = null;
    }

    private void onStep() {
        if (finishing || !stepPhase) return;
        if (stepsDone < stepsRequired) stepsDone++;
        int faltan = stepsRequired - stepsDone;
        notifyListener();
        if (faltan <= 0) {
            unregisterSteps();
            finishAlarm();
        } else if (faltan == 10 && stepsRequired > 15) {
            say("Bien, te faltan diez pasos.", "nag");
        }
    }

    private void finishAlarm() {
        if (finishing) return;
        finishing = true;
        unregisterSteps();
        stopSound();
        String name = Store.getName(this);
        String msg;
        if (kind == Scheduler.KIND_NORMAL && checkMinutes > 0) {
            Scheduler.scheduleCheck(this, checkMinutes, stepsRequired);
            msg = "Listo " + name + ", ya estás despierto. En " + checkMinutes
                    + " minutos te vuelvo a llamar para comprobar que sigues de pie.";
        } else if (kind == Scheduler.KIND_CHECK) {
            msg = "Perfecto " + name + ", sigues de pie. Que tengas un gran día.";
        } else {
            msg = "Listo " + name + ". Que tengas un gran día.";
        }
        say(msg, "fin");
        notifyListener();
    }

    private void notifyListener() {
        if (listener != null) listener.onUpdate();
    }

    // ---------- Cierre ----------

    void stopAll() {
        cleanup();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private void cleanup() {
        if (cleaned) return;
        cleaned = true;
        finishing = true;
        handler.removeCallbacksAndMessages(null);
        unregisterSteps();
        stopSound();
        if (tts != null) {
            try {
                tts.stop();
                tts.shutdown();
            } catch (Exception ignored) {
            }
            tts = null;
        }
        if (wakeLock != null && wakeLock.isHeld()) {
            try {
                wakeLock.release();
            } catch (Exception ignored) {
            }
        }
        if (instance == this) instance = null;
        Listener l = listener;
        if (l != null) l.onFinished();
    }

    @Override
    public void onDestroy() {
        cleanup();
        super.onDestroy();
    }
}

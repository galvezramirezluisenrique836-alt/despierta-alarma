package pe.luis.despierta;

import android.content.Context;
import android.content.res.AssetManager;
import android.os.Handler;
import android.os.Looper;

import org.vosk.LibVosk;
import org.vosk.LogLevel;
import org.vosk.Model;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Reconocimiento de voz en español 100 % sin internet (Vosk).
 * El modelo viene dentro del APK (assets/model-es) y se copia una vez al almacenamiento interno.
 */
public class VoskEngine {
    private static final String ASSET_DIR = "model-es";
    private static volatile Model model;
    private static volatile boolean loading;
    private static volatile String error;

    /** Palabras permitidas: solo números en español (mejora mucho la precisión). */
    static final String GRAMMAR;

    static {
        String[] w = {"cero", "uno", "un", "una", "dos", "tres", "cuatro", "cinco", "seis", "siete", "ocho",
                "nueve", "diez", "once", "doce", "trece", "catorce", "quince", "dieciséis", "dieciseis",
                "diecisiete", "dieciocho", "diecinueve", "veinte", "veintiuno", "veintiún", "veintidós",
                "veintitrés", "veinticuatro", "veinticinco", "veintiséis", "veintisiete", "veintiocho",
                "veintinueve", "treinta", "cuarenta", "cincuenta", "sesenta", "setenta", "ochenta",
                "noventa", "cien", "ciento", "doscientos", "trescientos", "cuatrocientos", "quinientos",
                "seiscientos", "setecientos", "ochocientos", "novecientos", "mil", "y"};
        StringBuilder sb = new StringBuilder("[\"");
        for (int i = 0; i < w.length; i++) {
            if (i > 0) sb.append(' ');
            sb.append(w[i]);
        }
        sb.append("\", \"[unk]\"]");
        GRAMMAR = sb.toString();
    }

    public static boolean ready() {
        return model != null;
    }

    public static Model model() {
        return model;
    }

    public static String error() {
        return error;
    }

    /** Prepara el modelo en segundo plano. done se ejecuta en el hilo principal. */
    public static void prepare(Context ctx, Runnable done) {
        Context c = ctx.getApplicationContext();
        Handler main = new Handler(Looper.getMainLooper());
        if (model != null) {
            if (done != null) main.post(done);
            return;
        }
        if (loading) return;
        loading = true;
        new Thread(() -> {
            try {
                LibVosk.setLogLevel(LogLevel.WARNINGS);
                File dir = new File(c.getFilesDir(), ASSET_DIR);
                File marker = new File(dir, ".listo-" + BuildConfigVersion.code(c));
                if (!marker.exists()) {
                    deleteRecursive(dir);
                    copyAssetDir(c.getAssets(), ASSET_DIR, dir);
                    //noinspection ResultOfMethodCallIgnored
                    marker.createNewFile();
                }
                model = new Model(dir.getAbsolutePath());
                error = null;
            } catch (Throwable t) {
                error = String.valueOf(t.getMessage());
            } finally {
                loading = false;
                if (done != null) main.post(done);
            }
        }, "vosk-prepare").start();
    }

    private static void copyAssetDir(AssetManager am, String path, File out) throws Exception {
        String[] list = am.list(path);
        if (list == null || list.length == 0) {
            //noinspection ResultOfMethodCallIgnored
            out.getParentFile().mkdirs();
            try (InputStream in = am.open(path); OutputStream os = new FileOutputStream(out)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            }
            return;
        }
        //noinspection ResultOfMethodCallIgnored
        out.mkdirs();
        for (String name : list) copyAssetDir(am, path + "/" + name, new File(out, name));
    }

    private static void deleteRecursive(File f) {
        if (f == null || !f.exists()) return;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteRecursive(k);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    /** Versión instalada, para recopiar el modelo si la app se actualiza. */
    static class BuildConfigVersion {
        static long code(Context c) {
            try {
                return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionCode;
            } catch (Throwable e) {
                return 0;
            }
        }
    }
}

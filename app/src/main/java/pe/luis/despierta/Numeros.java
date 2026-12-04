package pe.luis.despierta;

import java.text.Normalizer;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Convierte lo que dijiste ("ciento dos", "102", "cuarenta y cinco") en un número. */
public class Numeros {
    private static final Map<String, Integer> V = new HashMap<>();

    static {
        String[] u = {"cero", "uno", "dos", "tres", "cuatro", "cinco", "seis", "siete", "ocho", "nueve",
                "diez", "once", "doce", "trece", "catorce", "quince", "dieciseis", "diecisiete",
                "dieciocho", "diecinueve", "veinte", "veintiuno", "veintidos", "veintitres",
                "veinticuatro", "veinticinco", "veintiseis", "veintisiete", "veintiocho", "veintinueve"};
        for (int i = 0; i < u.length; i++) V.put(u[i], i);
        V.put("un", 1);
        V.put("una", 1);
        V.put("veintiun", 21);
        V.put("treinta", 30);
        V.put("cuarenta", 40);
        V.put("cincuenta", 50);
        V.put("sesenta", 60);
        V.put("setenta", 70);
        V.put("ochenta", 80);
        V.put("noventa", 90);
        V.put("cien", 100);
        V.put("ciento", 100);
        V.put("doscientos", 200);
        V.put("doscientas", 200);
        V.put("trescientos", 300);
        V.put("trescientas", 300);
        V.put("cuatrocientos", 400);
        V.put("cuatrocientas", 400);
        V.put("quinientos", 500);
        V.put("quinientas", 500);
        V.put("seiscientos", 600);
        V.put("seiscientas", 600);
        V.put("setecientos", 700);
        V.put("setecientas", 700);
        V.put("ochocientos", 800);
        V.put("ochocientas", 800);
        V.put("novecientos", 900);
        V.put("novecientas", 900);
    }

    private static final Pattern DIGITS = Pattern.compile("\\d+");

    public static Integer parse(String text) {
        if (text == null) return null;
        String s = Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        String compact = s.replace(".", "").replace(",", "").replace(" ", "");
        Matcher m = DIGITS.matcher(compact);
        if (m.find()) {
            try {
                return Integer.parseInt(m.group());
            } catch (NumberFormatException ignored) {
            }
        }
        s = s.replace("-", " ");
        int total = 0;
        int current = 0;
        boolean found = false;
        for (String t : s.split("[^a-z]+")) {
            if (t.isEmpty()) continue;
            if (t.equals("mil")) {
                current = (current == 0 ? 1 : current) * 1000;
                total += current;
                current = 0;
                found = true;
                continue;
            }
            Integer v = V.get(t);
            if (v != null) {
                current += v;
                found = true;
            }
        }
        return found ? total + current : null;
    }
}

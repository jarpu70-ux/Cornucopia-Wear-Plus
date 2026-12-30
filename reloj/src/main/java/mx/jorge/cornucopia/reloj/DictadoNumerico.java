package mx.jorge.cornucopia.reloj;

import java.util.Locale;

/** Strict transcription of digit-by-digit Spanish. Never pads, truncates or guesses missing digits. */
public final class DictadoNumerico {
    private DictadoNumerico() {}

    public static String interpretar(String spoken, int exactDigits, int maxDigits) {
        if (spoken == null || spoken.length() > 160 || exactDigits < 0 || maxDigits < 1) return null;
        String s = spoken.trim().toLowerCase(Locale.ROOT);
        if (s.isEmpty()) return null;
        // Speech engines sometimes use a comma followed by whitespace as punctuation in a list.
        // A comma without whitespace is kept as a possible decimal separator.
        if (exactDigits > 0) s = s.replaceAll(",\\s+", " ");
        StringBuilder result = new StringBuilder();
        int repeat = 1;
        for (String token : s.split("\\s+")) {
            if (token.equals("doble") || token.equals("triple")) {
                if (repeat != 1) return null;
                repeat = token.equals("doble") ? 2 : 3;
                continue;
            }
            String digit = palabra(token);
            if (digit != null) {
                for (int i = 0; i < repeat; i++) result.append(digit);
                repeat = 1;
                continue;
            }
            if (repeat != 1) return null;
            if (token.equals("punto") || token.equals("coma") || token.equals(".") || token.equals(",")) {
                if (exactDigits > 0) return null;
                result.append('.');
            } else if (token.matches("[0-9]+")) {
                result.append(token);
            } else if (exactDigits == 0 && token.matches("[0-9]+[.,][0-9]+")) {
                result.append(token.replace(',', '.'));
            } else {
                return null;
            }
        }
        if (repeat != 1) return null;
        String value = result.toString();
        if (exactDigits > 0) return value.matches("[0-9]{" + exactDigits + "}") ? value : null;
        if (!value.matches("[0-9]+(?:\\.[0-9]+)?")) return null;
        if (value.replace(".", "").length() > maxDigits) return null;
        return value;
    }

    private static String palabra(String token) {
        switch (token) {
            case "cero": case "0": return "0";
            case "uno": case "un": case "una": case "1": return "1";
            case "dos": case "2": return "2";
            case "tres": case "3": return "3";
            case "cuatro": case "4": return "4";
            case "cinco": case "5": return "5";
            case "seis": case "6": return "6";
            case "siete": case "7": return "7";
            case "ocho": case "8": return "8";
            case "nueve": case "9": return "9";
            default: return null;
        }
    }
}

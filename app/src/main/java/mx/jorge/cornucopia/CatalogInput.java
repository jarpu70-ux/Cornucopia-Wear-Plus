package mx.jorge.cornucopia;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.MultiFormatWriter;

/** Validación compartida de un alta manual de catálogo; nunca completa verificadores. */
public final class CatalogInput {
    private CatalogInput() {}
    public static int digits(String kind) {
        switch (kind) {
            case "EAN13": return 13;
            case "EAN8": case "UPCE": return 8;
            case "UPCA": return 12;
            case "CODE128": return 0;
            default: throw new IllegalArgumentException("TIPO DE CÓDIGO DESCONOCIDO");
        }
    }
    public static void validate(String kind, String payload, String name, String weight, String price) {
        if (name == null || name.trim().isEmpty() || name.length() > 120)
            throw new IllegalArgumentException("INGRESA UN NOMBRE (MÁXIMO 120 CARACTERES)");
        int n = digits(kind);
        if (payload == null || payload.isEmpty()) throw new IllegalArgumentException("INGRESA EL CÓDIGO");
        if (n > 0 && !payload.matches("[0-9]{" + n + "}"))
            throw new IllegalArgumentException("EL CÓDIGO REQUIERE " + n + " DÍGITOS");
        if (n == 0 && (payload.length() > 80 || !payload.matches("[ -~]+")))
            throw new IllegalArgumentException("CODE 128: 1 A 80 CARACTERES ASCII IMPRIMIBLES");
        if (kind.equals("EAN13")) Ean13Codec.validate(payload);
        else {
            BarcodeFormat format;
            switch (kind) {
                case "EAN8": format = BarcodeFormat.EAN_8; break;
                case "UPCA": format = BarcodeFormat.UPC_A; break;
                case "UPCE": format = BarcodeFormat.UPC_E; break;
                default: format = BarcodeFormat.CODE_128;
            }
            try {
                new MultiFormatWriter().encode(payload, format, 1, 1);
            } catch (com.google.zxing.WriterException e) {
                throw new IllegalArgumentException("CÓDIGO NO VÁLIDO", e);
            }
        }
        decimal(weight, "PESO");
        decimal(price, "PRECIO");
    }
    private static void decimal(String value, String name) {
        if (value == null || (!value.isEmpty() && (!value.matches("[0-9]+(?:\\.[0-9]+)?") || value.length() > 20)))
            throw new IllegalArgumentException(name + ": INGRESA UN NÚMERO O DÉJALO VACÍO");
    }
}

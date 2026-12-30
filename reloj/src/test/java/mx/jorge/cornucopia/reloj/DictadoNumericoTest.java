package mx.jorge.cornucopia.reloj;

import org.junit.Test;
import static org.junit.Assert.*;

public class DictadoNumericoTest {
    @Test public void conservaLasCincoCifras() {
        String[] words = {"cero","uno","dos","tres","cuatro","cinco","seis","siete","ocho","nueve"};
        for (int k=0;k<100000;k++) {
            String value = Integer.toString(k+100000).substring(1);
            StringBuilder voice = new StringBuilder();
            for (char d : value.toCharArray()) voice.append(words[d-'0']).append(' ');
            assertEquals(value, DictadoNumerico.interpretar(voice.toString(), 5, 8));
            assertEquals(value, DictadoNumerico.interpretar(value, 5, 8));
        }
    }

    @Test public void cerosRepeticionesYDecimal() {
        assertEquals("003250", DictadoNumerico.interpretar("cero cero tres dos cinco cero",6,8));
        assertEquals("003250", DictadoNumerico.interpretar("doble cero tres dos cinco cero",6,8));
        assertEquals("000", DictadoNumerico.interpretar("triple cero",3,8));
        assertEquals("003", DictadoNumerico.interpretar("cero, cero, tres",3,8));
        assertEquals("1.05", DictadoNumerico.interpretar("uno punto cero cinco",0,8));
        assertEquals("1.5", DictadoNumerico.interpretar("uno coma cinco",0,8));
        assertEquals("1.05", DictadoNumerico.interpretar("1,05",0,8));
        assertEquals("12.34", DictadoNumerico.interpretar("12.34",0,4));
    }

    @Test public void noAdivinaNiTrunca() {
        assertNull(DictadoNumerico.interpretar("3250",6,8));
        assertNull(DictadoNumerico.interpretar("0032500",6,8));
        assertNull(DictadoNumerico.interpretar("uno punto dos",3,8));
        assertNull(DictadoNumerico.interpretar("doble 23",3,8));
        assertNull(DictadoNumerico.interpretar("ciento dos",3,8));
        assertNull(DictadoNumerico.interpretar("12.345",0,4));
        assertNull(DictadoNumerico.interpretar("1.2.3",0,8));
        assertNull(DictadoNumerico.interpretar("1, 5",0,8));
        assertNull(DictadoNumerico.interpretar("-2",0,8));
        assertNull(DictadoNumerico.interpretar("١٢٣",3,8));
        assertNull(DictadoNumerico.interpretar("uno ruido dos",2,8));
        assertNull(DictadoNumerico.interpretar("uno doble",2,8));
    }
}

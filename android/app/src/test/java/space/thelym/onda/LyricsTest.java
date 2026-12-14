package space.thelym.onda;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class LyricsTest {
    @Test public void ordersSharedLinesAndFractions() {
        List<Lyrics> lines = Lyrics.parse("[ar:Onda]\n[00:04.25][00:01.5]Hola\n[01:10.123]Fin\n[00:10]");
        assertEquals(3, lines.size());
        assertEquals(1500L, lines.get(0).ms);
        assertEquals(4250L, lines.get(1).ms);
        assertEquals(70123L, lines.get(2).ms);
        assertEquals("Hola", lines.get(0).text);
        assertTrue(Lyrics.parse("Letra sin marcas").isEmpty());
    }
}

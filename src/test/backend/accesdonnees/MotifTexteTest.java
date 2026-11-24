package backend.accesdonnees;

import static org.junit.jupiter.api.Assertions.*;

import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

/** Le comportement de ~ (PostgreSQL) est vérifié ici avec java.util.regex : même syntaxe pour ces motifs. */
class MotifTexteTest {

    private static boolean trouve(String texte, String nom) {
        return Pattern.compile(MotifTexte.regexContient(texte)).matcher(nom).find();
    }

    @Test
    void regexContient_ignoreLaCasseDesLettresAccentuees() {
        assertEquals("[éÉ][gG][lL][iI][sS][eE]", MotifTexte.regexContient("église"));
        assertTrue(trouve("église", "Église Saint-Germain"));
        assertTrue(trouve("Église", "ancienne église"));
        assertFalse(trouve("église", "Eglise")); // comme le filtre Java : l'accent compte
    }

    @Test
    void regexContient_caracteresSpeciauxPrisLitteralement() {
        assertTrue(trouve("a_b%.(c)", "xA_B%.(C)y"));
        assertFalse(trouve("a_b%.(c)", "aXb%Z(c)"));
        assertFalse(trouve("_", "Musée"));
        assertTrue(trouve("Saint-Malo’s 2", "SAINT-MALO’S 2"));
    }
}

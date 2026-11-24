package backend.lieu;

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ImportanceTest {

    private static Lieu lieu(TypeLieu type, String description, String siteWeb, String photo, List<String> labels) {
        return new LieuBasilic("X", "Lieu", description, type, siteWeb, photo, labels, null, null);
    }

    @Test
    void museeAvantMonumentAvantBibliotheque() {
        int musee = Importance.de(lieu(TypeLieu.MUSEE, null, null, null, null));
        int monument = Importance.de(lieu(TypeLieu.MONUMENT, null, null, null, null));
        int bibliotheque = Importance.de(lieu(TypeLieu.BIBLIOTHEQUE, null, null, null, null));
        assertTrue(musee > monument);
        assertTrue(monument > bibliotheque);
    }

    @Test
    void bonusCumules() {
        int nu = Importance.de(lieu(TypeLieu.MONUMENT, null, null, null, null));
        int complet = Importance.de(lieu(TypeLieu.MONUMENT, "desc", "https://x.fr", "https://x.fr/p.jpg", List.of(Importance.LABEL_REMARQUABLE)));
        assertEquals(nu + Importance.BONUS_DESCRIPTION + Importance.BONUS_SITE_WEB + Importance.BONUS_PHOTO + Importance.BONUS_LABEL, complet);
    }

    @Test
    void labelOrdinaire_sansBonus() {
        assertEquals(Importance.de(lieu(TypeLieu.MONUMENT, null, null, null, null)),
                Importance.de(lieu(TypeLieu.MONUMENT, null, null, null, List.of("Monument historique"))));
    }

    @Test
    void typeNull_poidsMinimal() {
        assertEquals(Importance.de(lieu(TypeLieu.AUTRE, null, null, null, null)), Importance.de(lieu(null, null, null, null, null)));
    }

    @Test
    void sql_reprendLesMemesPoids() {
        String sql = Importance.sql("l");
        assertTrue(sql.contains("when 'MUSEE' then 50"));
        assertTrue(sql.contains("'Musée de France'"));
        assertTrue(sql.contains("l.description is not null then " + Importance.BONUS_DESCRIPTION));
    }
}

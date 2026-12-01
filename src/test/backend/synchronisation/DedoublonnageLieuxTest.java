package backend.synchronisation;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import backend.synchronisation.DedoublonnageLieux.Fiche;

class DedoublonnageLieuxTest {

    private static Map<String, String> apparier(Fiche dt, Fiche... monuments) {
        return DedoublonnageLieux.apparier(List.of(dt), List.of(monuments));
    }

    @Test
    void mots_ignoreAccentsMajusculesEtMotsVides() {
        assertEquals(Set.of("eglise", "martin", "gajac"), DedoublonnageLieux.mots("ÉGLISE Saint-Martin de Gajac"));
    }

    @Test
    void memeNomMalEcrit_memeCommune_estUnDoublon() {
        assertEquals(Map.of("dt", "PA1"), apparier(new Fiche("dt", "Eglise Saint Etienne", "79001"),
                new Fiche("PA1", "Église Saint-Étienne", "79001")));
    }

    @Test
    void nomPlusLong_avecDeuxMotsCommuns_estUnDoublon() {
        assertEquals(Map.of("dt", "PA1"), apparier(new Fiche("dt", "Château du Bois de Sanzay", "79001"),
                new Fiche("PA1", "Château de Sanzay", "79001")));
    }

    @Test
    void unSeulMotCommun_nEstPasUnDoublon() {
        assertTrue(apparier(new Fiche("dt", "Eglise Saint-Jean Baptiste d'Amance", "54001"),
                new Fiche("PA1", "Eglise", "54001")).isEmpty());
    }

    @Test
    void autreCommune_nEstPasUnDoublon() {
        assertTrue(apparier(new Fiche("dt", "Château de Sanzay", "79001"), new Fiche("PA1", "Château de Sanzay", "79002")).isEmpty());
    }

    @Test
    void deuxMonumentsAussiProches_onNeChoisitPas() {
        assertTrue(apparier(new Fiche("dt", "Eglise Notre-Dame", "35001"),
                new Fiche("PA1", "Eglise Notre-Dame", "35001"), new Fiche("PA2", "Eglise Notre-Dame", "35001")).isEmpty());
    }

    @Test
    void nomIdentique_prefereAUnNomPlusLong() {
        assertEquals(Map.of("dt", "PA2"), apparier(new Fiche("dt", "Château de Sanzay", "79001"),
                new Fiche("PA1", "Château et parc de Sanzay", "79001"), new Fiche("PA2", "Château de Sanzay", "79001")));
    }
}

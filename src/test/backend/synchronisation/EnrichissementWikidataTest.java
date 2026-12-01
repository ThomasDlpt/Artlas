package backend.synchronisation;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

class EnrichissementWikidataTest {

    private static Map<String, String[]> lire(String bindings) throws Exception {
        return EnrichissementWikidata.lire(new ObjectMapper().readTree("{\"results\":{\"bindings\":[" + bindings + "]}}"));
    }

    @Test
    void garde_le_premier_site_et_la_premiere_image_par_ordre_alphabetique() throws Exception {
        Map<String, String[]> res = lire("""
                {"code":{"value":"PA00090230"},"site":{"value":"http://z.fr"},"image":{"value":"http://commons.wikimedia.org/wiki/Special:FilePath/B.jpg"}},
                {"code":{"value":"PA00090230"},"site":{"value":"http://a.fr"},"image":{"value":"http://commons.wikimedia.org/wiki/Special:FilePath/A.jpg"}}
                """);
        assertArrayEquals(new String[]{"http://a.fr", "https://commons.wikimedia.org/wiki/Special:FilePath/A.jpg?width=640"}, res.get("PA00090230"));
    }

    @Test
    void ignore_les_sites_qui_ne_sont_pas_des_liens_http() throws Exception {
        Map<String, String[]> res = lire("""
                {"code":{"value":"M0393"},"site":{"value":"javascript:alert(1)"},"image":{"value":"http://commons.wikimedia.org/wiki/Special:FilePath/C.jpg"}},
                {"code":{"value":"M0394"},"site":{"value":"ftp://musee.fr"}}
                """);
        assertNull(res.get("M0393")[0]);
        assertNotNull(res.get("M0393")[1]);
        assertFalse(res.containsKey("M0394"), "un code sans site valide ni image ne sert à rien");
    }

    @Test
    void ignore_les_lignes_sans_code() throws Exception {
        assertTrue(lire("{\"site\":{\"value\":\"http://a.fr\"}}").isEmpty());
    }
}

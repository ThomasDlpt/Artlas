package backend.synchronisation;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Complète le site web et la photo des lieux Basilic qui n'en ont pas, à partir de Wikidata.
 * L'identifiant Basilic d'un monument est son code Mérimée (PA…), celui d'un musée son code Muséofile (M…) :
 * Wikidata les stocke aussi (P380, P539), la correspondance est donc exacte, sans comparer de noms.
 * Ne remplace jamais une valeur déjà présente ni un lieu corrigé par l'administrateur.
 * Les photos restent sur Wikimedia Commons ; le front affiche leur auteur et leur licence.
 */
@Component
public class EnrichissementWikidata {
    static final String REQUETE = """
            SELECT ?code ?site ?image WHERE {
              { ?item wdt:P380 ?code } UNION { ?item wdt:P539 ?code }
              OPTIONAL { ?item wdt:P856 ?site }
              OPTIONAL { ?item wdt:P18 ?image }
              FILTER(BOUND(?site) || BOUND(?image))
            }""";
    // Largeur demandée à Commons : la fiche fait moins de 400 px de large, 640 reste net sur écran haute densité
    static final String LARGEUR_PHOTO = "?width=640";

    private final RestClient client;
    private final JdbcTemplate jdbc;

    public EnrichissementWikidata(@Value("${wikidata.url:https://query.wikidata.org/sparql}") String url, JdbcTemplate jdbc) {
        this.client = RestClient.builder()
                .baseUrl(url)
                // Wikimedia refuse les requêtes sans User-Agent identifiable
                .defaultHeader("User-Agent", "Artlas/1.0 (projet universitaire, carte des lieux culturels)")
                .build();
        this.jdbc = jdbc;
    }

    /** Vrai tant qu'aucun lieu Basilic n'a de photo : l'enrichissement n'a encore jamais abouti. */
    public boolean jamaisFait() {
        return !Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from lieu_basilic where photo is not null)", Boolean.class));
    }

    /** @return le nombre de lieux complétés */
    public int enrichir() throws JsonProcessingException {
        // lu en texte puis analysé : le convertisseur JSON de RestClient échoue sur le type application/sparql-results+json
        String texte = client.post()
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .accept(MediaType.valueOf("application/sparql-results+json"))
                .body("query=" + URLEncoder.encode(REQUETE, StandardCharsets.UTF_8))
                .retrieve()
                .body(String.class);
        JsonNode res = new ObjectMapper().readTree(texte);
        List<Object[]> lignes = new ArrayList<>();
        // "" plutôt que null : PostgreSQL ne sait pas typer un paramètre null dans coalesce
        lire(res).forEach((code, v) -> lignes.add(new Object[]{v[0] == null ? "" : v[0], v[1] == null ? "" : v[1], code}));
        int total = 0;
        for (int n : jdbc.batchUpdate("update lieu_basilic set site_web = coalesce(site_web, nullif(?, '')), photo = coalesce(photo, nullif(?, ''))"
                + " where id = ? and not corrige and (site_web is null or photo is null)", lignes)) {
            total += Math.max(n, 0);
        }
        return total;
    }

    /**
     * code Mérimée ou Muséofile -> {site, photo}. Un élément peut avoir plusieurs sites ou images :
     * on garde le premier dans l'ordre alphabétique, pour un résultat stable d'une synchro à l'autre.
     */
    static Map<String, String[]> lire(JsonNode res) {
        Map<String, String[]> parCode = new HashMap<>();
        for (JsonNode ligne : res.path("results").path("bindings")) {
            String code = ligne.path("code").path("value").asText().trim();
            if (code.isEmpty()) continue;
            String site = ligne.path("site").path("value").asText(null);
            String image = ligne.path("image").path("value").asText(null);
            String[] v = parCode.computeIfAbsent(code, k -> new String[2]);
            // seules les adresses http(s) sont gardées (même règle que les corrections de l'administrateur)
            if (site != null && site.matches("(?i)https?://\\S+")) v[0] = premier(v[0], site);
            if (image != null && image.startsWith("http")) v[1] = premier(v[1], image.replaceFirst("^http://", "https://") + LARGEUR_PHOTO);
        }
        parCode.values().removeIf(v -> v[0] == null && v[1] == null);
        return parCode;
    }

    private static String premier(String a, String b) {
        return a == null || b.compareTo(a) < 0 ? b : a;
    }
}

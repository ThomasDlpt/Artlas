package backend.synchronisation;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Repère les lieux DataTourisme qui décrivent un monument déjà présent dans Basilic (DataTourisme n'importe que des
 * monuments historiques, qui sont aussi dans Basilic) et les relie à lui (Lieu.doublonDe) : ils ne sont plus affichés,
 * la fiche Basilic reprend leur description et leur site (LieuDto).
 * Les coordonnées des deux sources diffèrent souvent de plusieurs centaines de mètres : on compare la commune et le nom,
 * pas la distance.
 */
@Component
public class DedoublonnageLieux {
    // mots trop courants pour distinguer deux monuments d'une même commune
    private static final Set<String> MOTS_VIDES = Set.of("le", "la", "les", "de", "du", "des", "et", "au", "aux",
            "en", "sur", "sous", "saint", "sainte", "st", "ste", "ancien", "ancienne");

    private final JdbcTemplate jdbc;

    public DedoublonnageLieux(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Vrai tant qu'aucun lieu n'a été relié : le dédoublonnage n'a encore jamais tourné sur cette base. */
    public boolean jamaisFait() {
        return !Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from lieu_datatourisme where doublon_de is not null)", Boolean.class));
    }

    /** Recalcule tous les liens (un lieu renommé peut ne plus être un doublon). @return le nombre de doublons reliés */
    @Transactional
    public int dedoublonner() {
        List<Fiche> dataTourisme = jdbc.query("select id, nom, commune_code_insee from lieu_datatourisme",
                (rs, i) -> new Fiche(rs.getString(1), rs.getString(2), rs.getString(3)));
        List<Fiche> monuments = jdbc.query("select id, nom, commune_code_insee from lieu_basilic where type = 'MONUMENT'",
                (rs, i) -> new Fiche(rs.getString(1), rs.getString(2), rs.getString(3)));
        Map<String, String> doublons = apparier(dataTourisme, monuments);

        jdbc.update("update lieu_datatourisme set doublon_de = null where doublon_de is not null");
        List<Object[]> lignes = doublons.entrySet().stream().map(e -> new Object[]{e.getValue(), e.getKey()}).toList();
        jdbc.batchUpdate("update lieu_datatourisme set doublon_de = ? where id = ?", lignes);
        return lignes.size();
    }

    record Fiche(String id, String nom, String commune) {}

    /**
     * id DataTourisme -> id du monument Basilic de la même commune dont le nom correspond.
     * Deux noms correspondent s'ils ont les mêmes mots significatifs, ou au moins deux en commun couvrant les deux tiers
     * du nom le plus court (« Château du Bois de Sanzay » / « Château de Sanzay »). Un seul mot commun ne suffit pas :
     * « Eglise Saint-Jean d'Amance » n'est pas forcément la fiche Basilic « Eglise » de la commune.
     * Si deux monuments correspondent aussi bien l'un que l'autre, on ne choisit pas.
     */
    static Map<String, String> apparier(List<Fiche> dataTourisme, List<Fiche> monuments) {
        Map<String, List<Fiche>> parCommune = monuments.stream().filter(m -> m.commune() != null)
                .collect(Collectors.groupingBy(Fiche::commune));
        Map<String, String> res = new HashMap<>();
        for (Fiche d : dataTourisme) {
            Set<String> motsD = mots(d.nom());
            double meilleur = 0;
            List<String> gagnants = new ArrayList<>();
            for (Fiche m : parCommune.getOrDefault(d.commune(), List.of())) {
                double score = score(motsD, mots(m.nom()));
                if (score > meilleur) {
                    meilleur = score;
                    gagnants.clear();
                }
                if (score > 0 && score == meilleur) gagnants.add(m.id());
            }
            if (gagnants.size() == 1) res.put(d.id(), gagnants.get(0));
        }
        return res;
    }

    // 0 si les noms ne correspondent pas, sinon la part du nom le plus court retrouvée dans l'autre (plus c'est haut, mieux c'est)
    private static double score(Set<String> a, Set<String> b) {
        if (a.isEmpty() || b.isEmpty()) return 0;
        Set<String> communs = new HashSet<>(a);
        communs.retainAll(b);
        double part = (double) communs.size() / Math.min(a.size(), b.size());
        if (a.equals(b)) return 2; // noms identiques : toujours préférés
        return communs.size() >= 2 && part >= 2.0 / 3 ? part : 0;
    }

    // « Église Saint-Martin de Gajac » -> {eglise, martin, gajac}
    static Set<String> mots(String nom) {
        if (nom == null) return Set.of();
        String s = Normalizer.normalize(nom.toLowerCase(), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return Arrays.stream(s.split("[^a-z0-9]+"))
                .filter(m -> m.length() > 1 && !MOTS_VIDES.contains(m))
                .collect(Collectors.toSet());
    }
}

package backend.accesdonnees;

import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Repository;

import backend.lieu.Importance;
import backend.recherche.Bbox;
import backend.recherche.FiltreRecherche;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;

/**
 * Carte dézoomée : garde, dans chaque case de grille, le lieu le plus important (Importance).
 * Requête SQL native (fonction de fenêtre row_number) construite selon le filtre.
 */
@Repository
public class SelectionLieuxRepository {

    @PersistenceContext
    private EntityManager em;

    /** Id du lieu le plus important de chaque case non vide de la zone (à importance égale, le plus petit id : résultat stable). */
    @SuppressWarnings("unchecked")
    public List<String> selectionnerParCase(Bbox zone, FiltreRecherche filtre, double pasLat, double pasLon) {
        boolean types = filtre != null && !filtre.getTypes().isEmpty();
        boolean departement = filtre != null && filtre.getCodeDepartment() != null;
        boolean label = filtre != null && filtre.getLabel() != null;
        boolean texte = filtre != null && filtre.getTexte() != null;

        // Pas calculés par le serveur (jamais saisis par le client) : écrits dans la requête
        String caseLat = String.format(Locale.ROOT, "floor(l.latitude / %.10f)", pasLat);
        String caseLon = String.format(Locale.ROOT, "floor(l.longitude / %.10f)", pasLon);
        String colonnes = "id, nom, type, latitude, longitude, description, site_web, photo, commune_code_insee, masque";

        StringBuilder sql = new StringBuilder("select id from (select l.id, row_number() over (partition by ")
                .append(caseLat).append(", ").append(caseLon)
                .append(" order by ").append(Importance.sql("l")).append(" desc, l.id) as rang")
                .append(" from (select ").append(colonnes).append(" from lieu_basilic")
                .append(" union all select ").append(colonnes).append(" from lieu_datatourisme where doublon_de is null) l");
        if (departement) sql.append(" join commune c on c.code_insee = l.commune_code_insee");
        sql.append(" where not l.masque and l.latitude between :latMin and :latMax and l.longitude between :lonMin and :lonMax");
        if (types) sql.append(" and l.type in (:types)");
        if (departement) sql.append(" and c.departement_code = :code");
        if (label) sql.append(" and exists (select 1 from lieu_labels lb where lb.lieu_id = l.id and lb.labels = :label)");
        // Pas de filtrage Java après coup ici : la comparaison doit être exacte, et ne pas dépendre de la locale de la base
        if (texte) sql.append(" and l.nom ~ :texte");
        sql.append(") t where rang = 1");

        Query requete = em.createNativeQuery(sql.toString())
                .setParameter("latMin", zone.getLatMin())
                .setParameter("latMax", zone.getLatMax())
                .setParameter("lonMin", zone.getLonMin())
                .setParameter("lonMax", zone.getLonMax());
        if (types) requete.setParameter("types", filtre.getTypes().stream().map(Enum::name).toList());
        if (departement) requete.setParameter("code", filtre.getCodeDepartment());
        if (label) requete.setParameter("label", filtre.getLabel());
        if (texte) requete.setParameter("texte", MotifTexte.regexContient(filtre.getTexte()));
        return (List<String>) requete.getResultList();
    }
}

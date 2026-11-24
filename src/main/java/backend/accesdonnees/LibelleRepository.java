package backend.accesdonnees;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Repository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

/**
 * Données brutes des noms de la carte. Les communes n'ont pas de coordonnées en base :
 * on prend la position médiane de leurs lieux (la médiane ignore un lieu mal géolocalisé).
 */
@Repository
public class LibelleRepository {

    /** Commune avec la position médiane de ses lieux et leur nombre. dep peut être null (commune importée sans département). */
    public record CommuneBrute(String nom, String dep, double latitude, double longitude, long poids) {
    }

    /** Département et nom de sa région (null si inconnue). */
    public record DepartementBrut(String code, String nom, String region) {
    }

    @PersistenceContext
    private EntityManager em;

    // Les arrondissements de Paris, Lyon et Marseille sont réunis sous le nom de leur ville
    private static final String SQL_COMMUNES = """
            with l as (
                select commune_code_insee as ci, latitude as la, longitude as lo from lieu_basilic
                    where latitude <> 0 and longitude <> 0
                union all
                select commune_code_insee, latitude, longitude from lieu_datatourisme
                    where latitude <> 0 and longitude <> 0
            )
            select regexp_replace(c.nom, ' [0-9]+(er|e) Arrondissement$', '') as nom,
                   c.departement_code as dep,
                   percentile_cont(0.5) within group (order by l.la) as lat,
                   percentile_cont(0.5) within group (order by l.lo) as lon,
                   count(*) as poids
            from l join commune c on c.code_insee = l.ci
            where c.nom is not null and c.nom <> 'null'
            group by 1, 2
            """;

    private static final String SQL_DEPARTEMENTS = """
            select d.code, d.nom, r.nom from departement d left join region r on r.code = d.region_code
            """;

    @SuppressWarnings("unchecked")
    public List<CommuneBrute> communes() {
        List<CommuneBrute> res = new ArrayList<>();
        for (Object[] l : (List<Object[]>) em.createNativeQuery(SQL_COMMUNES).getResultList()) {
            res.add(new CommuneBrute((String) l[0], (String) l[1],
                    ((Number) l[2]).doubleValue(), ((Number) l[3]).doubleValue(), ((Number) l[4]).longValue()));
        }
        return res;
    }

    @SuppressWarnings("unchecked")
    public List<DepartementBrut> departements() {
        List<DepartementBrut> res = new ArrayList<>();
        for (Object[] l : (List<Object[]>) em.createNativeQuery(SQL_DEPARTEMENTS).getResultList()) {
            res.add(new DepartementBrut((String) l[0], (String) l[1], (String) l[2]));
        }
        return res;
    }
}

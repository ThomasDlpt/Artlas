package backend.accesdonnees;

import backend.lieu.Lieu;
import backend.lieu.Source;
import backend.lieu.TypeLieu;
import backend.recherche.Bbox;
import backend.recherche.FiltreRecherche;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Repository;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

@Repository 
public interface LieuRepository extends JpaRepository<Lieu, String>{


    default boolean enregistrerLieu(Lieu lieu) {
        if (lieu == null || lieu.getId() == null) {
            return false;
        }
        // un lieu avec le meme id est deja enregistre
        if (trouverParId(lieu.getId()) != null) {
            return false;
        }
        save(lieu);
        return true;
    }

    default Lieu trouverParId(String id){
        return findById(id).orElse(null);
    }


    default List<Lieu> trouverParDepartement(String code){
        return findAll().stream().filter(l -> code.equals(codeDepartement(l))).toList();
    }

    default List<Lieu> trouverParType(TypeLieu type){
        return findAll().stream().filter(l -> l.getType() == type).toList();
    }

    // la zone est filtrée en SQL : charger toute la table à chaque déplacement de la carte prenait plus d'une minute
    // les lieux masqués par l'administrateur et les doublons d'un lieu Basilic n'apparaissent pas sur la carte
    @Query("select l from Lieu l where l.masque = false and l.doublonDe is null and l.adresse.latitude between :latMin and :latMax and l.adresse.longitude between :lonMin and :lonMax")
    List<Lieu> trouverEntre(@Param("latMin") double latMin, @Param("latMax") double latMax,
                            @Param("lonMin") double lonMin, @Param("lonMax") double lonMax);

    /** Lieux DataTourisme reconnus comme doublons de ce lieu Basilic (DedoublonnageLieux). */
    List<Lieu> findByDoublonDe(String id);

    /** Administration : id des lieux (masqués compris) dont le nom contient le motif (MotifTexte), les noms courts d'abord. */
    @Query(value = "select id from (select id, nom from lieu_basilic union all select id, nom from lieu_datatourisme) l"
            + " where l.nom ~ :motif order by length(l.nom), l.nom limit :max", nativeQuery = true)
    List<String> idsParNom(@Param("motif") String motif, @Param("max") int max);

    default List<Lieu> trouverDansZone(Bbox zone, FiltreRecherche filtre){
        return trouverEntre(zone.getLatMin(), zone.getLatMax(), zone.getLonMin(), zone.getLonMax()).stream()
            .filter(l -> l.getAdresse() != null)
            .filter(l -> zone.contient(l.getAdresse().getLatitude(), l.getAdresse().getLongitude()) && filtreOk(l, filtre))
            .toList();
    }

    default boolean filtreOk(Lieu lieu, FiltreRecherche filtre){
        if (filtre == null) return true;

        boolean typeOk = filtre.getTypes().isEmpty() || filtre.getTypes().contains(lieu.getType());
        boolean codeDepOk = filtre.getCodeDepartment() == null || filtre.getCodeDepartment().equals(codeDepartement(lieu));
        boolean labelOk =  filtre.getLabel() == null || lieu.getLabels().contains(filtre.getLabel());
        boolean texteOk =  filtre.getTexte() == null || (lieu.getNom() != null && lieu.getNom().toLowerCase().contains(filtre.getTexte().toLowerCase()));

        return typeOk && codeDepOk && labelOk && texteOk;
    }

    // code du departement du lieu, ou null si l'adresse est incomplete
    private String codeDepartement(Lieu lieu){
        if (lieu.getAdresse() == null || lieu.getAdresse().getCommune() == null || lieu.getAdresse().getCommune().getDepartement() == null) {
            return null;
        }
        return lieu.getAdresse().getCommune().getDepartement().getCode();
    }

    default List<Lieu> trouverProche(Double latitude, Double longitude, Double rayon, FiltreRecherche filtre){
        return findAll().stream()
            .filter(l -> l.getAdresse() != null)
            .filter(l -> calculDistance(latitude, longitude, l.getAdresse().getLatitude(), l.getAdresse().getLongitude()) <= rayon && filtreOk(l, filtre))
            .toList();
    }

    static double calculDistance (double lat1, double lon1, double lat2, double lon2){
        double r = 6371;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2) + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));

        return r*c;
    }

}

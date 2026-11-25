package backend.consultation;

import java.util.List;

import org.springframework.stereotype.Service;

import backend.accesdonnees.LieuRepository;
import backend.accesdonnees.SelectionLieuxRepository;
import backend.lieu.Lieu;
import backend.recherche.Bbox;
import backend.recherche.FiltreRecherche;

/**
 * Carte dézoomée : au lieu de milliers de lieux, le plus important de chaque case d'environ TAILLE_CASE_PX pixels.
 * La carte retire ensuite les marqueurs qui se chevauchent encore (CarteLeaflet), en gardant les plus importants.
 */
@Service
public class SelectionLieuxService {
    /** Côté d'une case à l'écran (px) : un peu plus qu'un marqueur (32 px). */
    static final int TAILLE_CASE_PX = 48;
    static final int ZOOM_MIN = 0;
    static final int ZOOM_MAX = 20;
    private static final int TAILLE_TUILE_PX = 256;

    private final SelectionLieuxRepository selectionRepo;
    private final LieuRepository lieuRepo;

    public SelectionLieuxService(SelectionLieuxRepository selectionRepo, LieuRepository lieuRepo) {
        if (selectionRepo == null || lieuRepo == null) {
            throw new IllegalArgumentException("repository null");
        }
        this.selectionRepo = selectionRepo;
        this.lieuRepo = lieuRepo;
    }

    public List<Lieu> selectionnerDansZone(Bbox zone, FiltreRecherche filtre, int zoom) {
        if (zone == null) {
            throw new IllegalArgumentException("zone null");
        }
        double pasLon = pasLongitude(TAILLE_CASE_PX, zoom);
        List<String> ids = selectionRepo.selectionnerParCase(zone, filtre, pasLatitude(pasLon, zone), pasLon);
        return ids.isEmpty() ? List.of() : lieuRepo.findAllById(ids);
    }

    /** Degrés de longitude couverts par taillePx pixels à ce zoom (projection Web Mercator). Aussi utilisé par LibelleService. */
    static double pasLongitude(int taillePx, int zoom) {
        int z = Math.max(ZOOM_MIN, Math.min(ZOOM_MAX, zoom));
        return taillePx * 360.0 / (TAILLE_TUILE_PX * Math.pow(2, z));
    }

    /** En Mercator, un degré de latitude est plus haut à l'écran qu'un degré de longitude : cases carrées à l'écran. */
    static double pasLatitude(double pasLon, Bbox zone) {
        double latCentre = (zone.getLatMin() + zone.getLatMax()) / 2;
        return pasLon * Math.max(0.1, Math.cos(Math.toRadians(latCentre)));
    }
}

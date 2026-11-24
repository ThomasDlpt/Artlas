package backend.consultation;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import backend.accesdonnees.LibelleRepository;
import backend.accesdonnees.LibelleRepository.CommuneBrute;
import backend.accesdonnees.LibelleRepository.DepartementBrut;
import backend.geographie.Libelle;
import backend.geographie.Libelle.TypeLibelle;
import backend.recherche.Bbox;

/**
 * Noms affichés sur la carte selon le zoom, comme Google Maps : régions de loin, puis départements,
 * puis de plus en plus de communes. La carte retire ensuite les noms qui se chevauchent (CarteLeaflet).
 *
 * Les positions viennent des lieux importés (pas de contour géographique en base) :
 * commune = position médiane de ses lieux ; département et région = position médiane de leurs communes,
 * ce qui tombe près du centre du territoire puisque les communes le couvrent.
 * Calcul coûteux (toute la table des lieux) mais les données ne changent qu'à la synchronisation : cache d'une heure.
 */
@Service
public class LibelleService {
    static final Duration DUREE_CACHE = Duration.ofHours(1);
    static final int ZOOM_MAX_REGION = 7;
    static final int ZOOM_MIN_DEPARTEMENT = 8;
    static final int ZOOM_MAX_DEPARTEMENT = 9;
    static final int ZOOM_MAX_COMMUNE = 16;
    /** Une commune au plus par case d'environ TAILLE_CASE_PX pixels (la plus importante). */
    static final int TAILLE_CASE_PX = 100;
    static final int MAX_COMMUNES = 400;
    /** Marge autour de la zone visible : un nom dont le point est juste hors écran peut déborder dedans. */
    static final double MARGE = 0.15;
    private static final int TAILLE_TUILE_PX = 256;

    private record Donnees(List<Libelle> regions, List<Libelle> departements, List<Libelle> communes, Instant chargeLe) {
    }

    private final LibelleRepository repo;
    private final Clock horloge;
    private volatile Donnees cache;

    @Autowired
    public LibelleService(LibelleRepository repo) {
        this(repo, Clock.systemUTC());
    }

    LibelleService(LibelleRepository repo, Clock horloge) {
        if (repo == null) {
            throw new IllegalArgumentException("repository null");
        }
        this.repo = repo;
        this.horloge = horloge;
    }

    /** Noms à proposer pour cette zone et ce zoom (la carte en masque encore une partie s'ils se chevauchent). */
    public List<Libelle> selectionner(Bbox zone, int zoom) {
        if (zone == null) {
            throw new IllegalArgumentException("zone null");
        }
        Donnees d = donnees();
        Bbox elargie = elargir(zone);
        List<Libelle> res = new ArrayList<>();
        if (zoom <= ZOOM_MAX_REGION) {
            d.regions().stream().filter(l -> contient(elargie, l)).forEach(res::add);
        }
        if (zoom >= ZOOM_MIN_DEPARTEMENT && zoom <= ZOOM_MAX_DEPARTEMENT) {
            d.departements().stream().filter(l -> contient(elargie, l)).forEach(res::add);
        }
        if (zoom <= ZOOM_MAX_COMMUNE) {
            res.addAll(communes(d.communes(), elargie, zoom));
        }
        return res;
    }

    /** Poids minimal (nombre de lieux) d'une commune pour être proposée à ce zoom. */
    static long seuilCommune(int zoom) {
        if (zoom <= 6) return 400;
        if (zoom == 7) return 150;
        if (zoom == 8) return 60;
        if (zoom == 9) return 25;
        if (zoom == 10) return 10;
        if (zoom == 11) return 4;
        return 1;
    }

    private static List<Libelle> communes(List<Libelle> toutes, Bbox zone, int zoom) {
        long seuil = seuilCommune(zoom);
        double pasLon = TAILLE_CASE_PX * 360.0 / (TAILLE_TUILE_PX * Math.pow(2, Math.max(0, Math.min(20, zoom))));
        double latCentre = (zone.getLatMin() + zone.getLatMax()) / 2;
        double pasLat = pasLon * Math.max(0.1, Math.cos(Math.toRadians(latCentre)));
        Map<String, Libelle> parCase = new HashMap<>();
        for (Libelle l : toutes) {
            if (l.poids() < seuil || !contient(zone, l)) continue;
            String cle = Math.floor(l.latitude() / pasLat) + ":" + Math.floor(l.longitude() / pasLon);
            Libelle deja = parCase.get(cle);
            if (deja == null || l.poids() > deja.poids()) parCase.put(cle, l);
        }
        return parCase.values().stream()
                .sorted(Comparator.comparingLong(Libelle::poids).reversed())
                .limit(MAX_COMMUNES)
                .toList();
    }

    private Donnees donnees() {
        Donnees d = cache;
        if (d == null || horloge.instant().isAfter(d.chargeLe().plus(DUREE_CACHE))) {
            synchronized (this) {
                d = cache;
                if (d == null || horloge.instant().isAfter(d.chargeLe().plus(DUREE_CACHE))) {
                    d = charger();
                    cache = d;
                }
            }
        }
        return d;
    }

    private Donnees charger() {
        Map<String, DepartementBrut> departements = new HashMap<>();
        for (DepartementBrut dep : repo.departements()) {
            if (dep.code() != null && nomValide(dep.nom())) departements.put(dep.code(), dep);
        }
        List<Libelle> communes = new ArrayList<>();
        Map<String, List<CommuneBrute>> parDepartement = new LinkedHashMap<>();
        Map<String, List<CommuneBrute>> parRegion = new LinkedHashMap<>();
        for (CommuneBrute c : repo.communes()) {
            if (!nomValide(c.nom())) continue;
            communes.add(new Libelle(TypeLibelle.COMMUNE, c.nom(), c.latitude(), c.longitude(), c.poids()));
            DepartementBrut dep = c.dep() == null ? null : departements.get(c.dep());
            if (dep == null) continue;
            parDepartement.computeIfAbsent(dep.nom(), k -> new ArrayList<>()).add(c);
            if (nomValide(dep.region())) parRegion.computeIfAbsent(dep.region(), k -> new ArrayList<>()).add(c);
        }
        return new Donnees(regrouper(TypeLibelle.REGION, parRegion), regrouper(TypeLibelle.DEPARTEMENT, parDepartement),
                communes, horloge.instant());
    }

    /** Un nom par groupe, placé à la médiane de ses communes ; poids = total des lieux. */
    private static List<Libelle> regrouper(TypeLibelle type, Map<String, List<CommuneBrute>> groupes) {
        List<Libelle> res = new ArrayList<>();
        groupes.forEach((nom, communes) -> res.add(new Libelle(type, nom,
                mediane(communes.stream().mapToDouble(CommuneBrute::latitude).toArray()),
                mediane(communes.stream().mapToDouble(CommuneBrute::longitude).toArray()),
                communes.stream().mapToLong(CommuneBrute::poids).sum())));
        return res;
    }

    static double mediane(double[] valeurs) {
        double[] v = valeurs.clone();
        java.util.Arrays.sort(v);
        int n = v.length;
        return n % 2 == 1 ? v[n / 2] : (v[n / 2 - 1] + v[n / 2]) / 2;
    }

    // Certaines données importées contiennent la chaîne "null" au lieu d'une absence de valeur
    private static boolean nomValide(String nom) {
        return nom != null && !nom.isBlank() && !nom.equalsIgnoreCase("null");
    }

    private static boolean contient(Bbox zone, Libelle l) {
        return zone.contient(l.latitude(), l.longitude());
    }

    private static Bbox elargir(Bbox zone) {
        double dLat = (zone.getLatMax() - zone.getLatMin()) * MARGE;
        double dLon = (zone.getLonMax() - zone.getLonMin()) * MARGE;
        return new Bbox(zone.getLatMin() - dLat, zone.getLatMax() + dLat, zone.getLonMin() - dLon, zone.getLonMax() + dLon);
    }
}

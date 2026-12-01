package backend.api;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import backend.consultation.LieuService;
import backend.consultation.SelectionLieuxService;
import backend.lieu.Lieu;
import backend.lieu.TypeLieu;
import backend.recherche.Bbox;
import backend.recherche.FiltreRecherche;

/**
 * API REST des lieux (consommée par LieuApi.rechercherDansZone, selectionnerDansZone et selectionner du frontend).
 * Aucune route ne renvoie toute la table (plus d'une minute) : la zone demandée est bornée, la carte dézoomée passe par /selection.
 */
@RestController
@RequestMapping("/api/lieux")
public class LieuController {
    /** Côté maximal de /zone, en degrés : le front ne l'appelle qu'à partir du zoom 12 (~1,3° de large sur un écran 4K). */
    static final double ZONE_MAX_DEGRES = 2;

    private final LieuService service;
    private final SelectionLieuxService selection;

    public LieuController(LieuService service, SelectionLieuxService selection) {
        this.service = service;
        this.selection = selection;
    }

    /** GET /api/lieux/zone?latMin=&latMax=&lonMin=&lonMax=&texte=&types=MUSEE&types=THEATRE&codeDepartement=35&label= (400 si zone trop large) */
    @GetMapping("/zone")
    public List<LieuDto> rechercherDansZone(
            @RequestParam double latMin,
            @RequestParam double latMax,
            @RequestParam double lonMin,
            @RequestParam double lonMax,
            @RequestParam(required = false) String texte,
            @RequestParam(required = false) List<TypeLieu> types,
            @RequestParam(required = false) String codeDepartement,
            @RequestParam(required = false) String label) {
        // écrit à l'envers pour refuser aussi NaN (toute comparaison avec NaN est fausse)
        if (!(latMax - latMin <= ZONE_MAX_DEGRES && lonMax - lonMin <= ZONE_MAX_DEGRES)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "zone trop large : utiliser /api/lieux/selection");
        }
        Bbox zone = new Bbox(latMin, latMax, lonMin, lonMax);
        return versDto(service.rechercherDansZone(zone, filtre(texte, types, codeDepartement, label)));
    }

    /**
     * GET /api/lieux/selection?latMin=&latMax=&lonMin=&lonMax=&zoom= + les mêmes filtres que /zone :
     * carte dézoomée, le lieu le plus important de chaque petite case de la zone.
     */
    @GetMapping("/selection")
    public List<LieuDto> selectionnerDansZone(
            @RequestParam double latMin,
            @RequestParam double latMax,
            @RequestParam double lonMin,
            @RequestParam double lonMax,
            @RequestParam int zoom,
            @RequestParam(required = false) String texte,
            @RequestParam(required = false) List<TypeLieu> types,
            @RequestParam(required = false) String codeDepartement,
            @RequestParam(required = false) String label) {
        Bbox zone = new Bbox(latMin, latMax, lonMin, lonMax);
        return versDto(selection.selectionnerDansZone(zone, filtre(texte, types, codeDepartement, label), zoom));
    }

    /**
     * GET /api/lieux/{id} : 404 si inconnu ou masqué par l'administrateur.
     * Un doublon DataTourisme renvoie le lieu Basilic qu'il double (les liens partagés avant le dédoublonnage marchent encore),
     * complété par ses doublons (description, site, sources).
     * Les id DataTourisme sont des URL : le front les encode (%2F), voir ConfigurationWeb.
     */
    @GetMapping("/{id}")
    public LieuDto selectionner(@PathVariable String id) {
        Lieu lieu = service.selectionner(id);
        if (lieu != null && lieu.getDoublonDe() != null) {
            lieu = service.selectionner(lieu.getDoublonDe());
        }
        if (lieu == null || lieu.estMasque()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "lieu inconnu : " + id);
        }
        return LieuDto.de(lieu, service.doublons(lieu.getId()));
    }

    private static FiltreRecherche filtre(String texte, List<TypeLieu> types, String codeDepartement, String label) {
        return new FiltreRecherche(types, vide(codeDepartement), vide(label), vide(texte));
    }

    // une chaîne vide compte comme un filtre absent
    private static String vide(String valeur) {
        return valeur == null || valeur.isBlank() ? null : valeur.trim();
    }

    private static List<LieuDto> versDto(List<Lieu> lieux) {
        return lieux.stream().map(LieuDto::de).toList();
    }
}

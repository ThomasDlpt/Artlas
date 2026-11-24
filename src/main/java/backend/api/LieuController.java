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
 * API REST des lieux (consommée par LieuApi.rechercher, rechercherDansZone et selectionner du frontend).
 */
@RestController
@RequestMapping("/api/lieux")
public class LieuController {
    private final LieuService service;
    private final SelectionLieuxService selection;

    public LieuController(LieuService service, SelectionLieuxService selection) {
        this.service = service;
        this.selection = selection;
    }

    /** GET /api/lieux?texte=&types=MUSEE&types=THEATRE&codeDepartement=35&label= */
    @GetMapping
    public List<LieuDto> rechercher(
            @RequestParam(required = false) String texte,
            @RequestParam(required = false) List<TypeLieu> types,
            @RequestParam(required = false) String codeDepartement,
            @RequestParam(required = false) String label) {
        return versDto(service.rechercher(filtre(texte, types, codeDepartement, label)));
    }

    /** GET /api/lieux/zone?latMin=&latMax=&lonMin=&lonMax= + les mêmes filtres que /api/lieux */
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
        Bbox zone = new Bbox(latMin, latMax, lonMin, lonMax);
        return versDto(service.rechercherDansZone(zone, filtre(texte, types, codeDepartement, label)));
    }

    /**
     * GET /api/lieux/selection?latMin=&latMax=&lonMin=&lonMax=&zoom= + les mêmes filtres :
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
     * GET /api/lieux/{id} : 404 si inconnu.
     * Les id DataTourisme sont des URL : le front les encode (%2F), voir ConfigurationWeb.
     */
    @GetMapping("/{id}")
    public LieuDto selectionner(@PathVariable String id) {
        Lieu lieu = service.selectionner(id);
        if (lieu == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "lieu inconnu : " + id);
        }
        return LieuDto.de(lieu);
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

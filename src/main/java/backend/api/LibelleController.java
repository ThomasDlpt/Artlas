package backend.api;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import backend.consultation.LibelleService;
import backend.geographie.Libelle;
import backend.recherche.Bbox;

/**
 * Noms de la carte (consommés par LibelleApi du frontend) :
 * GET /api/libelles?latMin=&latMax=&lonMin=&lonMax=&zoom= → [{ type, nom, latitude, longitude, poids }].
 */
@RestController
@RequestMapping("/api/libelles")
public class LibelleController {
    private final LibelleService service;

    public LibelleController(LibelleService service) {
        this.service = service;
    }

    @GetMapping
    public List<Libelle> lister(
            @RequestParam double latMin,
            @RequestParam double latMax,
            @RequestParam double lonMin,
            @RequestParam double lonMax,
            @RequestParam int zoom) {
        return service.selectionner(new Bbox(latMin, latMax, lonMin, lonMax), zoom);
    }
}

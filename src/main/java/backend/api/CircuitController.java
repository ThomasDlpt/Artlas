package backend.api;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import backend.circuits.Circuit;
import backend.circuits.CircuitService;
import backend.circuits.CircuitService.EtapeDemandee;

/**
 * API REST des circuits (consommée par CircuitApi du frontend).
 * Le front envoie ses étapes avec le lieu complet : seul lieu.id est lu, le reste vient de la base.
 */
@RestController
@RequestMapping("/api/circuits")
public class CircuitController {
    private final CircuitService service;

    /** Corps envoyé par le front : { nom, description, etapes: [{ numOrdre, dureeVisiteMin, lieu: { id, ... } }] }. */
    public record CircuitRequete(String nom, String description, List<EtapeRequete> etapes) {
        List<EtapeDemandee> etapesDemandees() {
            if (etapes == null) {
                return List.of();
            }
            return etapes.stream()
                    // étape null transmise telle quelle : CircuitService la refuse (400)
                    .map(e -> e == null ? null : new EtapeDemandee(e.numOrdre(), e.dureeVisiteMin(), e.lieu() == null ? null : e.lieu().id()))
                    .toList();
        }
    }

    public record EtapeRequete(int numOrdre, int dureeVisiteMin, LieuRef lieu) {
    }

    public record LieuRef(String id) {
    }

    public CircuitController(CircuitService service) {
        this.service = service;
    }

    /** POST /api/circuits/calcul : distances, durées, tronçons et tracé, sans enregistrer. */
    @PostMapping("/calcul")
    public CircuitDto calculer(@RequestBody CircuitRequete requete) {
        return CircuitDto.calcule(service.calculer(requete.nom(), requete.description(), requete.etapesDemandees()));
    }

    /** POST /api/circuits : enregistre ; renvoie le circuit avec son id et son codePartage. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CircuitDto sauvegarder(@RequestBody CircuitRequete requete) {
        return CircuitDto.enregistre(service.sauvegarder(requete.nom(), requete.description(), requete.etapesDemandees()));
    }

    /** PUT /api/circuits/{id} : remplace nom, description et étapes (404 si inconnu). */
    @PutMapping("/{id}")
    public CircuitDto modifier(@PathVariable String id, @RequestBody CircuitRequete requete) {
        Circuit circuit = service.modifier(id, requete.nom(), requete.description(), requete.etapesDemandees());
        if (circuit == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "circuit inconnu : " + id);
        }
        return CircuitDto.enregistre(circuit);
    }

    /** GET /api/circuits/partage/{codePartage} : 404 si le code est inconnu. */
    @GetMapping("/partage/{codePartage}")
    public CircuitDto chargerParCode(@PathVariable String codePartage) {
        Circuit circuit = service.chargerParCode(codePartage);
        if (circuit == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "circuit inconnu : " + codePartage);
        }
        return CircuitDto.enregistre(circuit);
    }

    /** Circuit invalide (lieu inconnu ou en double, moins de 2 étapes, durée négative) : 400 avec le message. */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<String> requeteInvalide(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(e.getMessage());
    }
}

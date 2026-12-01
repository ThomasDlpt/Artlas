package backend.api;

import java.util.Comparator;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import backend.accesdonnees.JournalSynchroRepository;
import backend.administration.AdministrationLieuxService;
import backend.administration.AdministrationLieuxService.Correction;
import backend.administration.SessionsAdmin;
import backend.lieu.Lieu;
import backend.lieu.TypeLieu;
import backend.synchronisation.JournalSynchro;
import backend.synchronisation.SynchronisationService;

/**
 * API d'administration (consommée par AuthAdminApi et AdminApi du frontend).
 * Toutes les routes sauf /connexion exigent l'en-tête « Authorization: Bearer <jeton> » : voir ConfigurationWeb.
 */
@RestController
@RequestMapping("/api/admin")
public class AdminController {
    private final SessionsAdmin sessions;
    private final SynchronisationService synchronisation;
    private final JournalSynchroRepository journaux;
    private final AdministrationLieuxService lieux;

    public record ConnexionRequete(String motDePasse) {
    }

    public record VisibiliteRequete(boolean masque) {
    }

    /** Corps envoyé par FormulaireCorrectionLieu : un lieu complet, dont seuls ces champs sont lus. */
    public record CorrectionRequete(String nom, String description, TypeLieu type, String siteWeb, String photo, AdresseRequete adresse) {
        Correction versCorrection() {
            AdresseRequete a = adresse == null ? new AdresseRequete(null, null, null) : adresse;
            String commune = a.commune() == null ? null : a.commune().nom();
            return new Correction(nom, description, type, siteWeb, photo, a.rue(), a.codePostal(), commune);
        }
    }

    public record AdresseRequete(String rue, String codePostal, CommuneRequete commune) {
    }

    public record CommuneRequete(String nom) {
    }

    public AdminController(SessionsAdmin sessions, SynchronisationService synchronisation,
                           JournalSynchroRepository journaux, AdministrationLieuxService lieux) {
        this.sessions = sessions;
        this.synchronisation = synchronisation;
        this.journaux = journaux;
        this.lieux = lieux;
    }

    /** POST /api/admin/connexion { motDePasse } : { jeton, expiration }, 401 si refusé, 429 après trop d'échecs. */
    @PostMapping("/connexion")
    public SessionsAdmin.Session connexion(@RequestBody ConnexionRequete requete) {
        SessionsAdmin.Session session = sessions.connecter(requete.motDePasse());
        if (session == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "mot de passe incorrect");
        }
        return session;
    }

    @PostMapping("/deconnexion")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deconnexion(@RequestHeader("Authorization") String entete) {
        sessions.deconnecter(ConfigurationWeb.jeton(entete));
    }

    /** GET /api/admin/synchronisations : journaux, du plus récent au plus ancien. */
    @GetMapping("/synchronisations")
    public List<JournalSynchro> journaux() {
        return journaux.findAll().stream().sorted(Comparator.comparing(JournalSynchro::getDateSynchro).reversed()).toList();
    }

    /**
     * POST /api/admin/synchronisations : synchronise toutes les sources, même si la dernière synchro a moins d'un mois.
     * Renvoie les nouveaux journaux une fois la synchro finie (la requête dure le temps de l'import).
     */
    @PostMapping("/synchronisations")
    public List<JournalSynchro> synchroniser() {
        return synchronisation.synchroniser(true);
    }

    /** GET /api/admin/lieux?texte= : lieux dont le nom contient le texte, masqués compris. */
    @GetMapping("/lieux")
    public List<LieuDto> rechercher(@RequestParam(required = false) String texte) {
        return lieux.rechercher(texte).stream().map(LieuDto::de).toList();
    }

    /** PUT /api/admin/lieux/{id} : enregistre la correction, 404 si le lieu est inconnu, 400 si un champ est invalide. */
    @PutMapping("/lieux/{id}")
    public LieuDto corriger(@PathVariable String id, @RequestBody CorrectionRequete requete) {
        return trouve(lieux.corriger(id, requete.versCorrection()), id);
    }

    /** PUT /api/admin/lieux/{id}/visibilite { masque } */
    @PutMapping("/lieux/{id}/visibilite")
    public LieuDto changerVisibilite(@PathVariable String id, @RequestBody VisibiliteRequete requete) {
        return trouve(lieux.changerVisibilite(id, requete.masque()), id);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<String> requeteInvalide(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(e.getMessage());
    }

    @ExceptionHandler(SessionsAdmin.TropDEssais.class)
    public ResponseEntity<String> tropDEssais() {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body("trop d'essais : réessayez dans une minute");
    }

    private static LieuDto trouve(Lieu lieu, String id) {
        if (lieu == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "lieu inconnu : " + id);
        }
        return LieuDto.de(lieu);
    }
}

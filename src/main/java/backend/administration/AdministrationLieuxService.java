package backend.administration;

import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import backend.accesdonnees.CommuneRepository;
import backend.accesdonnees.LieuRepository;
import backend.accesdonnees.MotifTexte;
import backend.geographie.Adresse;
import backend.geographie.Commune;
import backend.lieu.Lieu;
import backend.lieu.TypeLieu;

/**
 * Administration des lieux : recherche (masqués compris), correction et masquage.
 * Les corrections passent avant la source tant que celle-ci ne change pas (voir Lieu.appliquerSource).
 */
@Service
public class AdministrationLieuxService {
    static final int NB_RESULTATS_MAX = 8;
    static final int NOM_MAX = 255;   // varchar(255) par défaut
    static final int RUE_MAX = 1000;  // @Column(length = 1000) dans Adresse
    // même règle que le formulaire, revérifiée ici : un lien « javascript:… » deviendrait un lien piégé sur la fiche
    private static final Pattern URL = Pattern.compile("^https?://\\S+\\.\\S+$");
    private static final Pattern CODE_POSTAL = Pattern.compile("^\\d{5}$");

    /** Champs du formulaire de correction ; commune est un nom, cherché dans le département actuel du lieu. */
    public record Correction(String nom, String description, TypeLieu type, String siteWeb, String photo,
                             String rue, String codePostal, String commune) {
    }

    private final LieuRepository lieuRepo;
    private final CommuneRepository communeRepo;

    public AdministrationLieuxService(LieuRepository lieuRepo, CommuneRepository communeRepo) {
        this.lieuRepo = lieuRepo;
        this.communeRepo = communeRepo;
    }

    /** Au plus NB_RESULTATS_MAX lieux dont le nom contient le texte, les noms les plus courts d'abord. */
    @Transactional(readOnly = true)
    public List<Lieu> rechercher(String texte) {
        if (texte == null || texte.isBlank()) {
            return List.of();
        }
        List<String> ids = lieuRepo.idsParNom(MotifTexte.regexContient(texte.trim()), NB_RESULTATS_MAX);
        // findAllById ne garde pas l'ordre de la requête
        return lieuRepo.findAllById(ids).stream().sorted(Comparator.comparingInt(l -> ids.indexOf(l.getId()))).toList();
    }

    /**
     * Enregistre la correction ; renvoie null si le lieu est inconnu.
     * @throws IllegalArgumentException si un champ est invalide (rien n'est modifié)
     */
    @Transactional
    public Lieu corriger(String id, Correction c) {
        Lieu lieu = lieuRepo.trouverParId(id);
        if (lieu == null) {
            return null;
        }
        if (c == null) {
            throw new IllegalArgumentException("correction vide");
        }
        if (c.nom() != null && c.nom().trim().length() > NOM_MAX) {
            throw new IllegalArgumentException("le nom dépasse " + NOM_MAX + " caractères");
        }
        verifierUrl(c.siteWeb(), "site web");
        verifierUrl(c.photo(), "photo");
        Adresse adresse = nouvelleAdresse(lieu.getAdresse(), c);
        lieu.corriger(c.nom(), c.description(), c.type(), vide(c.siteWeb()), vide(c.photo()), adresse);
        return lieuRepo.save(lieu);
    }

    /** Masque ou réaffiche le lieu ; renvoie null si le lieu est inconnu. */
    @Transactional
    public Lieu changerVisibilite(String id, boolean masque) {
        Lieu lieu = lieuRepo.trouverParId(id);
        if (lieu == null) {
            return null;
        }
        lieu.masquer(masque);
        return lieuRepo.save(lieu);
    }

    // la position (latitude, longitude) n'est pas modifiable : elle reste celle de la source
    private Adresse nouvelleAdresse(Adresse actuelle, Correction c) {
        String rue = vide(c.rue());
        String codePostal = vide(c.codePostal());
        String nomCommune = vide(c.commune());
        if (actuelle == null) {
            if (rue != null || codePostal != null || nomCommune != null) {
                throw new IllegalArgumentException("ce lieu n'a pas de position : son adresse ne peut pas être corrigée");
            }
            return null;
        }
        if (rue != null && rue.length() > RUE_MAX) {
            throw new IllegalArgumentException("la rue dépasse " + RUE_MAX + " caractères");
        }
        if (codePostal != null && !CODE_POSTAL.matcher(codePostal).matches()) {
            throw new IllegalArgumentException("le code postal fait 5 chiffres");
        }
        if (nomCommune == null) {
            throw new IllegalArgumentException("la commune est obligatoire");
        }
        return new Adresse(rue, codePostal, commune(actuelle.getCommune(), nomCommune), actuelle.getLatitude(), actuelle.getLongitude());
    }

    // Une commune renommée est cherchée dans le même département : il y a des dizaines de « Saint-Martin » en France
    private Commune commune(Commune actuelle, String nom) {
        if (actuelle.getNom().equalsIgnoreCase(nom)) {
            return actuelle;
        }
        String dep = actuelle.getDepartement() == null ? null : actuelle.getDepartement().getCode();
        List<Commune> candidates = communeRepo.findByNomIgnoreCase(nom).stream()
                .filter(x -> dep == null || (x.getDepartement() != null && dep.equals(x.getDepartement().getCode())))
                .toList();
        if (candidates.size() != 1) {
            throw new IllegalArgumentException(candidates.isEmpty()
                    ? "commune inconnue dans ce département : " + nom
                    : "plusieurs communes s'appellent " + nom + " dans ce département");
        }
        return candidates.get(0);
    }

    private static void verifierUrl(String valeur, String champ) {
        if (vide(valeur) != null && !URL.matcher(valeur.trim()).matches()) {
            throw new IllegalArgumentException(champ + " : adresse complète attendue, commençant par https://");
        }
    }

    private static String vide(String valeur) {
        return valeur == null || valeur.isBlank() ? null : valeur.trim();
    }
}

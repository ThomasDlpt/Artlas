package backend.circuits;

import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import backend.accesdonnees.CircuitRepository;
import backend.accesdonnees.LieuRepository;
import backend.lieu.Lieu;

/**
 * Calcul, sauvegarde, modification et partage des circuits.
 * Les calculs (distance, durées, commune de départ) restent dans Circuit : ce service ne fait que l'assembler.
 */
@Service
public class CircuitService {
    static final int ESSAIS_CODE_MAX = 5;

    private final CircuitRepository circuitRepo;
    private final LieuRepository lieuRepo;

    /** Étape telle qu'elle arrive du front : seul l'id du lieu compte, le lieu est relu en base. */
    public record EtapeDemandee(int numOrdre, int dureeVisiteMin, String idLieu) {
    }

    public CircuitService(CircuitRepository circuitRepo, LieuRepository lieuRepo) {
        if (circuitRepo == null || lieuRepo == null) {
            throw new IllegalArgumentException("repository null");
        }
        this.circuitRepo = circuitRepo;
        this.lieuRepo = lieuRepo;
    }

    /** Construit le circuit et calcule ses valeurs, sans l'enregistrer. */
    @Transactional(readOnly = true)
    public Circuit calculer(String nom, String description, List<EtapeDemandee> etapes) {
        Circuit circuit = new Circuit(nomOuDefaut(nom), description);
        remplirEtapes(circuit, etapes);
        return circuit;
    }

    /** Enregistre un nouveau circuit (au moins 2 étapes) et le renvoie avec son code de partage. */
    @Transactional
    public Circuit sauvegarder(String nom, String description, List<EtapeDemandee> etapes) {
        Circuit circuit = new Circuit(nomOuDefaut(nom), description);
        remplirEtapes(circuit, etapes);
        verifierValide(circuit);
        // Code tiré au hasard : en cas de collision (rare), on en tire un autre plutôt que d'échouer sur la contrainte unique
        for (int essai = 1; circuitRepo.existsByCodePartage(circuit.getCodePartage()); essai++) {
            if (essai >= ESSAIS_CODE_MAX) {
                throw new IllegalStateException("aucun code de partage libre après " + ESSAIS_CODE_MAX + " essais");
            }
            circuit.changerCodePartage();
        }
        return circuitRepo.save(circuit);
    }

    /** Remplace le nom, la description et les étapes d'un circuit existant ; le code de partage ne change pas. Null si l'id est inconnu. */
    @Transactional
    public Circuit modifier(String id, String nom, String description, List<EtapeDemandee> etapes) {
        Circuit circuit = circuitRepo.findById(id).orElse(null);
        if (circuit == null) {
            return null;
        }
        circuit.setNom(nomOuDefaut(nom));
        circuit.setDescription(description);
        while (circuit.getNbEtapes() > 0) {
            circuit.retirerEtape(circuit.getNbEtapes());
        }
        remplirEtapes(circuit, etapes);
        verifierValide(circuit);
        return circuitRepo.save(circuit);
    }

    /** Circuit partagé, null si le code est inconnu. */
    @Transactional(readOnly = true)
    public Circuit chargerParCode(String codePartage) {
        return circuitRepo.trouverParCodePartage(codePartage);
    }

    private void remplirEtapes(Circuit circuit, List<EtapeDemandee> etapes) {
        if (etapes == null) {
            return;
        }
        // Validées avant le tri : une étape null ferait échouer le comparateur (NullPointerException, donc erreur 500)
        if (etapes.stream().anyMatch(e -> e == null || e.idLieu() == null || e.idLieu().isBlank())) {
            throw new IllegalArgumentException("chaque étape doit désigner un lieu");
        }
        List<EtapeDemandee> triees = etapes.stream().sorted(Comparator.comparingInt(EtapeDemandee::numOrdre)).toList();
        for (EtapeDemandee e : triees) {
            Lieu lieu = lieuRepo.trouverParId(e.idLieu());
            if (lieu == null) {
                throw new IllegalArgumentException("lieu inconnu : " + e.idLieu());
            }
            circuit.ajouterEtape(lieu, e.dureeVisiteMin());
        }
    }

    private static void verifierValide(Circuit circuit) {
        if (!circuit.estValide()) {
            throw new IllegalArgumentException("un circuit doit avoir au moins " + Circuit.NB_ETAPES_MIN + " étapes");
        }
    }

    private static String nomOuDefaut(String nom) {
        return nom == null || nom.isBlank() ? "Mon circuit" : nom.trim();
    }
}

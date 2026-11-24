package backend.api;

import java.util.ArrayList;
import java.util.List;

import backend.circuits.Circuit;
import backend.circuits.EtapeCircuit;
import backend.geographie.Adresse;

/**
 * Circuit tel que le frontend le reçoit (§ 7 de docs/design/README.md, plus le détail affiché par le panneau Circuit) :
 * tronçons entre étapes consécutives, tracé [[lat, lon], ...] et répartition visite / marche.
 * id et codePartage sont null pour un simple calcul (circuit non enregistré).
 */
public record CircuitDto(
        String id,
        String nom,
        String description,
        String codePartage,
        double distanceKm,
        int dureeMinutes,
        int dureeVisitesMin,
        int dureeMarcheMin,
        String communeDepart,
        List<EtapeDto> etapes,
        List<TronconDto> troncons,
        List<double[]> trace) {

    public record EtapeDto(int numOrdre, int dureeVisiteMin, LieuDto lieu) {
    }

    /** Trajet à pied entre l'étape i et l'étape i + 1. */
    public record TronconDto(double distanceKm, int dureeMarcheMin) {
    }

    public static CircuitDto calcule(Circuit circuit) {
        return de(circuit, false);
    }

    public static CircuitDto enregistre(Circuit circuit) {
        return de(circuit, true);
    }

    private static CircuitDto de(Circuit circuit, boolean enregistre) {
        List<EtapeCircuit> etapes = circuit.getEtapes();
        List<EtapeDto> etapesDto = new ArrayList<>();
        List<TronconDto> troncons = new ArrayList<>();
        List<double[]> trace = new ArrayList<>();
        int dureeVisites = 0;
        for (int i = 0; i < etapes.size(); i++) {
            EtapeCircuit e = etapes.get(i);
            etapesDto.add(new EtapeDto(e.getNumOrdre(), e.getDureeVisiteMin(), LieuDto.de(e.getLieu())));
            dureeVisites += e.getDureeVisiteMin();
            Adresse adresse = e.getLieu().getAdresse();
            if (adresse != null && adresse.positionConnue()) {
                trace.add(new double[] { adresse.getLatitude(), adresse.getLongitude() });
            }
            if (i > 0) {
                double km = Circuit.distanceTroncon(etapes.get(i - 1).getLieu().getAdresse(), adresse);
                troncons.add(new TronconDto(arrondi(km), (int) Math.round(km / Circuit.VITESSE_MARCHE_KMH * 60)));
            }
        }
        return new CircuitDto(
                enregistre ? circuit.getId() : null,
                circuit.getNom(),
                circuit.getDescription(),
                enregistre ? circuit.getCodePartage() : null,
                arrondi(circuit.getDistanceKm()),
                circuit.getDureeMinutes(),
                dureeVisites,
                circuit.getDureeMinutes() - dureeVisites, // même arrondi que Circuit.recalculer
                circuit.getCommuneDepart() != null ? circuit.getCommuneDepart().getNom() : null,
                etapesDto,
                troncons,
                trace);
    }

    // une décimale, comme l'affichage
    private static double arrondi(double km) {
        return Math.round(km * 10) / 10.0;
    }
}

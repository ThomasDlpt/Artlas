package backend.consultation;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import backend.accesdonnees.LibelleRepository;
import backend.accesdonnees.LibelleRepository.CommuneBrute;
import backend.accesdonnees.LibelleRepository.DepartementBrut;
import backend.geographie.Libelle;
import backend.geographie.Libelle.TypeLibelle;
import backend.recherche.Bbox;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LibelleServiceTest {

    private static final Bbox BRETAGNE = new Bbox(47.0, 49.0, -5.0, -1.0);

    @Mock
    private LibelleRepository repo;

    private final AtomicReference<Instant> maintenant = new AtomicReference<>(Instant.parse("2026-11-24T12:00:00Z"));
    private LibelleService service;

    @BeforeEach
    void setUp() {
        Clock horloge = new Clock() {
            public ZoneOffset getZone() { return ZoneOffset.UTC; }
            public Clock withZone(java.time.ZoneId z) { return this; }
            public Instant instant() { return maintenant.get(); }
        };
        service = new LibelleService(repo, horloge);
        lenient().when(repo.departements()).thenReturn(List.of(
                new DepartementBrut("35", "Ille-et-Vilaine", "Bretagne"),
                new DepartementBrut("29", "Finistère", "Bretagne"),
                new DepartementBrut("99", "null", "null")));
        lenient().when(repo.communes()).thenReturn(List.of(
                new CommuneBrute("Rennes", "35", 48.11, -1.68, 220),
                new CommuneBrute("Vitré", "35", 48.12, -1.21, 30),
                new CommuneBrute("Bruz", "35", 48.02, -1.74, 3),
                new CommuneBrute("Brest", "29", 48.39, -4.49, 90),
                new CommuneBrute("Quimper", "29", 48.00, -4.10, 40),
                new CommuneBrute("null", "35", 48.0, -1.5, 5),
                new CommuneBrute("Sans département", null, 47.5, -2.0, 2)));
    }

    private static List<String> noms(List<Libelle> l, TypeLibelle type) {
        return l.stream().filter(x -> x.type() == type).map(Libelle::nom).sorted().toList();
    }

    @Test
    void constructeur_repoNull_leveException() {
        assertThrows(IllegalArgumentException.class, () -> new LibelleService(null));
    }

    @Test
    void zoneNull_leveException() {
        assertThrows(IllegalArgumentException.class, () -> service.selectionner(null, 8));
    }

    @Test
    void deLoin_regionsEtGrandesVillesSeulement() {
        List<Libelle> res = service.selectionner(BRETAGNE, 6);
        assertEquals(List.of("Bretagne"), noms(res, TypeLibelle.REGION));
        assertTrue(noms(res, TypeLibelle.DEPARTEMENT).isEmpty());
        assertTrue(noms(res, TypeLibelle.COMMUNE).isEmpty()); // aucune commune n'atteint le seuil du zoom 6
    }

    @Test
    void zoom8_departementsEtVillesAuDessusDuSeuil() {
        List<Libelle> res = service.selectionner(BRETAGNE, 8);
        assertEquals(List.of("Finistère", "Ille-et-Vilaine"), noms(res, TypeLibelle.DEPARTEMENT));
        assertTrue(noms(res, TypeLibelle.REGION).isEmpty());
        assertEquals(List.of("Brest", "Rennes"), noms(res, TypeLibelle.COMMUNE)); // seuil 60
    }

    @Test
    void deTresPres_toutesLesCommunesMaisPlusDeRegionNiDepartement() {
        List<Libelle> res = service.selectionner(BRETAGNE, 14);
        assertEquals(List.of("Brest", "Bruz", "Quimper", "Rennes", "Sans département", "Vitré"), noms(res, TypeLibelle.COMMUNE));
        assertTrue(noms(res, TypeLibelle.REGION).isEmpty());
        assertTrue(noms(res, TypeLibelle.DEPARTEMENT).isEmpty());
    }

    @Test
    void nomsNull_ignores() {
        List<Libelle> res = service.selectionner(BRETAGNE, 14);
        assertFalse(res.stream().anyMatch(l -> l.nom().equalsIgnoreCase("null")));
    }

    @Test
    void departement_placeALaMedianeDeSesCommunes_poidsCumule() {
        Libelle ille = service.selectionner(BRETAGNE, 8).stream()
                .filter(l -> l.nom().equals("Ille-et-Vilaine")).findFirst().orElseThrow();
        assertEquals(48.11, ille.latitude(), 1e-9); // médiane de 48.11, 48.12, 48.02 (la commune "null" est ignorée)
        assertEquals(-1.68, ille.longitude(), 1e-9);
        assertEquals(253, ille.poids());
    }

    @Test
    void horsZone_ignore() {
        assertTrue(service.selectionner(new Bbox(43.0, 44.0, 5.0, 6.0), 14).isEmpty());
    }

    @Test
    void uneCommuneParCase_laPlusImportante() {
        // au zoom 10, une case fait environ 0,14° de longitude : Rennes et Cesson-Sévigné (2 km) tombent dans la même
        when(repo.communes()).thenReturn(List.of(
                new CommuneBrute("Rennes", "35", 48.11, -1.68, 220),
                new CommuneBrute("Cesson-Sévigné", "35", 48.12, -1.65, 15)));
        assertEquals(List.of("Rennes"), noms(service.selectionner(BRETAGNE, 10), TypeLibelle.COMMUNE));
    }

    @Test
    void cache_rechargeApresUneHeure() {
        service.selectionner(BRETAGNE, 8);
        service.selectionner(BRETAGNE, 9);
        verify(repo, times(1)).communes();

        maintenant.set(maintenant.get().plus(LibelleService.DUREE_CACHE).plusSeconds(1));
        service.selectionner(BRETAGNE, 8);
        verify(repo, times(2)).communes();
    }

    @Test
    void mediane_pairEtImpair() {
        assertEquals(2.0, LibelleService.mediane(new double[] { 3, 1, 2 }));
        assertEquals(2.5, LibelleService.mediane(new double[] { 4, 1, 2, 3 }));
    }

    @Test
    void seuilCommune_decroitAvecLeZoom() {
        for (int z = 5; z < 13; z++) {
            assertTrue(LibelleService.seuilCommune(z) >= LibelleService.seuilCommune(z + 1));
        }
        assertEquals(1, LibelleService.seuilCommune(14));
    }
}

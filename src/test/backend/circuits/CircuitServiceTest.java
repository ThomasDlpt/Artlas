package backend.circuits;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import backend.accesdonnees.CircuitRepository;
import backend.accesdonnees.LieuRepository;
import backend.circuits.CircuitService.EtapeDemandee;
import backend.geographie.Adresse;
import backend.geographie.Commune;
import backend.lieu.Lieu;
import backend.lieu.LieuBasilic;
import backend.lieu.TypeLieu;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CircuitServiceTest {

    @Mock
    private CircuitRepository circuitRepo;
    @Mock
    private LieuRepository lieuRepo;

    private CircuitService service;
    private Lieu parlement;
    private Lieu musee;

    @BeforeEach
    void setUp() {
        service = new CircuitService(circuitRepo, lieuRepo);
        Commune rennes = new Commune("35238", "Rennes");
        parlement = new LieuBasilic("L1", "Parlement de Bretagne", null, TypeLieu.MONUMENT, null, null, null, LocalDate.now(),
                new Adresse("Place du Parlement", "35000", rennes, 48.1124, -1.6781));
        musee = new LieuBasilic("L2", "Musée des Beaux-Arts", null, TypeLieu.MUSEE, null, null, null, LocalDate.now(),
                new Adresse("20 quai Émile Zola", "35000", rennes, 48.1097, -1.6744));
        lenient().when(lieuRepo.trouverParId("L1")).thenReturn(parlement);
        lenient().when(lieuRepo.trouverParId("L2")).thenReturn(musee);
    }

    private static List<EtapeDemandee> deuxEtapes() {
        return List.of(new EtapeDemandee(1, 45, "L1"), new EtapeDemandee(2, 60, "L2"));
    }

    //----------------------Constructeur-----------------------------
    @Test
    void constructeur_repoNull_leveException() {
        assertThrows(IllegalArgumentException.class, () -> new CircuitService(null, lieuRepo));
        assertThrows(IllegalArgumentException.class, () -> new CircuitService(circuitRepo, null));
    }

    //----------------------Calculer-----------------------------
    @Test
    void calculer_ordonneLesEtapesEtNEnregistrePas() {
        // étapes reçues dans le désordre : l'ordre suit numOrdre
        Circuit c = service.calculer("Rennes", null, List.of(new EtapeDemandee(2, 60, "L2"), new EtapeDemandee(1, 45, "L1")));

        assertEquals(2, c.getNbEtapes());
        assertSame(parlement, c.getEtapes().get(0).getLieu());
        assertEquals("Rennes", c.getCommuneDepart().getNom());
        assertTrue(c.getDistanceKm() > 0);
        verify(circuitRepo, never()).save(any());
    }

    @Test
    void calculer_nomVide_nomParDefaut() {
        assertEquals("Mon circuit", service.calculer("  ", null, deuxEtapes()).getNom());
    }

    @Test
    void calculer_lieuInconnu_leveException() {
        when(lieuRepo.trouverParId("X")).thenReturn(null);
        assertThrows(IllegalArgumentException.class,
                () -> service.calculer("c", null, List.of(new EtapeDemandee(1, 10, "X"))));
    }

    @Test
    void calculer_etapeSansLieu_leveException() {
        assertThrows(IllegalArgumentException.class,
                () -> service.calculer("c", null, List.of(new EtapeDemandee(1, 10, null))));
    }

    @Test
    void calculer_lieuEnDouble_leveException() {
        assertThrows(IllegalArgumentException.class,
                () -> service.calculer("c", null, List.of(new EtapeDemandee(1, 10, "L1"), new EtapeDemandee(2, 10, "L1"))));
    }

    //----------------------Sauvegarder-----------------------------
    @Test
    void sauvegarder_circuitValide_enregistre() {
        when(circuitRepo.save(any(Circuit.class))).thenAnswer(inv -> inv.getArgument(0));

        Circuit c = service.sauvegarder("Rennes", "à pied", deuxEtapes());

        assertNotNull(c.getCodePartage());
        assertEquals("à pied", c.getDescription());
        verify(circuitRepo).save(c);
    }

    @Test
    void sauvegarder_uneSeuleEtape_leveException() {
        assertThrows(IllegalArgumentException.class,
                () -> service.sauvegarder("c", null, List.of(new EtapeDemandee(1, 10, "L1"))));
        verify(circuitRepo, never()).save(any());
    }

    @Test
    void sauvegarder_codeDejaPris_enTireUnAutre() {
        when(circuitRepo.existsByCodePartage(anyString())).thenReturn(true, true, false);
        when(circuitRepo.save(any(Circuit.class))).thenAnswer(inv -> inv.getArgument(0));

        Circuit c = service.sauvegarder("Rennes", null, deuxEtapes());

        verify(circuitRepo, times(3)).existsByCodePartage(anyString());
        verify(circuitRepo).save(c);
    }

    @Test
    void sauvegarder_aucunCodeLibre_leveExceptionSansEnregistrer() {
        when(circuitRepo.existsByCodePartage(anyString())).thenReturn(true);
        assertThrows(IllegalStateException.class, () -> service.sauvegarder("Rennes", null, deuxEtapes()));
        verify(circuitRepo, times(CircuitService.ESSAIS_CODE_MAX)).existsByCodePartage(anyString());
        verify(circuitRepo, never()).save(any());
    }

    @Test
    void calculer_etapeNull_leveIllegalArgument() {
        // avant : NullPointerException dans le tri, donc erreur 500 au lieu de 400
        assertThrows(IllegalArgumentException.class,
                () -> service.calculer("c", null, java.util.Arrays.asList(null, new EtapeDemandee(1, 10, "L1"))));
    }

    //----------------------Modifier-----------------------------
    @Test
    void modifier_remplaceLesEtapesEtGardeLeCode() {
        Circuit existant = new Circuit("Ancien", null);
        existant.ajouterEtape(musee, 10);
        existant.ajouterEtape(parlement, 10);
        String code = existant.getCodePartage();
        when(circuitRepo.findById(existant.getId())).thenReturn(Optional.of(existant));
        when(circuitRepo.save(any(Circuit.class))).thenAnswer(inv -> inv.getArgument(0));

        Circuit c = service.modifier(existant.getId(), "Nouveau", "desc", deuxEtapes());

        assertEquals("Nouveau", c.getNom());
        assertEquals(code, c.getCodePartage());
        assertSame(parlement, c.getEtapes().get(0).getLieu());
        assertEquals(45, c.getEtapes().get(0).getDureeVisiteMin());
    }

    @Test
    void modifier_idInconnu_renvoieNull() {
        when(circuitRepo.findById("X")).thenReturn(Optional.empty());
        assertNull(service.modifier("X", "c", null, deuxEtapes()));
    }

    //----------------------Charger par code-----------------------------
    @Test
    void chargerParCode_delegueAuRepository() {
        Circuit c = new Circuit("c", null);
        when(circuitRepo.trouverParCodePartage("ABCD2345")).thenReturn(c);
        assertSame(c, service.chargerParCode("ABCD2345"));
    }
}

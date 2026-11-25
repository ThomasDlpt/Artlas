package backend.consultation;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import backend.accesdonnees.LieuRepository;
import backend.accesdonnees.SelectionLieuxRepository;
import backend.lieu.Lieu;
import backend.lieu.LieuBasilic;
import backend.lieu.TypeLieu;
import backend.recherche.Bbox;
import backend.recherche.FiltreRecherche;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SelectionLieuxServiceTest {

    @Mock
    private SelectionLieuxRepository selectionRepo;
    @Mock
    private LieuRepository lieuRepo;

    private SelectionLieuxService service;

    @BeforeEach
    void setUp() {
        service = new SelectionLieuxService(selectionRepo, lieuRepo);
    }

    @Test
    void constructeur_repoNull_leveException() {
        assertThrows(IllegalArgumentException.class, () -> new SelectionLieuxService(null, lieuRepo));
        assertThrows(IllegalArgumentException.class, () -> new SelectionLieuxService(selectionRepo, null));
    }

    @Test
    void selectionnerDansZone_zoneNull_leveException() {
        assertThrows(IllegalArgumentException.class, () -> service.selectionnerDansZone(null, null, 8));
    }

    @Test
    void pasLongitude_diviseParDeuxAChaqueZoom() {
        assertEquals(SelectionLieuxService.pasLongitude(SelectionLieuxService.TAILLE_CASE_PX, 8) / 2, SelectionLieuxService.pasLongitude(SelectionLieuxService.TAILLE_CASE_PX, 9), 1e-12);
        // zoom 0 : toute la Terre (360°) tient dans 256 px
        assertEquals(SelectionLieuxService.TAILLE_CASE_PX * 360.0 / 256, SelectionLieuxService.pasLongitude(SelectionLieuxService.TAILLE_CASE_PX, 0), 1e-12);
    }

    @Test
    void pasLongitude_zoomHorsBornes_ramene() {
        assertEquals(SelectionLieuxService.pasLongitude(SelectionLieuxService.TAILLE_CASE_PX, 0), SelectionLieuxService.pasLongitude(SelectionLieuxService.TAILLE_CASE_PX, -3), 1e-12);
        assertEquals(SelectionLieuxService.pasLongitude(SelectionLieuxService.TAILLE_CASE_PX, 20), SelectionLieuxService.pasLongitude(SelectionLieuxService.TAILLE_CASE_PX, 40), 1e-12);
    }

    @Test
    void pasLatitude_plusPetitLoinDeLEquateur() {
        assertEquals(1.0, SelectionLieuxService.pasLatitude(1.0, new Bbox(-1.0, 1.0, 0.0, 1.0)), 1e-3);
        assertEquals(Math.cos(Math.toRadians(48)), SelectionLieuxService.pasLatitude(1.0, new Bbox(47.0, 49.0, -3.0, -1.0)), 1e-12);
    }

    @Test
    void selectionnerDansZone_chargeLesLieuxSelectionnes() {
        Bbox zone = new Bbox(47.0, 49.0, -3.0, -1.0);
        FiltreRecherche filtre = new FiltreRecherche(List.of(TypeLieu.MUSEE), null, null, null);
        double pasLon = SelectionLieuxService.pasLongitude(SelectionLieuxService.TAILLE_CASE_PX, 9);
        List<Lieu> lieux = List.of(new LieuBasilic("M1", "Musée", null, TypeLieu.MUSEE, null, null, null, null, null));
        when(selectionRepo.selectionnerParCase(eq(zone), eq(filtre), doubleThat(p -> p < pasLon), eq(pasLon))).thenReturn(List.of("M1"));
        when(lieuRepo.findAllById(List.of("M1"))).thenReturn(lieux);

        assertSame(lieux, service.selectionnerDansZone(zone, filtre, 9));
    }

    @Test
    void selectionnerDansZone_aucunLieu_neRechargeRien() {
        when(selectionRepo.selectionnerParCase(any(), any(), anyDouble(), anyDouble())).thenReturn(List.of());

        assertTrue(service.selectionnerDansZone(new Bbox(0.0, 1.0, 0.0, 1.0), null, 9).isEmpty());
        verifyNoInteractions(lieuRepo);
    }
}

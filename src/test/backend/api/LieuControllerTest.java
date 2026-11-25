package backend.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import backend.consultation.LieuService;
import backend.consultation.SelectionLieuxService;

/** Test du contrôleur seul (MockMvc autonome) : la zone demandée à /zone est bornée avant tout accès à la base. */
@ExtendWith(MockitoExtension.class)
class LieuControllerTest {

    @Mock
    private LieuService service;
    @Mock
    private SelectionLieuxService selection;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new LieuController(service, selection)).build();
    }

    @Test
    void zone_petite_interrogeLeService() throws Exception {
        when(service.rechercherDansZone(any(), any())).thenReturn(List.of());

        mvc.perform(get("/api/lieux/zone").param("latMin", "48.0").param("latMax", "48.2").param("lonMin", "-1.8").param("lonMax", "-1.5"))
            .andExpect(status().isOk());
    }

    @Test
    void zone_tropLarge_400SansToucherLaBase() throws Exception {
        mvc.perform(get("/api/lieux/zone").param("latMin", "41").param("latMax", "51").param("lonMin", "-5").param("lonMax", "9"))
            .andExpect(status().isBadRequest());
        mvc.perform(get("/api/lieux/zone").param("latMin", "NaN").param("latMax", "48").param("lonMin", "-1.8").param("lonMax", "-1.5"))
            .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }
}

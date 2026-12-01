package backend.administration;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SessionsAdminTest {

    /** Horloge qu'on avance à la main. */
    private static class Horloge extends Clock {
        Instant maintenant = Instant.parse("2026-12-01T10:00:00Z");

        void avancer(Duration d) {
            maintenant = maintenant.plus(d);
        }

        @Override
        public Instant instant() {
            return maintenant;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }

    private Horloge horloge;
    private SessionsAdmin sessions;

    @BeforeEach
    void setUp() {
        horloge = new Horloge();
        sessions = new SessionsAdmin("bon-mot-de-passe", horloge);
    }

    @Test
    void bonMotDePasse_ouvreUneSessionValide() {
        SessionsAdmin.Session s = sessions.connecter("bon-mot-de-passe");
        assertNotNull(s);
        assertTrue(sessions.verifier(s.jeton()));
        assertFalse(sessions.verifier("jeton-invente"));
        assertFalse(sessions.verifier(null));
    }

    @Test
    void mauvaisMotDePasse_refuse() {
        assertNull(sessions.connecter("mauvais"));
        assertNull(sessions.connecter(null));
    }

    @Test
    void sansMotDePasseConfigure_administrationFermee() {
        SessionsAdmin fermee = new SessionsAdmin("", horloge);
        assertNull(fermee.connecter(""));
        assertNull(fermee.connecter("n'importe quoi"));
    }

    @Test
    void session_expireApres30MinSansActivite_etActiviteLaProlonge() {
        String jeton = sessions.connecter("bon-mot-de-passe").jeton();
        horloge.avancer(Duration.ofMinutes(25));
        assertTrue(sessions.verifier(jeton)); // repousse l'expiration
        horloge.avancer(Duration.ofMinutes(25));
        assertTrue(sessions.verifier(jeton));
        horloge.avancer(Duration.ofMinutes(31));
        assertFalse(sessions.verifier(jeton));
    }

    @Test
    void deconnexion_invalideLeJeton() {
        String jeton = sessions.connecter("bon-mot-de-passe").jeton();
        sessions.deconnecter(jeton);
        assertFalse(sessions.verifier(jeton));
    }

    @Test
    void tropDEchecs_bloqueMemeLeBonMotDePasse_pendantUneMinute() {
        for (int i = 0; i < SessionsAdmin.ECHECS_MAX; i++) {
            assertNull(sessions.connecter("mauvais"));
        }
        assertThrows(SessionsAdmin.TropDEssais.class, () -> sessions.connecter("bon-mot-de-passe"));
        horloge.avancer(Duration.ofSeconds(61));
        assertNotNull(sessions.connecter("bon-mot-de-passe"));
    }
}

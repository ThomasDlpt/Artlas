package backend.administration;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Base64;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Sessions de l'administrateur (V1 : un seul mot de passe, propriété artlas.admin.mot-de-passe de application-secret.properties).
 * Jetons aléatoires gardés en mémoire : un redémarrage du serveur déconnecte l'administrateur.
 * Une session expire après INACTIVITE_MAX sans requête, comme côté front.
 */
@Component
public class SessionsAdmin {
    static final Duration INACTIVITE_MAX = Duration.ofMinutes(30);
    /** Contre les essais en rafale : au-delà de ECHECS_MAX mots de passe faux en une minute, toute connexion est refusée. */
    static final int ECHECS_MAX = 5;
    private static final Duration FENETRE_ECHECS = Duration.ofMinutes(1);

    /** Connexion refusée sans vérifier le mot de passe (trop d'échecs récents). */
    public static class TropDEssais extends RuntimeException {
    }

    /** Session ouverte : le jeton à renvoyer dans l'en-tête Authorization et son expiration (ms depuis 1970). */
    public record Session(String jeton, long expiration) {
    }

    private final byte[] empreinteMotDePasse; // null : aucun mot de passe configuré, l'administration reste fermée
    private final Clock horloge;
    private final Map<String, Instant> jetons = new ConcurrentHashMap<>(); // jeton -> dernière activité
    private final Deque<Instant> echecs = new ArrayDeque<>();
    private final SecureRandom alea = new SecureRandom();

    @Autowired
    public SessionsAdmin(@Value("${artlas.admin.mot-de-passe:}") String motDePasse) {
        this(motDePasse, Clock.systemUTC());
    }

    SessionsAdmin(String motDePasse, Clock horloge) {
        this.empreinteMotDePasse = motDePasse == null || motDePasse.isBlank() ? null : sha256(motDePasse);
        this.horloge = horloge;
    }

    /**
     * Ouvre une session si le mot de passe est le bon, sinon renvoie null.
     * @throws TropDEssais après ECHECS_MAX échecs dans la dernière minute
     */
    public synchronized Session connecter(String motDePasse) {
        Instant maintenant = horloge.instant();
        while (!echecs.isEmpty() && echecs.peekFirst().isBefore(maintenant.minus(FENETRE_ECHECS))) {
            echecs.pollFirst();
        }
        if (echecs.size() >= ECHECS_MAX) {
            throw new TropDEssais();
        }
        // empreintes de même longueur comparées en temps constant : la réponse ne trahit ni le début ni la longueur du mot de passe
        if (empreinteMotDePasse == null || motDePasse == null || !MessageDigest.isEqual(empreinteMotDePasse, sha256(motDePasse))) {
            echecs.addLast(maintenant);
            return null;
        }
        jetons.values().removeIf(derniere -> expire(derniere, maintenant)); // ménage des sessions abandonnées
        byte[] octets = new byte[32];
        alea.nextBytes(octets);
        String jeton = Base64.getUrlEncoder().withoutPadding().encodeToString(octets);
        jetons.put(jeton, maintenant);
        return new Session(jeton, maintenant.plus(INACTIVITE_MAX).toEpochMilli());
    }

    /** Vrai si le jeton ouvre une session en cours ; chaque requête repousse son expiration. */
    public boolean verifier(String jeton) {
        if (jeton == null) {
            return false;
        }
        Instant maintenant = horloge.instant();
        Instant derniere = jetons.get(jeton);
        if (derniere == null || expire(derniere, maintenant)) {
            jetons.remove(jeton);
            return false;
        }
        jetons.put(jeton, maintenant);
        return true;
    }

    public void deconnecter(String jeton) {
        if (jeton != null) {
            jetons.remove(jeton);
        }
    }

    private static boolean expire(Instant derniere, Instant maintenant) {
        return derniere.plus(INACTIVITE_MAX).isBefore(maintenant);
    }

    private static byte[] sha256(String texte) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(texte.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e); // SHA-256 est fourni par toute JVM
        }
    }
}

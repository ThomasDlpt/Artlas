package backend.api;

import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import backend.administration.SessionsAdmin;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Configuration web :
 * - les id DataTourisme sont des URL (https://data.datatourisme.fr/...). Le front les encode dans le chemin
 *   (/api/lieux/https%3A%2F%2F...), mais Tomcat refuse par défaut les %2F (400).
 *   PASSTHROUGH les laisse passer tels quels : Spring découpe le chemin, puis décode la variable {id} ;
 * - /api/admin/** (sauf /connexion) refuse toute requête sans jeton d'administrateur valide (401).
 */
@Configuration
public class ConfigurationWeb implements WebMvcConfigurer {
    private static final String BEARER = "Bearer ";

    private final SessionsAdmin sessions;

    public ConfigurationWeb(SessionsAdmin sessions) {
        this.sessions = sessions;
    }

    @Bean
    public WebServerFactoryCustomizer<TomcatServletWebServerFactory> autoriserSlashEncode() {
        return factory -> factory.addConnectorCustomizers(
                connecteur -> connecteur.setEncodedSolidusHandling("passthrough"));
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        HandlerInterceptor jetonAdmin = new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest requete, HttpServletResponse reponse, Object handler)
                    throws Exception {
                if (sessions.verifier(jeton(requete.getHeader("Authorization")))) {
                    return true;
                }
                reponse.sendError(HttpServletResponse.SC_UNAUTHORIZED, "session d'administration absente ou expirée");
                return false;
            }
        };
        registry.addInterceptor(jetonAdmin).addPathPatterns("/api/admin/**").excludePathPatterns("/api/admin/connexion");
    }

    /** Jeton de l'en-tête « Authorization: Bearer <jeton> », null s'il manque. */
    static String jeton(String entete) {
        return entete != null && entete.startsWith(BEARER) ? entete.substring(BEARER.length()).trim() : null;
    }
}

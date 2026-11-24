package backend.api;

import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Les id DataTourisme sont des URL (https://data.datatourisme.fr/...). Le front les encode dans le chemin
 * (/api/lieux/https%3A%2F%2F...), mais Tomcat refuse par défaut les %2F (400).
 * PASSTHROUGH les laisse passer tels quels : Spring découpe le chemin, puis décode la variable {id}.
 */
@Configuration
public class ConfigurationWeb {

    @Bean
    public WebServerFactoryCustomizer<TomcatServletWebServerFactory> autoriserSlashEncode() {
        return factory -> factory.addConnectorCustomizers(
                connecteur -> connecteur.setEncodedSolidusHandling("passthrough"));
    }
}

package fr.mehdi.chessalizer.infrastructure.config;

import fr.mehdi.chessalizer.domain.port.OpeningBook;
import fr.mehdi.chessalizer.domain.service.DeviationFinder;
import fr.mehdi.chessalizer.domain.service.OpeningClassifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Déclare les services du domaine comme beans Spring.
 * <p>
 * Le domaine ne connaît pas Spring (aucune annotation) : c'est cette configuration, côté
 * infrastructure, qui les crée et leur fournit leurs ports.
 */
@Configuration
public class DomainServicesConfiguration {

    @Bean
    public OpeningClassifier openingClassifier(OpeningBook book) {
        return new OpeningClassifier(book);
    }

    @Bean
    public DeviationFinder deviationFinder(OpeningBook book) {
        return new DeviationFinder(book);
    }
}

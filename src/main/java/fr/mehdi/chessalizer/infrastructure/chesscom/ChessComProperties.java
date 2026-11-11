package fr.mehdi.chessalizer.infrastructure.chesscom;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Configuration de l'API publique Chess.com (préfixe "chessalizer.chesscom").
 *
 * @param baseUrl        racine de l'API publique
 * @param userAgent      identifiant envoyé à Chess.com (jamais d'e-mail personnel)
 * @param maxAttempts    tentatives en cas de limitation (HTTP 429) ou d'erreur serveur
 * @param retryDelayMs   attente avant la 2e tentative, doublée ensuite
 * @param timeoutSeconds délai maximal d'une requête
 */
@ConfigurationProperties("chessalizer.chesscom")
public record ChessComProperties(
        @DefaultValue("https://api.chess.com/pub") String baseUrl,
        @DefaultValue("chessalizer") String userAgent,
        @DefaultValue("3") int maxAttempts,
        @DefaultValue("2000") long retryDelayMs,
        @DefaultValue("30") int timeoutSeconds) {

    public ChessComProperties {
        if (baseUrl == null || baseUrl.isBlank()) throw new IllegalArgumentException("baseUrl must not be blank");
        if (userAgent == null || userAgent.isBlank()) throw new IllegalArgumentException("userAgent must not be blank");
        if (maxAttempts < 1) throw new IllegalArgumentException("maxAttempts must be >= 1, got " + maxAttempts);
        if (retryDelayMs < 0) throw new IllegalArgumentException("retryDelayMs must be >= 0, got " + retryDelayMs);
        if (timeoutSeconds < 1) throw new IllegalArgumentException("timeoutSeconds must be >= 1, got " + timeoutSeconds);
        baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }
}

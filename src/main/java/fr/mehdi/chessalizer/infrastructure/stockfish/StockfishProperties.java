package fr.mehdi.chessalizer.infrastructure.stockfish;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Configuration du moteur (préfixe "chessalizer.stockfish").
 *
 * @param path    chemin de l'exécutable Stockfish
 * @param depth   profondeur d'analyse par position
 * @param threads nombre de threads du moteur
 * @param hashMb  taille de la table de hachage en Mo
 */
@ConfigurationProperties("chessalizer.stockfish")
public record StockfishProperties(
        @DefaultValue("stockfish") String path,
        @DefaultValue("16") int depth,
        @DefaultValue("2") int threads,
        @DefaultValue("128") int hashMb) {

    public StockfishProperties {
        if (path == null || path.isBlank()) throw new IllegalArgumentException("path must not be blank");
        if (depth < 1) throw new IllegalArgumentException("depth must be >= 1, got " + depth);
        if (threads < 1) throw new IllegalArgumentException("threads must be >= 1, got " + threads);
        if (hashMb < 1) throw new IllegalArgumentException("hashMb must be >= 1, got " + hashMb);
    }
}

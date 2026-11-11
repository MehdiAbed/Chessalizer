package fr.mehdi.chessalizer.infrastructure.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Configuration du stockage des parties (préfixe "chessalizer.games").
 *
 * @param dir dossier racine : un sous-dossier par joueur, un fichier PGN par mois
 */
@ConfigurationProperties("chessalizer.games")
public record GameStorageProperties(@DefaultValue("data/games") String dir) {

    public GameStorageProperties {
        if (dir == null || dir.isBlank()) throw new IllegalArgumentException("dir must not be blank");
    }
}

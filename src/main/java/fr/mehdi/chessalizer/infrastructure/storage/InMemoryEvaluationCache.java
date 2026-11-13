package fr.mehdi.chessalizer.infrastructure.storage;

import fr.mehdi.chessalizer.domain.port.EvaluationCache;

import java.util.Map;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.concurrent.ConcurrentHashMap;

/** Cache d'évaluations en mémoire seulement, perdu au redémarrage (utile pour les tests). */
public class InMemoryEvaluationCache implements EvaluationCache {

    private final Map<String, Integer> values = new ConcurrentHashMap<>();

    @Override
    public OptionalInt get(String positionKey) {
        Integer v = values.get(Objects.requireNonNull(positionKey, "positionKey"));
        return v == null ? OptionalInt.empty() : OptionalInt.of(v);
    }

    @Override
    public void put(String positionKey, int centipawns) {
        values.put(Objects.requireNonNull(positionKey, "positionKey"), centipawns);
    }
}

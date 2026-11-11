package fr.mehdi.chessalizer.domain.port;

import java.util.Map;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.concurrent.ConcurrentHashMap;

/** Évaluations de positions déjà calculées (centipions, point de vue du camp au trait). */
public interface EvaluationCache {

    OptionalInt get(String positionKey);

    void put(String positionKey, int centipawns);

    /** Cache en mémoire seulement, perdu au redémarrage. */
    static EvaluationCache inMemory() {
        Map<String, Integer> map = new ConcurrentHashMap<>();
        return new EvaluationCache() {
            @Override
            public OptionalInt get(String positionKey) {
                Integer v = map.get(Objects.requireNonNull(positionKey, "positionKey"));
                return v == null ? OptionalInt.empty() : OptionalInt.of(v);
            }

            @Override
            public void put(String positionKey, int centipawns) {
                map.put(Objects.requireNonNull(positionKey, "positionKey"), centipawns);
            }
        };
    }
}

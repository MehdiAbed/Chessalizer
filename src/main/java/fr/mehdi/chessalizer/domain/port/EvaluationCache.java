package fr.mehdi.chessalizer.domain.port;

import java.util.OptionalInt;

/** Évaluations de positions déjà calculées (centipions, point de vue du camp au trait). */
public interface EvaluationCache {

    OptionalInt get(String positionKey);

    void put(String positionKey, int centipawns);
}

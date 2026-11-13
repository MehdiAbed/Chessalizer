package fr.mehdi.chessalizer.domain.model;

/** Comment la partie s'est terminée. */
public enum Termination {
    CHECKMATE,
    RESIGNATION,
    TIMEOUT,
    ABANDONED,
    AGREEMENT,
    REPETITION,
    STALEMATE,
    INSUFFICIENT_MATERIAL,
    TIMEOUT_VS_INSUFFICIENT_MATERIAL,
    FIFTY_MOVES,
    OTHER
}

package fr.mehdi.chessalizer.domain.model;

public enum GamePhase {
    OPENING,
    MIDDLEGAME,
    ENDGAME;

    public static GamePhase of(int ply) {
        if(ply < 1 ) throw new IllegalArgumentException("ply must be >= 1, got " + ply);
        if (ply <= 20) return OPENING;
        if (ply <= 60) return MIDDLEGAME;
        return ENDGAME;
    }
}

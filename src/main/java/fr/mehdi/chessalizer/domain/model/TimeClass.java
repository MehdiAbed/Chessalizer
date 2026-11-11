package fr.mehdi.chessalizer.domain.model;

/**
 * Cadence d'une partie, selon les règles de Chess.com :
 * durée estimée = temps de base + 40 × incrément ; bullet &lt; 3 min, blitz &lt; 10 min, rapide au-delà.
 * Les parties « daily » (un coup par jour) ont un TimeControl de la forme "1/86400".
 */
public enum TimeClass {
    BULLET,
    BLITZ,
    RAPID,
    DAILY,
    UNKNOWN;

    static final int BULLET_LIMIT_SECONDS = 180;
    static final int BLITZ_LIMIT_SECONDS = 600;
    static final int ESTIMATED_MOVES = 40;

    /** @param timeControl en-tête PGN TimeControl, ex. "180", "180+2", "1/86400" */
    public static TimeClass fromTimeControl(String timeControl) {
        if (timeControl == null || timeControl.isBlank()) return UNKNOWN;
        String tc = timeControl.trim();
        if (tc.contains("/")) return DAILY;
        try {
            String[] parts = tc.split("\\+", -1);
            if (parts.length > 2) return UNKNOWN;
            long base = Long.parseLong(parts[0]);
            long increment = parts.length == 2 ? Long.parseLong(parts[1]) : 0;
            if (base < 0 || increment < 0) return UNKNOWN;
            long estimated = base + ESTIMATED_MOVES * increment;
            if (estimated < BULLET_LIMIT_SECONDS) return BULLET;
            if (estimated < BLITZ_LIMIT_SECONDS) return BLITZ;
            return RAPID;
        } catch (NumberFormatException e) {
            return UNKNOWN;
        }
    }
}

package fr.mehdi.chessalizer.android;

import fr.mehdi.chessalizer.application.GameAnalyzer;
import fr.mehdi.chessalizer.application.GameLibrary;
import fr.mehdi.chessalizer.application.RecentGames;
import fr.mehdi.chessalizer.domain.model.Username;
import fr.mehdi.chessalizer.domain.port.ChessEngine;
import fr.mehdi.chessalizer.domain.port.GameSource;
import fr.mehdi.chessalizer.domain.port.GameStore;
import fr.mehdi.chessalizer.domain.service.OpeningClassifier;
import fr.mehdi.chessalizer.domain.service.PgnParser;
import fr.mehdi.chessalizer.infrastructure.openings.LichessOpeningBook;

import org.json.JSONException;
import org.json.JSONObject;

import java.time.YearMonth;
import java.util.Collections;
import java.util.OptionalInt;
import java.util.SortedSet;
import java.util.TreeSet;

/**
 * Assemblage de l'appli (l'équivalent de la config Spring du serveur) : les mêmes cas d'usage
 * ({@link RecentGames}, {@link GameAnalyzer}) branchés sur les adaptateurs Android.
 * Aucune partie n'est stockée : seule l'analyse express existe dans l'appli.
 */
final class ExpressService {

    /** Profondeur Stockfish : un peu moins que le serveur (16), les téléphones sont plus lents. */
    static final int DEPTH = 14;
    static final int THREADS = 2;
    static final int HASH_MB = 64;

    /** Rappel de progression : positions analysées sur le total prévu. */
    interface Progress {
        void update(int done, int total);
    }

    private final RecentGames recent;
    private final GameAnalyzer analyzer;
    private final ProgressEngine engine;

    ExpressService(ChessEngine stockfish, GameSource source) {
        LichessOpeningBook book = new LichessOpeningBook();
        this.engine = new ProgressEngine(stockfish);
        this.recent = new RecentGames(source, new GameLibrary(source, NO_STORE, new OpeningClassifier(book)));
        this.analyzer = new GameAnalyzer(engine, book);
    }

    /** {"username": "...", "count": 3} → tableau JSON des parties, de la plus récente à la plus ancienne. */
    String recent(String request) throws JSONException {
        JSONObject o = new JSONObject(request);
        return ExpressJson.games(recent.latest(Username.of(o.getString("username").trim()), o.optInt("count", 3))).toString();
    }

    String analyse(String pgn, Progress progress) throws JSONException {
        // une recherche par position : départ + une par demi-coup (moins si mat ou pat)
        int total = PgnParser.extractSanMoves(pgn).size() + 1;
        engine.track(done -> progress.update(Math.min(done, total), total));
        try {
            return ExpressJson.analysis(analyzer.analyze(pgn), pgn).toString();
        } finally {
            engine.track(null);
        }
    }

    /** RecentGames lit directement chez Chess.com : le stockage n'est jamais utilisé. */
    private static final GameStore NO_STORE = new GameStore() {
        @Override
        public SortedSet<YearMonth> months(Username player) {
            return Collections.unmodifiableSortedSet(new TreeSet<>());
        }

        @Override
        public void save(Username player, YearMonth month, String pgn) {
            throw new UnsupportedOperationException("pas de stockage dans l'appli");
        }

        @Override
        public String read(Username player, YearMonth month) {
            return "";
        }

        @Override
        public OptionalInt importLimit(Username player) {
            return OptionalInt.empty();
        }

        @Override
        public void saveImportLimit(Username player, Integer limit) {
            throw new UnsupportedOperationException("pas de stockage dans l'appli");
        }
    };
}

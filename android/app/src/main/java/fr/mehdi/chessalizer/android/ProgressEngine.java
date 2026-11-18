package fr.mehdi.chessalizer.android;

import fr.mehdi.chessalizer.domain.model.EngineResult;
import fr.mehdi.chessalizer.domain.model.EngineScore;
import fr.mehdi.chessalizer.domain.port.ChessEngine;

import java.util.function.IntConsumer;

/** Décorateur du moteur qui compte les positions analysées, pour afficher la progression. */
final class ProgressEngine implements ChessEngine {

    private final ChessEngine delegate;
    private volatile IntConsumer listener;
    private int count;

    ProgressEngine(ChessEngine delegate) {
        this.delegate = delegate;
    }

    /** Remet le compteur à zéro ; {@code listener} reçoit le nombre de positions analysées (null = rien). */
    synchronized void track(IntConsumer listener) {
        this.listener = listener;
        this.count = 0;
    }

    @Override
    public EngineScore evaluate(String fen) {
        return analyse(fen).score();
    }

    @Override
    public EngineResult analyse(String fen) {
        EngineResult result = delegate.analyse(fen);
        IntConsumer l;
        int done;
        synchronized (this) {
            done = ++count;
            l = listener;
        }
        if (l != null) l.accept(done);
        return result;
    }
}

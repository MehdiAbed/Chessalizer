package fr.mehdi.chessalizer.web;

import fr.mehdi.chessalizer.domain.model.Color;
import fr.mehdi.chessalizer.domain.model.CriticalSequence;
import fr.mehdi.chessalizer.domain.model.MoveClassification;
import fr.mehdi.chessalizer.domain.model.WinProbability;

import java.util.List;

/**
 * Une séquence critique au format JSON, avec tout ce qu'il faut pour la rejouer sur l'échiquier.
 * Les évaluations sont du point de vue du camp qui joue chaque coup.
 */
public record CriticalSequenceResponse(Color color, String startFen, String fromMove, String toMove, int cpStart,
                                       int cpEnd, double winBefore, double winAfter, int playerMoves,
                                       String errorSan, MoveClassification errorClassification,
                                       List<StepResponse> steps) {

    public record StepResponse(int ply, String moveNumber, Color color, boolean mine, String san, String uci,
                               String fen, int cpBefore, int cpAfter, MoveClassification classification,
                               String bestSan, String bestUci) {
    }

    static CriticalSequenceResponse from(CriticalSequence s) {
        List<StepResponse> steps = s.steps().stream().map(step -> {
            var p = step.ply();
            return new StepResponse(p.ply(), p.moveNumber(), p.color(), p.color() == s.color(), p.san(), p.uci(),
                    p.fenBefore(), p.cpBefore(), p.cpAfter(), p.classification(), step.bestSan(), step.bestUci());
        }).toList();
        return new CriticalSequenceResponse(s.color(), s.startFen(), s.first().moveNumber(), s.error().moveNumber(),
                s.cpStart(), s.cpEnd(), round(WinProbability.of(s.cpStart())), round(WinProbability.of(s.cpEnd())),
                s.playerMoves(), s.error().san(), s.error().classification(), steps);
    }

    private static double round(double value) {
        return Math.round(value * 10) / 10.0;
    }
}

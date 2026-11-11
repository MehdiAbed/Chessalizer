package fr.mehdi.chessalizer.domain.service;

import fr.mehdi.chessalizer.domain.model.Color;
import fr.mehdi.chessalizer.domain.model.GameFacts;
import fr.mehdi.chessalizer.domain.model.GameOutcome;
import fr.mehdi.chessalizer.domain.model.Termination;
import fr.mehdi.chessalizer.domain.model.TimeClass;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameClustererTest {

    /**
     * Deux populations très différentes :
     * - bullet en semaine à 23 h, courtes, en fin de session après des défaites, perdues 7 fois sur 10 ;
     * - rapide le dimanche à 10 h, longues, en début de session, gagnées 7 fois sur 10.
     */
    static List<GameFacts> twoPopulations(int each, long seed) {
        Random r = new Random(seed);
        List<GameFacts> games = new ArrayList<>();
        for (int i = 0; i < each; i++) {
            games.add(new GameFacts(LocalDateTime.of(2024, 1, 2, 23, r.nextInt(60)), Color.WHITE,
                    r.nextDouble() < 0.7 ? GameOutcome.LOSS : GameOutcome.WIN, TimeClass.BULLET, 60, 1500, 1500,
                    Termination.TIMEOUT, 30 + r.nextInt(10), "F", 2, 0.05, 6 + r.nextInt(3), GameOutcome.LOSS, 3));
            games.add(new GameFacts(LocalDateTime.of(2024, 1, 7, 10, r.nextInt(60)), Color.BLACK,
                    r.nextDouble() < 0.7 ? GameOutcome.WIN : GameOutcome.LOSS, TimeClass.RAPID, 900, 1500, 1500,
                    Termination.RESIGNATION, 110 + r.nextInt(20), "F", 12, 0.6, 1, null, 0));
        }
        return games;
    }

    @Test
    void tooFewGamesGiveNoClustering() {
        assertEquals(GameClusterer.Clustering.NONE, GameClusterer.cluster(twoPopulations(49, 1), 42));
        assertEquals(0, GameClusterer.Clustering.NONE.k());
    }

    @Test
    void separatesTheTwoPopulationsAndRevealsTheWeakOne() {
        var c = GameClusterer.cluster(twoPopulations(150, 1), 42);
        assertTrue(c.k() >= GameClusterer.MIN_K && c.k() <= GameClusterer.MAX_K);
        assertTrue(c.silhouette() > 0.3, "populations bien séparées : " + c.silhouette());
        assertEquals(300, c.clusters().stream().mapToInt(GameClusterer.Cluster::games).sum());

        // aucun groupe ne mélange les deux populations : chaque groupe est soit « bullet du soir », soit « rapide du dimanche »
        for (var cluster : c.clusters()) {
            var weekend = cluster.features().stream().filter(f -> f.feature() == GameClusterer.Feature.WEEKEND).findFirst().orElseThrow();
            assertTrue(weekend.clusterValue() < 0.01 || weekend.clusterValue() > 0.99, "groupe pur : " + weekend.clusterValue());
        }
        // le groupe du soir en bullet a un mauvais score, sans que le résultat ait servi au regroupement
        var evening = c.clusters().stream()
                .filter(cl -> cl.features().stream().anyMatch(f -> f.feature() == GameClusterer.Feature.WEEKEND && f.clusterValue() < 0.01))
                .findFirst().orElseThrow();
        assertTrue(evening.bucket().score().score() < 0.45);
        assertTrue(Math.abs(evening.meanHour() - 23) < 0.6, "heure moyenne ≈ 23 h : " + evening.meanHour());
        assertTrue(evening.hourConcentration() > 0.95);
    }

    @Test
    void clustersAreNumberedBySizeAndFeaturesSortedByDistinctiveness() {
        var c = GameClusterer.cluster(twoPopulations(150, 2), 42);
        for (int i = 0; i < c.clusters().size(); i++) {
            assertEquals(i + 1, c.clusters().get(i).id());
            if (i > 0) assertTrue(c.clusters().get(i - 1).games() >= c.clusters().get(i).games());
            var f = c.clusters().get(i).features();
            assertEquals(GameClusterer.Feature.values().length, f.size());
            for (int j = 1; j < f.size(); j++) assertTrue(Math.abs(f.get(j - 1).z()) >= Math.abs(f.get(j).z()));
        }
    }

    @Test
    void outcomeIsNotUsedForGrouping() {
        List<GameFacts> games = twoPopulations(120, 3);
        List<GameFacts> flipped = games.stream().map(g -> new GameFacts(g.start(), g.color(),
                g.outcome() == GameOutcome.WIN ? GameOutcome.LOSS : GameOutcome.WIN, g.timeClass(), g.baseSeconds(),
                g.playerElo(), g.opponentElo(), g.termination(), g.plies(), g.family(), g.bookPlies(),
                g.clockLeftRatio(), g.sessionIndex(), g.previousInSession(), g.lossStreakBefore())).toList();
        var a = GameClusterer.cluster(games, 42);
        var b = GameClusterer.cluster(flipped, 42);
        assertEquals(a.k(), b.k());
        assertEquals(a.clusters().stream().map(GameClusterer.Cluster::games).toList(),
                b.clusters().stream().map(GameClusterer.Cluster::games).toList());
    }

    @Test
    void missingValuesAreFilled() {
        List<GameFacts> games = new ArrayList<>();
        for (GameFacts g : twoPopulations(60, 4)) {
            games.add(new GameFacts(g.start(), g.color(), g.outcome(), TimeClass.UNKNOWN, null, null, null,
                    g.termination(), g.plies(), g.family(), g.bookPlies(), null, g.sessionIndex(),
                    g.previousInSession(), g.lossStreakBefore()));
        }
        var c = GameClusterer.cluster(games, 42);
        assertTrue(c.k() > 0);
        assertTrue(c.clusters().stream().allMatch(cl -> cl.bucket().residual() == null), "pas d'Elo, pas d'écart");
    }

    @Test
    void baseMinutes() {
        var g = twoPopulations(1, 5).getFirst();
        assertEquals(1.0, GameClusterer.baseMinutes(g));
        var daily = new GameFacts(g.start(), g.color(), g.outcome(), TimeClass.DAILY, null, 1, 1, g.termination(),
                1, "F", 0, null, 1, null, 0);
        assertEquals(1440.0, GameClusterer.baseMinutes(daily));
    }
}

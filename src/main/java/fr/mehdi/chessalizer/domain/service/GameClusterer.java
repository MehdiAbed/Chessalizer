package fr.mehdi.chessalizer.domain.service;

import fr.mehdi.chessalizer.domain.model.GameFacts;
import fr.mehdi.chessalizer.domain.model.ScoreCard;
import fr.mehdi.chessalizer.domain.model.StatBucket;
import fr.mehdi.chessalizer.domain.model.TimeClass;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Classification non supervisée des parties en « types de parties » (k-means).
 * <p>
 * Les parties sont décrites par des caractéristiques <b>connues avant ou pendant la partie</b> (heure,
 * week-end, cadence, longueur, rang dans la session, écart d'Elo, couleur, théorie jouée, temps restant,
 * défaites juste avant) — <b>jamais par le résultat</b>. On regarde ensuite le score de chaque groupe :
 * un groupe où le joueur perd nettement plus que prévu est une vraie découverte, pas un artefact.
 */
public final class GameClusterer {

    /** En dessous, trop peu de parties pour des groupes fiables. */
    public static final int MIN_GAMES = 100;
    static final int MIN_K = 3;
    static final int MAX_K = 6;
    static final int SILHOUETTE_SAMPLE = 1500;

    /** Caractéristiques utilisées (l'heure est traitée à part, car circulaire : 23 h est proche de 0 h). */
    public enum Feature { WEEKEND, BASE_TIME, LENGTH, SESSION, ELO_GAP, COLOR, BOOK, CLOCK_LEFT, LOSS_STREAK }

    /**
     * @param clusterValue moyenne dans le groupe, en unités naturelles (minutes, demi-coups, points d'Elo…)
     * @param globalValue  moyenne sur toutes les parties
     * @param z            écart en nombre d'écarts-types : |z| ≥ 0,5 = trait distinctif du groupe
     */
    public record FeatureValue(Feature feature, double clusterValue, double globalValue, double z) {
    }

    /**
     * @param meanHour          heure moyenne (moyenne circulaire, 0 à 24)
     * @param hourConcentration 0 = parties étalées sur la journée, 1 = toutes à la même heure
     * @param features          caractéristiques, de la plus distinctive à la moins distinctive
     * @param bucket            bilan du groupe (score, écart à l'Elo, t)
     */
    public record Cluster(int id, double meanHour, double hourConcentration, List<FeatureValue> features,
                          StatBucket bucket) {
        public Cluster {
            features = List.copyOf(features);
        }

        public int games() {
            return bucket.games();
        }
    }

    /** @param silhouette qualité de la séparation (−1 à 1) */
    public record Clustering(int k, double silhouette, List<Cluster> clusters) {
        public Clustering {
            clusters = List.copyOf(clusters);
        }

        public static final Clustering NONE = new Clustering(0, 0, List.of());
    }

    private GameClusterer() {
    }

    public static Clustering cluster(List<GameFacts> games, long seed) {
        Objects.requireNonNull(games, "games");
        if (games.size() < MIN_GAMES) return Clustering.NONE;

        double[][] raw = new double[games.size()][];
        for (int i = 0; i < games.size(); i++) raw[i] = rawFeatures(games.get(i));
        fillMissingWithMean(raw);
        double[] mean = mean(raw);
        double[] sd = sd(raw, mean);
        double[] log = logStats(raw);

        double[][] points = new double[games.size()][];
        for (int i = 0; i < games.size(); i++) points[i] = standardized(raw[i], mean, sd, log, games.get(i).hour());

        KMeans.Result best = null;
        double bestSilhouette = -2;
        for (int k = MIN_K; k <= MAX_K; k++) {
            KMeans.Result result = KMeans.fit(points, k, seed, 100, 5);
            double s = KMeans.silhouette(points, result.assignment(), k, SILHOUETTE_SAMPLE, seed);
            if (s > bestSilhouette) {
                bestSilhouette = s;
                best = result;
            }
        }

        List<Cluster> clusters = new ArrayList<>();
        Feature[] features = Feature.values();
        for (int c = 0; c < best.k(); c++) {
            BucketAccumulator bucket = new BucketAccumulator("CLUSTER_" + c);
            double[] sum = new double[features.length];
            double sin = 0, cos = 0;
            int count = 0;
            for (int i = 0; i < games.size(); i++) {
                if (best.assignment()[i] != c) continue;
                bucket.add(games.get(i));
                for (int f = 0; f < features.length; f++) sum[f] += raw[i][f];
                double angle = 2 * Math.PI * games.get(i).hour() / 24;
                sin += Math.sin(angle);
                cos += Math.cos(angle);
                count++;
            }
            if (count == 0) continue;
            List<FeatureValue> values = new ArrayList<>();
            for (int f = 0; f < features.length; f++) {
                double clusterMean = sum[f] / count;
                double z = sd[f] == 0 ? 0 : (clusterMean - mean[f]) / sd[f];
                values.add(new FeatureValue(features[f], clusterMean, mean[f], z));
            }
            values.sort(Comparator.comparingDouble((FeatureValue v) -> -Math.abs(v.z())));
            double meanHour = (Math.toDegrees(Math.atan2(sin, cos)) + 360) % 360 / 15;
            double concentration = Math.hypot(sin, cos) / count;
            clusters.add(new Cluster(0, meanHour, concentration, values, bucket.build()));
        }
        clusters.sort(Comparator.comparingInt((Cluster cl) -> -cl.games()));
        List<Cluster> numbered = new ArrayList<>();
        for (int i = 0; i < clusters.size(); i++) {
            Cluster cl = clusters.get(i);
            numbered.add(new Cluster(i + 1, cl.meanHour(), cl.hourConcentration(), cl.features(), cl.bucket()));
        }
        return new Clustering(best.k(), bestSilhouette, numbered);
    }

    /** Valeurs naturelles, dans l'ordre de {@link Feature} ; NaN si inconnue. */
    static double[] rawFeatures(GameFacts g) {
        return new double[]{
                GameStatistics.isWeekend(g.dayOfWeek()) ? 1 : 0,
                baseMinutes(g),
                g.plies(),
                Math.min(g.sessionIndex(), 10),
                g.eloGap() == null ? Double.NaN : Math.clamp(g.eloGap(), -400, 400),
                g.color() == fr.mehdi.chessalizer.domain.model.Color.WHITE ? 1 : 0,
                g.bookPlies(),
                g.clockLeftRatio() == null ? Double.NaN : Math.clamp(g.clockLeftRatio(), 0, 1),
                Math.min(g.lossStreakBefore(), 5)
        };
    }

    /** Temps de base en minutes (les parties « daily » comptent pour une journée). */
    static double baseMinutes(GameFacts g) {
        if (g.baseSeconds() != null) return g.baseSeconds() / 60.0;
        return switch (g.timeClass()) {
            case BULLET -> 1;
            case BLITZ -> 3;
            case RAPID -> 10;
            case DAILY -> 1440;
            case UNKNOWN -> Double.NaN;
        };
    }

    /**
     * Vecteur centré-réduit utilisé par le k-means : l'heure devient deux coordonnées (sin, cos) pour
     * que 23 h et 0 h soient proches, et le temps de base passe en logarithme (1, 3, 10 min, 1 jour).
     */
    private static double[] standardized(double[] raw, double[] mean, double[] sd, double[] log, int hour) {
        double[] point = new double[raw.length + 2];
        for (int f = 0; f < raw.length; f++) {
            double value = raw[f];
            double m = mean[f], s = sd[f];
            if (f == Feature.BASE_TIME.ordinal()) {
                value = Math.log(value);
                m = log[0];
                s = log[1];
            }
            point[f] = s == 0 ? 0 : (value - m) / s;
        }
        double angle = 2 * Math.PI * hour / 24;
        point[raw.length] = Math.sin(angle);
        point[raw.length + 1] = Math.cos(angle);
        return point;
    }

    private static void fillMissingWithMean(double[][] raw) {
        int dims = raw[0].length;
        for (int f = 0; f < dims; f++) {
            double sum = 0;
            int n = 0;
            for (double[] row : raw) if (!Double.isNaN(row[f])) { sum += row[f]; n++; }
            double fill = n == 0 ? 0 : sum / n;
            for (double[] row : raw) if (Double.isNaN(row[f])) row[f] = fill;
        }
    }

    /** Moyenne et écart-type du logarithme du temps de base. */
    private static double[] logStats(double[][] raw) {
        double sum = 0, sumSquares = 0;
        for (double[] row : raw) {
            double v = Math.log(row[Feature.BASE_TIME.ordinal()]);
            sum += v;
            sumSquares += v * v;
        }
        double logMean = sum / raw.length;
        return new double[]{logMean, Math.sqrt(Math.max(sumSquares / raw.length - logMean * logMean, 0))};
    }

    private static double[] mean(double[][] raw) {
        double[] mean = new double[raw[0].length];
        for (double[] row : raw) for (int f = 0; f < row.length; f++) mean[f] += row[f];
        for (int f = 0; f < mean.length; f++) mean[f] /= raw.length;
        return mean;
    }

    private static double[] sd(double[][] raw, double[] mean) {
        double[] sd = new double[mean.length];
        for (double[] row : raw) for (int f = 0; f < row.length; f++) sd[f] += (row[f] - mean[f]) * (row[f] - mean[f]);
        for (int f = 0; f < sd.length; f++) sd[f] = Math.sqrt(sd[f] / raw.length);
        return sd;
    }
}

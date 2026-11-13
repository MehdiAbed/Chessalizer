package fr.mehdi.chessalizer.domain.service;

import java.util.Arrays;
import java.util.Objects;
import java.util.Random;

/**
 * Algorithme des k-moyennes (k-means) : regroupe des points en k groupes, chaque point allant au
 * centre le plus proche. Initialisation k-means++ et plusieurs essais pour éviter les mauvais départs ;
 * la graine rend le résultat reproductible.
 */
public final class KMeans {

    private KMeans() {
    }

    /**
     * @param assignment groupe (0 à k−1) de chaque point
     * @param centroids  centre de chaque groupe
     * @param inertia    somme des distances au carré de chaque point à son centre (plus petit = groupes plus serrés)
     */
    public record Result(int k, int[] assignment, double[][] centroids, double inertia) {
    }

    public static Result fit(double[][] points, int k, long seed, int maxIterations, int restarts) {
        Objects.requireNonNull(points, "points");
        if (k < 1) throw new IllegalArgumentException("k must be >= 1, got " + k);
        if (points.length < k) throw new IllegalArgumentException("need at least k points");
        if (restarts < 1 || maxIterations < 1) throw new IllegalArgumentException("restarts and iterations must be >= 1");
        Random random = new Random(seed);
        Result best = null;
        for (int r = 0; r < restarts; r++) {
            Result result = lloyd(points, initialCentroids(points, k, random), maxIterations);
            if (best == null || result.inertia() < best.inertia()) best = result;
        }
        return best;
    }

    /** k-means++ : chaque nouveau centre est tiré avec une probabilité proportionnelle à la distance² au plus proche. */
    static double[][] initialCentroids(double[][] points, int k, Random random) {
        double[][] centroids = new double[k][];
        centroids[0] = points[random.nextInt(points.length)].clone();
        double[] distances = new double[points.length];
        for (int c = 1; c < k; c++) {
            double total = 0;
            for (int i = 0; i < points.length; i++) {
                double d = Double.MAX_VALUE;
                for (int j = 0; j < c; j++) d = Math.min(d, distance2(points[i], centroids[j]));
                distances[i] = d;
                total += d;
            }
            if (total == 0) {                                // tous les points identiques
                centroids[c] = points[random.nextInt(points.length)].clone();
                continue;
            }
            double target = random.nextDouble() * total;
            int chosen = points.length - 1;
            for (int i = 0; i < points.length; i++) {
                target -= distances[i];
                if (target <= 0) {
                    chosen = i;
                    break;
                }
            }
            centroids[c] = points[chosen].clone();
        }
        return centroids;
    }

    private static Result lloyd(double[][] points, double[][] centroids, int maxIterations) {
        int k = centroids.length;
        int dims = points[0].length;
        int[] assignment = new int[points.length];
        Arrays.fill(assignment, -1);
        for (int iteration = 0; iteration < maxIterations; iteration++) {
            boolean changed = false;
            for (int i = 0; i < points.length; i++) {
                int nearest = nearest(points[i], centroids);
                if (nearest != assignment[i]) {
                    assignment[i] = nearest;
                    changed = true;
                }
            }
            if (!changed) break;
            double[][] sums = new double[k][dims];
            int[] counts = new int[k];
            for (int i = 0; i < points.length; i++) {
                counts[assignment[i]]++;
                for (int d = 0; d < dims; d++) sums[assignment[i]][d] += points[i][d];
            }
            for (int c = 0; c < k; c++) {
                if (counts[c] == 0) continue;                // groupe vide : on garde l'ancien centre
                for (int d = 0; d < dims; d++) centroids[c][d] = sums[c][d] / counts[c];
            }
        }
        double inertia = 0;
        for (int i = 0; i < points.length; i++) inertia += distance2(points[i], centroids[assignment[i]]);
        return new Result(k, assignment, centroids, inertia);
    }

    static int nearest(double[] point, double[][] centroids) {
        int best = 0;
        double bestDistance = Double.MAX_VALUE;
        for (int c = 0; c < centroids.length; c++) {
            double d = distance2(point, centroids[c]);
            if (d < bestDistance) {
                bestDistance = d;
                best = c;
            }
        }
        return best;
    }

    static double distance2(double[] a, double[] b) {
        double sum = 0;
        for (int d = 0; d < a.length; d++) {
            double diff = a[d] - b[d];
            sum += diff * diff;
        }
        return sum;
    }

    /**
     * Indice de silhouette moyen (−1 à 1) : proche de 1 = groupes bien séparés, proche de 0 = groupes
     * qui se chevauchent. Calculé sur un échantillon d'au plus {@code sampleSize} points (coût en n²).
     */
    public static double silhouette(double[][] points, int[] assignment, int k, int sampleSize, long seed) {
        Objects.requireNonNull(points, "points");
        Objects.requireNonNull(assignment, "assignment");
        if (k < 2 || points.length < 2) return 0;
        int[] sample = sample(points.length, sampleSize, seed);
        double total = 0;
        int counted = 0;
        for (int i : sample) {
            double[] sumByCluster = new double[k];
            int[] countByCluster = new int[k];
            for (int j : sample) {
                if (i == j) continue;
                sumByCluster[assignment[j]] += Math.sqrt(distance2(points[i], points[j]));
                countByCluster[assignment[j]]++;
            }
            int own = assignment[i];
            if (countByCluster[own] == 0) continue;           // seul dans son groupe : silhouette 0 par convention
            double a = sumByCluster[own] / countByCluster[own];
            double b = Double.MAX_VALUE;
            for (int c = 0; c < k; c++) {
                if (c != own && countByCluster[c] > 0) b = Math.min(b, sumByCluster[c] / countByCluster[c]);
            }
            if (b == Double.MAX_VALUE) continue;
            total += (b - a) / Math.max(a, b);
            counted++;
        }
        return counted == 0 ? 0 : total / counted;
    }

    private static int[] sample(int n, int size, long seed) {
        int[] indices = new int[n];
        for (int i = 0; i < n; i++) indices[i] = i;
        if (n <= size) return indices;
        Random random = new Random(seed);
        for (int i = 0; i < size; i++) {                      // mélange partiel de Fisher-Yates
            int j = i + random.nextInt(n - i);
            int tmp = indices[i];
            indices[i] = indices[j];
            indices[j] = tmp;
        }
        return Arrays.copyOf(indices, size);
    }
}

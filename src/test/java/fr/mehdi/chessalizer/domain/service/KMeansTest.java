package fr.mehdi.chessalizer.domain.service;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KMeansTest {

    /** Trois nuages bien séparés autour de (0,0), (10,10) et (0,10). */
    static double[][] threeBlobs(int perBlob, long seed) {
        Random r = new Random(seed);
        double[][] centers = {{0, 0}, {10, 10}, {0, 10}};
        double[][] points = new double[perBlob * 3][];
        for (int i = 0; i < points.length; i++) {
            double[] c = centers[i % 3];
            points[i] = new double[]{c[0] + r.nextGaussian() * 0.5, c[1] + r.nextGaussian() * 0.5};
        }
        return points;
    }

    @Test
    void findsObviousGroups() {
        double[][] points = threeBlobs(50, 1);
        KMeans.Result result = KMeans.fit(points, 3, 7, 100, 3);
        // tous les points d'un même nuage sont dans le même groupe, et les trois groupes sont différents
        for (int i = 3; i < points.length; i++) assertEquals(result.assignment()[i % 3], result.assignment()[i]);
        assertNotEquals(result.assignment()[0], result.assignment()[1]);
        assertNotEquals(result.assignment()[1], result.assignment()[2]);
        assertNotEquals(result.assignment()[0], result.assignment()[2]);
        assertTrue(KMeans.silhouette(points, result.assignment(), 3, 1000, 1) > 0.8);
    }

    @Test
    void reproducibleWithTheSameSeed() {
        double[][] points = threeBlobs(40, 2);
        assertArrayEquals(KMeans.fit(points, 4, 99, 100, 2).assignment(), KMeans.fit(points, 4, 99, 100, 2).assignment());
    }

    @Test
    void moreGroupsNeverIncreaseInertia() {
        double[][] points = threeBlobs(40, 3);
        double previous = Double.MAX_VALUE;
        for (int k = 1; k <= 5; k++) {
            double inertia = KMeans.fit(points, k, 5, 100, 5).inertia();
            assertTrue(inertia <= previous + 1e-9, "k=" + k);
            previous = inertia;
        }
    }

    @Test
    void identicalPointsDoNotBreak() {
        double[][] points = new double[20][];
        Arrays.setAll(points, i -> new double[]{1, 1});
        KMeans.Result result = KMeans.fit(points, 3, 1, 10, 1);
        assertEquals(0.0, result.inertia(), 1e-12);
        assertEquals(0.0, KMeans.silhouette(points, result.assignment(), 3, 100, 1), 1e-12);
    }

    @Test
    void silhouetteEdgeCases() {
        double[][] points = threeBlobs(10, 4);
        int[] single = new int[points.length];
        assertEquals(0.0, KMeans.silhouette(points, single, 1, 100, 1));
        // un échantillon plus petit que le jeu donne une estimation proche
        KMeans.Result r = KMeans.fit(points, 3, 1, 100, 2);
        double full = KMeans.silhouette(points, r.assignment(), 3, 1000, 1);
        double sampled = KMeans.silhouette(points, r.assignment(), 3, 20, 1);
        assertEquals(full, sampled, 0.15);
    }

    @Test
    void distanceAndNearest() {
        assertEquals(25.0, KMeans.distance2(new double[]{0, 0}, new double[]{3, 4}));
        assertEquals(1, KMeans.nearest(new double[]{9, 9}, new double[][]{{0, 0}, {10, 10}}));
    }

    @Test
    void invalidArguments() {
        double[][] points = threeBlobs(2, 5);
        assertThrows(IllegalArgumentException.class, () -> KMeans.fit(points, 0, 1, 10, 1));
        assertThrows(IllegalArgumentException.class, () -> KMeans.fit(points, points.length + 1, 1, 10, 1));
        assertThrows(IllegalArgumentException.class, () -> KMeans.fit(points, 2, 1, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> KMeans.fit(points, 2, 1, 10, 0));
        assertThrows(NullPointerException.class, () -> KMeans.fit(null, 2, 1, 10, 1));
    }
}

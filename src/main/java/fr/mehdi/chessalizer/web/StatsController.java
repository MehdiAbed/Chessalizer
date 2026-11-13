package fr.mehdi.chessalizer.web;

import fr.mehdi.chessalizer.application.PlayerStatistics;
import fr.mehdi.chessalizer.domain.model.Insight;
import fr.mehdi.chessalizer.domain.model.StatBucket;
import fr.mehdi.chessalizer.domain.model.Termination;
import fr.mehdi.chessalizer.domain.model.TimeClass;
import fr.mehdi.chessalizer.domain.model.Username;
import fr.mehdi.chessalizer.domain.service.GameClusterer;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Statistiques générales : moments de jeu, sessions, tilt, écarts marquants, types de parties. */
@RestController
public class StatsController {

    private final PlayerStatistics statistics;

    public StatsController(PlayerStatistics statistics) {
        this.statistics = statistics;
    }

    @GetMapping("/api/players/{username}/stats")
    public StatsResponse stats(@PathVariable String username, @RequestParam(required = false) String timeClass) {
        TimeClass tc = timeClass == null || timeClass.isBlank() ? null
                : TimeClass.valueOf(timeClass.trim().toUpperCase(Locale.ROOT));
        var r = statistics.report(Username.of(username), tc);
        Map<String, List<BucketResponse>> dimensions = new LinkedHashMap<>();
        r.report().dimensions().forEach((k, v) -> dimensions.put(k, v.stream().map(BucketResponse::from).toList()));
        var c = r.clustering();
        return new StatsResponse(r.games(), r.timezone(), BucketResponse.from(r.report().overall()), dimensions,
                r.report().insights().stream().map(InsightResponse::from).toList(),
                r.report().winsBy(), r.report().lossesBy(),
                new ClusteringResponse(c.k(), round(c.silhouette(), 3),
                        c.clusters().stream().map(cl -> ClusterResponse.from(cl, r.games())).toList()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ProblemDetail badRequest(IllegalArgumentException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    static Double round(Double value, int decimals) {
        if (value == null) return null;
        double factor = Math.pow(10, decimals);
        return Math.round(value * factor) / factor;
    }

    public record StatsResponse(int games, String timezone, BucketResponse overall,
                                Map<String, List<BucketResponse>> dimensions, List<InsightResponse> insights,
                                Map<Termination, Integer> winsBy, Map<Termination, Integer> lossesBy,
                                ClusteringResponse clustering) {
    }

    /** {@code residual} : points de score au-dessus (+) ou en dessous (−) de ce que l'Elo laissait prévoir, sur 100. */
    public record BucketResponse(String key, int games, int wins, int draws, int losses, double score,
                                 Double expected, Double residual, Double tStat) {
        static BucketResponse from(StatBucket b) {
            var s = b.score();
            return new BucketResponse(b.key(), s.games(), s.wins(), s.draws(), s.losses(), round(s.score(), 4),
                    round(b.expected(), 4), b.residual() == null ? null : round(b.residual() * 100, 1),
                    round(b.tStat(), 2));
        }
    }

    public record InsightResponse(String dimension, boolean positive, BucketResponse bucket) {
        static InsightResponse from(Insight i) {
            return new InsightResponse(i.dimension(), i.positive(), BucketResponse.from(i.bucket()));
        }
    }

    public record ClusteringResponse(int k, double silhouette, List<ClusterResponse> clusters) {
    }

    public record FeatureResponse(GameClusterer.Feature feature, double clusterValue, double globalValue, double z) {
    }

    public record ClusterResponse(int id, int games, double share, double meanHour, double hourConcentration,
                                  BucketResponse bucket, List<FeatureResponse> features) {
        static ClusterResponse from(GameClusterer.Cluster c, int total) {
            return new ClusterResponse(c.id(), c.games(), round(total == 0 ? 0 : c.games() / (double) total, 3),
                    round(c.meanHour(), 2), round(c.hourConcentration(), 3), BucketResponse.from(c.bucket()),
                    c.features().stream().map(f -> new FeatureResponse(f.feature(), round(f.clusterValue(), 3),
                            round(f.globalValue(), 3), round(f.z(), 2))).toList());
        }
    }
}

package io.github.lowvisjacket.lateagain.logic.service;

import io.github.lowvisjacket.lateagain.data.repository.LocationRepository;
import io.github.lowvisjacket.lateagain.data.repository.VehiclePositionView;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Feeds the heatmap: samples the live vehicles every 10 seconds, and answers heatmap queries. */
@Slf4j
@Service
public class HotspotService {

    static final long LIVE_SECONDS = 60;
    static final int MAX_DAYS = 30;
    /** How long an answer is reused. The browser is told the same, but a browser can ignore it. */
    static final Duration CACHE_FOR = Duration.ofMinutes(1);

    private record Cached(Instant at, List<HotspotStore.Cell> cells) {}

    /** One entry per agency, kind and day count, so at most agencies x 2 x {@value #MAX_DAYS} entries. */
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    private final LocationRepository locationRepository;
    private final HotspotDetector detector;
    private final HotspotStore store;

    public HotspotService(LocationRepository locationRepository, HotspotDetector detector, HotspotStore store) {
        this.locationRepository = locationRepository;
        this.detector = detector;
        this.store = store;
    }

    /** Looks at the latest positions and records any stalls and bunching. Never throws. */
    @Scheduled(fixedDelay = 10_000, initialDelay = 15_000)
    public void sample() {
        try {
            Instant now = Instant.now();
            List<VehiclePositionView> live =
                    locationRepository.findLatestPerVehicle(now.getEpochSecond() - LIVE_SECONDS, null, null);
            store.add(detector.detect(live), now);
        } catch (Exception ex) {
            log.warn("Hotspot sampling failed", ex);
        }
    }

    /**
     * Heatmap cells for one kind over the last {@code days} days (1 to {@value #MAX_DAYS}).
     * Only cells in that agency's area. The database is asked at most once a minute per agency, kind and day count,
     * however many requests arrive.
     */
    public List<HotspotStore.Cell> heatmap(String feed, HotspotKind kind, int days) {
        int d = Math.max(1, Math.min(days, MAX_DAYS));
        Instant now = Instant.now();
        // compute() lets one caller run the query while the others for the same key wait for its answer
        return cache.compute(feed + ":" + kind + ":" + d, (key, old) ->
                old != null && old.at().plus(CACHE_FOR).isAfter(now)
                        ? old
                        : new Cached(now, store.sum(kind, now.minus(Duration.ofDays(d)), feed))).cells();
    }

    /** Drops hotspot hours older than the longest window the API serves. */
    @Scheduled(cron = "0 30 3 * * *")
    public void cleanup() {
        try {
            int n = store.deleteOlderThan(Instant.now().minus(Duration.ofDays(MAX_DAYS)));
            log.info("Hotspot cleanup removed {} rows", n);
        } catch (Exception ex) {
            log.warn("Hotspot cleanup failed", ex);
        }
    }
}

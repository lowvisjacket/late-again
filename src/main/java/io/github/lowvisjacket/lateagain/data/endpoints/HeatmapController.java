package io.github.lowvisjacket.lateagain.data.endpoints;

import io.github.lowvisjacket.lateagain.logic.service.HotspotKind;
import io.github.lowvisjacket.lateagain.logic.service.HotspotService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.util.List;
import java.util.Locale;

/** Heatmap data for the map. */
@RestController
@RequestMapping("/api/v1")
public class HeatmapController {

    private final HotspotService hotspotService;

    public HeatmapController(HotspotService hotspotService) {
        this.hotspotService = hotspotService;
    }

    /**
     * GET /api/v1/heatmap?kind=stall|bunch&days=7 : [[lat, lon, weight], ...], the shape Leaflet.heat takes.
     * stall weight = seconds vehicles sat still away from a stop; bunch weight = times two buses ran together.
     * days is 1 to 30 (default 7). Cached for a minute.
     */
    @GetMapping("/heatmap")
    public ResponseEntity<List<double[]>> heatmap(@RequestParam String kind,
                                                  @RequestParam(defaultValue = "7") int days) {
        HotspotKind k;
        try {
            k = HotspotKind.valueOf(kind.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "kind must be stall or bunch");
        }
        List<double[]> points = hotspotService.heatmap(k, days).stream()
                .map(c -> new double[]{c.latitude(), c.longitude(), c.weight()})
                .toList();
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(Duration.ofMinutes(1))).body(points);
    }
}

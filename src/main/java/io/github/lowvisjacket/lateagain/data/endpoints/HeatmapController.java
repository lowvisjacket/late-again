package io.github.lowvisjacket.lateagain.data.endpoints;

import io.github.lowvisjacket.lateagain.logic.util.TransitConstants;
import io.github.lowvisjacket.lateagain.config.TransitAgencies;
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

import java.util.List;
import java.util.Locale;

/** Heatmap data for the map. */
@RestController
@RequestMapping("/api/v1")
public class HeatmapController {

    private final HotspotService hotspotService;
    private final TransitAgencies agencies;

    public HeatmapController(HotspotService hotspotService, TransitAgencies agencies) {
        this.hotspotService = hotspotService;
        this.agencies = agencies;
    }

    /**
     * GET /api/v1/heatmap?agency=&kind=stall|bunch&days=7 : [[lat, lon, weight], ...], the shape Leaflet.heat takes,
     * for the agency's area only.
     * stall weight = seconds vehicles sat still away from a stop; bunch weight = times two buses ran together.
     * days is 1 to 30 (default 7). Cached for a minute.
     */
    @GetMapping("/heatmap")
    public ResponseEntity<List<double[]>> heatmap(@RequestParam String kind,
                                                  @RequestParam(defaultValue = "7") int days,
                                                  @RequestParam(required = false) String agency) {
        String feed = agencies.get(agency).id();
        HotspotKind k;
        try {
            k = HotspotKind.valueOf(kind.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "kind must be stall or bunch");
        }
        List<double[]> points = hotspotService.heatmap(feed, k, days).stream()
                .map(c -> new double[]{c.latitude(), c.longitude(), c.weight()})
                .toList();
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(TransitConstants.HEATMAP_CACHE_FOR)).body(points);
    }
}

package io.github.lowvisjacket.lateagain.data.endpoints;

import io.github.lowvisjacket.lateagain.config.TransitAgencies;
import io.github.lowvisjacket.lateagain.data.entity.RouteDelay;
import io.github.lowvisjacket.lateagain.logic.service.DelayStore;
import io.github.lowvisjacket.lateagain.logic.service.RouteService;
import org.apache.coyote.Response;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class v1API {

    private final RouteService routeService;
    private final DelayStore delayStore;
    private final TransitAgencies agencies;

    public v1API(RouteService routeService, DelayStore delayStore, TransitAgencies agencies) {
        this.routeService = routeService;
        this.delayStore = delayStore;
        this.agencies = agencies;
    }

    /** One agency for the city switch: where the map goes when it is picked. */
    public record AgencyDto(String id, String name, String operator, String tagline,
                            double latitude, double longitude, int zoom) {}

    /** GET /api/v1/agencies : the agencies the map can switch between, the default first. */
    @GetMapping("/agencies")
    public List<AgencyDto> getAgencies() {
        return agencies.agencies().stream()
                .map(a -> new AgencyDto(a.id(), a.name(), a.operator(), a.tagline(), a.latitude(), a.longitude(), a.zoom()))
                .toList();
    }

    /** GET /api/v1/routes?agency= : [{id, label}] for the route picker. agency defaults to the first one. */
    @GetMapping("/routes")
    public List<RouteDto> getRoutes(@RequestParam(required = false) String agency) {
        return routeService.getRoutes(agencies.get(agency).id());
    }

    /**
     * GET /api/v1/routes/{id}/shapes : the lines to draw, [{shapeId, directionId, points: [[lat, lon], ...]}].
     * Shapes only change when the static GTFS reloads, so browsers may cache the answer for an hour.
     */
    @GetMapping("/routes/{id}/shapes")
    public ResponseEntity<List<ShapeDto>> getRouteShapes(@PathVariable("id") String id) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofHours(1)))
                .body(routeService.getRouteShapes(id));
    }

    /**
     * GET /api/v1/routes/stats/leaderboard?agency= : how reliably each of the agency's routes ran over the last 7 days.
     * Summarised numbers only. Cached for a minute so the page cannot make the database redo the sums on every click.
     */
    @GetMapping("/routes/stats/leaderboard")
    public ResponseEntity<List<RouteReliabilityDto>> getRouteLeaderboard(@RequestParam(required = false) String agency) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(1)))
                .body(delayStore.getLeaderboard(agencies.get(agency).id()));
    }
}

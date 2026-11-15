package io.github.lowvisjacket.lateagain.data.endpoints;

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

    public v1API(RouteService routeService, DelayStore delayStore) {
        this.routeService = routeService;
        this.delayStore = delayStore;
    }

    /** GET /api/v1/routes : [{id, label}] for the route picker. */
    @GetMapping("/routes")
    public List<RouteDto> getRoutes() {
        return routeService.getRoutes();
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
     * GET /api/v1/routes/stats/leaderboard : how reliably each route ran over the last 7 days.
     * Summarised numbers only. Cached for a minute so the page cannot make the database redo the sums on every click.
     */
    @GetMapping("/routes/stats/leaderboard")
    public ResponseEntity<List<RouteReliabilityDto>> getRouteLeaderboard() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(1)))
                .body(delayStore.getLeaderboard());
    }
}

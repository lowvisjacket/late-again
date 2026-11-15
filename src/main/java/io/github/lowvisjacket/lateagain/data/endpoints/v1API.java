package io.github.lowvisjacket.lateagain.data.endpoints;

import io.github.lowvisjacket.lateagain.logic.service.RouteService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class v1API {

    private final RouteService routeService;

    public v1API(RouteService routeService) {
        this.routeService = routeService;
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
}

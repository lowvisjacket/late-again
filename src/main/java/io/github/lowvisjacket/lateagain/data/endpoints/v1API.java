package io.github.lowvisjacket.lateagain.data.endpoints;

import io.github.lowvisjacket.lateagain.data.entity.RouteShape;
import io.github.lowvisjacket.lateagain.data.repository.RouteRepository;
import io.github.lowvisjacket.lateagain.logic.service.RouteService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/v1")
public class v1API {

    private final RouteService routeService;

    public v1API(RouteService routeService) {
        this.routeService = routeService;
    }

    @GetMapping("/routes")
    public ResponseEntity<Map<String, String>> getRoutes() {
        return ResponseEntity.ok(routeService.getRoutes());
    }

    @GetMapping("/routes/{id}/shapes")
    public ResponseEntity<List<RouteShape>> getRouteShape(@PathVariable int passedId) {
        String id = String.valueOf(passedId);
        return ResponseEntity.of(Optional.ofNullable(routeService.getRouteShapeById(id)));
    }
}

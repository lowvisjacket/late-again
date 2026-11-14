package io.github.lowvisjacket.lateagain.data.endpoints;

import io.github.lowvisjacket.lateagain.data.repository.StopRepository;
import io.github.lowvisjacket.lateagain.logic.service.VehicleService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

/** Map data: stops in view, and live vehicles (snapshot or pushed stream). */
@RestController
@RequestMapping("/api/v1")
public class v1MapAPI {

    private final StopRepository stopRepository;
    private final VehicleService vehicleService;

    public v1MapAPI(StopRepository stopRepository, VehicleService vehicleService) {
        this.stopRepository = stopRepository;
        this.vehicleService = vehicleService;
    }

    /** GET /api/v1/stops?minLat=&minLon=&maxLat=&maxLon= : stops inside the visible map box. */
    @GetMapping("/stops")
    public List<StopDto> getStops(@RequestParam double minLat, @RequestParam double minLon,
                                  @RequestParam double maxLat, @RequestParam double maxLon) {
        if (minLat > maxLat || minLon > maxLon) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "min must not be greater than max");
        }
        return stopRepository.findByLatitudeBetweenAndLongitudeBetween(minLat, maxLat, minLon, maxLon)
                .stream().map(StopDto::from).toList();
    }

    /** GET /api/v1/vehicles?routeId= : one-off snapshot of live vehicles. routeId is optional. */
    @GetMapping("/vehicles")
    public List<VehicleDto> getVehicles(@RequestParam(required = false) String routeId) {
        return vehicleService.getLive(routeId);
    }

    /**
     * GET /api/v1/vehicles/stream?routeId= : Server-Sent Events. Sends a "vehicles" event with the full
     * list on connect and every 5 seconds after. Browser: new EventSource(url).
     */
    @GetMapping(value = "/vehicles/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamVehicles(@RequestParam(required = false) String routeId) {
        return vehicleService.subscribe(routeId);
    }
}

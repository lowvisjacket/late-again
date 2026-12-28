package io.github.lowvisjacket.lateagain.data.endpoints;

import io.github.lowvisjacket.lateagain.config.TransitAgencies;
import io.github.lowvisjacket.lateagain.data.repository.StopRepository;
import io.github.lowvisjacket.lateagain.logic.service.VehicleService;
import io.github.lowvisjacket.lateagain.logic.util.ClientKey;
import io.github.lowvisjacket.lateagain.logic.util.TransitConstants;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.data.domain.Limit;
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
    private final TransitAgencies agencies;

    public v1MapAPI(StopRepository stopRepository, VehicleService vehicleService, TransitAgencies agencies) {
        this.stopRepository = stopRepository;
        this.vehicleService = vehicleService;
        this.agencies = agencies;
    }

    /** GET /api/v1/stops?minLat=&minLon=&maxLat=&maxLon= : stops inside the visible map box. */
    @GetMapping("/stops")
    public List<StopDto> getStops(@RequestParam double minLat, @RequestParam double minLon,
                                  @RequestParam double maxLat, @RequestParam double maxLon) {
        if (minLat > maxLat || minLon > maxLon) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "min must not be greater than max");
        }
        if (maxLat - minLat > TransitConstants.STOPS_MAX_SPAN_DEGREES
                || maxLon - minLon > TransitConstants.STOPS_MAX_SPAN_DEGREES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "box too large; zoom in");
        }
        return stopRepository.findByLatitudeBetweenAndLongitudeBetween(
                        minLat, maxLat, minLon, maxLon, Limit.of(TransitConstants.STOPS_MAX_RESULTS))
                .stream().map(StopDto::from).toList();
    }

    /** GET /api/v1/vehicles?agency=&routeId= : one-off snapshot of one agency's live vehicles. Both are optional. */
    @GetMapping("/vehicles")
    public List<VehicleDto> getVehicles(@RequestParam(required = false) String agency,
                                        @RequestParam(required = false) String routeId) {
        return vehicleService.getLive(agencies.get(agency).id(), routeId);
    }

    /**
     * GET /api/v1/vehicles/stream?agency=&routeId= : Server-Sent Events, for one agency. Sends a "vehicles" event with the full
     * list on connect and every 5 seconds after. Browser: new EventSource(url).
     */
    @GetMapping(value = "/vehicles/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamVehicles(@RequestParam(required = false) String agency,
                                     @RequestParam(required = false) String routeId,
                                     HttpServletRequest request) {
        return vehicleService.subscribe(agencies.get(agency).id(), routeId, ClientKey.of(request));
    }
}

package io.github.lowvisjacket.lateagain.logic.cron;

import io.github.lowvisjacket.lateagain.data.entity.*;
import io.github.lowvisjacket.lateagain.data.repository.StopRepository;
import io.github.lowvisjacket.lateagain.logic.gtfs.GTFSZipReader;
import io.github.lowvisjacket.lateagain.logic.service.MetroAPIService;
import io.github.lowvisjacket.lateagain.logic.service.ShapeStoreService;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.*;

@Service
public class RouteCron {

    private final MetroAPIService metroAPIService;
    private final StopRepository stopRepository;
    private final ShapeStoreService shapeStoreService;
    private final VehicleCron vehicleCron;

    public RouteCron(MetroAPIService metroAPIService, StopRepository stopRepository, ShapeStoreService shapeStoreService, VehicleCron vehicleCron) {
        this.metroAPIService = metroAPIService;
        this.stopRepository = stopRepository;
        this.shapeStoreService = shapeStoreService;
        this.vehicleCron = vehicleCron;
    }

    @Scheduled(cron = "0 0 3 * * *")
    @EventListener(ApplicationReadyEvent.class)
    public void callGetRoutes() throws IOException {
        metroAPIService.getRoutes();
        // routes are in, so locations can link to them: switch vehicle polling on
        vehicleCron.start();
        List<Stop> stops = new ArrayList<>();
        List<ShapePoint> shapePoints = new ArrayList<>();
        List<RouteShape> links = new ArrayList<>();
        Set<RouteShapeId> seen = new HashSet<>();
        try {
            GTFSZipReader.read(metroAPIService.getStaticGtfs(), Map.of(
                    "stops.txt", row -> {
                        stops.add(Stop.builder()
                                .stopId(Long.parseLong(row.get("stop_id")))
                                .latitude(Double.parseDouble(row.get("stop_lat")))
                                .longitude(Double.parseDouble(row.get("stop_lon")))
                                .description(row.get("stop_name"))
                                .build());
                    },
                    "shapes.txt", row -> {
                        shapePoints.add(ShapePoint.builder()
                                .id(new ShapePointId(row.get("shape_id"), Integer.parseInt(row.get("shape_pt_sequence"))))
                                .latitude(Double.valueOf(row.get("shape_pt_lat")))
                                .longitude(Double.valueOf(row.get("shape_pt_lon")))
                                .distanceTraveled(row.get("shape_dist_traveled") != null && !row.get("shape_dist_traveled").isBlank() ? Double.valueOf(row.get("shape_dist_traveled")) : null)
                                .build());
                    },
                    "trips.txt", row -> {
                        String shapeId = row.get("shape_id");
                        if (shapeId == null || shapeId.isBlank()) return;           // some trips have no shape
                        RouteShapeId id = new RouteShapeId(row.get("route_id"), shapeId);
                        if (seen.add(id)) {                                         // one row per route + shape, not per trip
                            String dir = row.get("direction_id");
                            links.add(RouteShape.builder().id(id)
                                    .directionId(dir == null || dir.isBlank() ? null : Integer.parseInt(dir)).build());
                        }
                    }
                    ));
        } catch (IOException e) {
//            log.error("Static GTFS load failed", e);   // @Slf4j, or your own logger
            return;
        }

        stopRepository.saveAll(stops);
        shapeStoreService.replaceAll(shapePoints, links);
        vehicleCron.pollVehicles();
    }
}

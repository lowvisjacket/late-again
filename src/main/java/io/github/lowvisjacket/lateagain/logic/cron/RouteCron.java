package io.github.lowvisjacket.lateagain.logic.cron;

import io.github.lowvisjacket.lateagain.data.entity.Stop;
import io.github.lowvisjacket.lateagain.data.repository.StopRepository;
import io.github.lowvisjacket.lateagain.logic.gtfs.GTFSZipReader;
import io.github.lowvisjacket.lateagain.logic.service.MetroAPIService;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class RouteCron {

    private final MetroAPIService metroAPIService;
    private final StopRepository stopRepository;

    public RouteCron(MetroAPIService metroAPIService, StopRepository stopRepository) {
        this.metroAPIService = metroAPIService;
        this.stopRepository = stopRepository;
    }

    @Scheduled(cron = "0 0 3 * * *")
    @EventListener(ApplicationReadyEvent.class)
    public void callGetRoutes() {
        metroAPIService.getRoutes();
        List<Stop> stops = new ArrayList<>();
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
                        // collect shape points here
                    }));
        } catch (IOException e) {
//            log.error("Static GTFS load failed", e);   // @Slf4j, or your own logger
            return;
        }

        stopRepository.saveAll(stops);
    }
}

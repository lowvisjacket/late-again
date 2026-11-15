package io.github.lowvisjacket.lateagain.logic.cron;

import io.github.lowvisjacket.lateagain.logic.gtfs.GTFSParser;
import io.github.lowvisjacket.lateagain.logic.service.MetroAPIService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.atomic.AtomicBoolean;

@Slf4j
@Service
public class VehicleCron {

    private final MetroAPIService metroAPIService;
    private final GTFSParser parser;
    private final AtomicBoolean started = new AtomicBoolean(false);

    public VehicleCron(MetroAPIService metroAPIService, GTFSParser parser) {
        this.metroAPIService = metroAPIService;
        this.parser = parser;
    }

    protected void start() {
        started.set(true);
    }

    protected void stop() {
        started.set(false);
    }


    @Scheduled(cron = "*/10 * * * * *")
    @EventListener(ApplicationReadyEvent.class)
    public void pollVehicles() throws IOException {
        if (!started.get()) return;
        try {
            InputStream stream = metroAPIService.getVehiclePositions();
            InputStream tripUpdatesStream = metroAPIService.getTripUpdates();
            parser.parse(stream);
            parser.parse(tripUpdatesStream);
        } catch (Exception ex) {
            log.warn("Vehicle poll failed", ex);   // keep the schedule alive, but never fail silently
        }
    }
}

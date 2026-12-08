package io.github.lowvisjacket.lateagain.logic.cron;

import io.github.lowvisjacket.lateagain.config.TransitAgencies;
import io.github.lowvisjacket.lateagain.config.TransitAgencies.Agency;
import io.github.lowvisjacket.lateagain.logic.gtfs.GTFSParser;
import io.github.lowvisjacket.lateagain.logic.service.GtfsFeedClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Polls every agency's realtime feeds (vehicle positions, then trip updates) every 5 seconds.
 * An agency is only polled once its static data has loaded (see {@link RouteCron}), so locations can
 * link to its routes. One agency's failure is logged and never stops the others.
 */
@Slf4j
@Service
@ConditionalOnProperty(name = "lateagain.ingest.enabled", havingValue = "true", matchIfMissing = true)
public class VehicleCron {

    private final TransitAgencies agencies;
    private final GtfsFeedClient feedClient;
    private final GTFSParser parser;
    private final Set<String> started = ConcurrentHashMap.newKeySet();

    public VehicleCron(TransitAgencies agencies, GtfsFeedClient feedClient, GTFSParser parser) {
        this.agencies = agencies;
        this.feedClient = feedClient;
        this.parser = parser;
    }

    /** Switches polling on for one agency. */
    protected void start(String agencyId) {
        started.add(agencyId);
    }

    @Scheduled(cron = "*/5 * * * * *")
    public void pollVehicles() {
        for (Agency agency : agencies.agencies()) {
            if (started.contains(agency.id())) poll(agency);
        }
    }

    /** One poll of one agency. Never throws. */
    public void poll(Agency agency) {
        try {
            parser.parse(feedClient.getRealtimeFeed(agency.vehiclePositionsUrl()), agency);
            parser.parse(feedClient.getRealtimeFeed(agency.tripUpdatesUrl()), agency);
        } catch (Exception ex) {
            log.warn("Vehicle poll failed for {}", agency.id(), ex);   // keep the schedule alive, but never fail silently
        }
    }
}

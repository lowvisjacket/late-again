package io.github.lowvisjacket.lateagain.logic.cron;

import io.github.lowvisjacket.lateagain.data.repository.LocationRepository;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Component
public class CleanupCron {
    private final LocationRepository locationRepository;

    public CleanupCron(LocationRepository locationRepository) {
        this.locationRepository = locationRepository;
    }

    @Scheduled(cron = "0 */10 * * * *")
    @EventListener(ApplicationReadyEvent.class)
    public void cleanUpLocation() {
        locationRepository.deleteByCreatedAtBefore(Instant.now().minus(10, ChronoUnit.MINUTES));
    }
}

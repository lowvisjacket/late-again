package io.github.lowvisjacket.lateagain.logic.cron;

import io.github.lowvisjacket.lateagain.data.repository.LocationRepository;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.LocalDateTime;

public class CleanupCron {
    private final LocationRepository locationRepository;

    public CleanupCron(LocationRepository locationRepository) {
        this.locationRepository = locationRepository;
    }

    @Scheduled(cron = "0 */10 * * * *")
    @EventListener(ApplicationReadyEvent.class)
    public void cleanUpLocation() {
        LocalDateTime localDateTime = LocalDateTime.now().minusMinutes(10);
        locationRepository.deleteByCreatedAtBefore(localDateTime);
    }
}

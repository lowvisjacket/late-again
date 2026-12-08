package io.github.lowvisjacket.lateagain.logic.service;

import io.github.lowvisjacket.lateagain.data.repository.RouteDelayRepository;
import io.github.lowvisjacket.lateagain.data.endpoints.VehicleDto;
import io.github.lowvisjacket.lateagain.data.repository.LocationRepository;
import io.github.lowvisjacket.lateagain.data.repository.VehiclePositionView;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class VehicleServiceTest {

    private final LocationRepository locations = mock(LocationRepository.class);
    private final DelayStore delays = new DelayStore(mock(RouteDelayRepository.class));
    private final VehicleService service = new VehicleService(locations, delays);

    private static VehiclePositionView view(String vehicleId, String tripId) {
        VehiclePositionView v = mock(VehiclePositionView.class);
        when(v.getVehicleId()).thenReturn(vehicleId);
        when(v.getTripId()).thenReturn(tripId);
        when(v.getLatitude()).thenReturn(44.9);
        when(v.getLongitude()).thenReturn(-93.2);
        return v;
    }

    @Test
    void attachesTheDelayOfEachVehiclesTrip() {
        // build the views first: creating a mock inside thenReturn(...) confuses Mockito's stubbing
        List<VehiclePositionView> views = List.of(view("A", "t1"), view("B", "t2"), view("C", "t3"), view("D", null));
        when(locations.findLatestPerVehicle(anyLong(), eq("metro"), isNull())).thenReturn(views);
        delays.replaceAll("metro", Map.of("t1", 180, "t2", -60, "t3", 0));

        List<VehicleDto> result = service.getLive("metro", null);

        assertThat(result).extracting(VehicleDto::vehicleId).containsExactly("A", "B", "C", "D");
        assertThat(result).extracting(VehicleDto::delaySeconds).containsExactly(180, -60, 0, null);
    }

    @Test
    void vehicleWithNoTripEstimateHasNullDelayNotZero() {
        List<VehiclePositionView> views = List.of(view("A", "unknownTrip"));
        when(locations.findLatestPerVehicle(anyLong(), eq("metro"), isNull())).thenReturn(views);

        assertThat(service.getLive("metro", null)).singleElement().extracting(VehicleDto::delaySeconds).isNull();
    }
}

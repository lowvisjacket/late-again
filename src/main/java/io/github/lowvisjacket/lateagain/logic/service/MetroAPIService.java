package io.github.lowvisjacket.lateagain.logic.service;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.github.lowvisjacket.lateagain.data.entity.Direction;
import io.github.lowvisjacket.lateagain.data.entity.DirectionId;
import io.github.lowvisjacket.lateagain.data.entity.Route;
import io.github.lowvisjacket.lateagain.data.repository.DirectionRepository;
import io.github.lowvisjacket.lateagain.data.repository.RouteRepository;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.time.Duration;
import java.util.List;

/**
 * Loads reference data (routes and their directions) from the Metro Transit NexTrip API
 * into our own tables, so GTFS locations can link to them.
 */
@Service
public class MetroAPIService {

    private static final String API_BASE = "https://svc.metrotransit.org";
    private static final int MAX_DOWNLOAD_BYTES = 100 * 1024 * 1024;

    private final WebClient webClient;
    private final DirectionRepository directionRepository;
    private final RouteRepository routeRepository;

    public MetroAPIService(DirectionRepository directionRepository,
                           RouteRepository routeRepository) {
        this.webClient = WebClient.builder()
                .baseUrl(API_BASE)
                // the static GTFS zip is far bigger than the 256 KB default buffer limit
                .codecs(c -> c.defaultCodecs().maxInMemorySize(MAX_DOWNLOAD_BYTES))
                .build();
        this.directionRepository = directionRepository;
        this.routeRepository = routeRepository;
    }

    /** GET /nextrip/routes -> [{route_id, agency_id, route_label}]. Saves each route, then its directions. */
    public void getRoutes() {
        List<RouteResponse> routes = webClient.get()
                .uri("/nextrip/routes")
                .retrieve()
                .bodyToFlux(RouteResponse.class)
                .collectList()
                .block();
        if (routes == null) return;

        for (RouteResponse r : routes) {
            routeRepository.save(Route.builder()
                    .id(r.routeId())
                    .agencyId(r.agencyId())
                    .routeLabel(r.routeLabel())
                    .build());
            getDirection(r.routeId());
        }
    }

    /** GET /nextrip/directions/{route_id} -> [{direction_id, direction_name}]. */
    protected void getDirection(String routeId) {
        List<DirectionResponse> directions = webClient.get()
                .uri("/nextrip/directions/{routeId}", routeId)
                .retrieve()
                .bodyToFlux(DirectionResponse.class)
                .collectList()
                .block();
        if (directions == null) return;

        for (DirectionResponse d : directions) {
            directionRepository.save(Direction.builder()
                    .id(new DirectionId(routeId, d.directionId()))
                    .directionName(d.directionName())
                    .build());
        }
    }

    /**
     * GET /mtgtfs/gtfs.zip -> the static GTFS feed (stops.txt, shapes.txt, trips.txt, routes.txt, ...).
     * Returns the zip as a stream; wrap it in a {@link java.util.zip.ZipInputStream} to read the files.
     */
    public InputStream getStaticGtfs() {
        byte[] zip = webClient.get()
                .uri("/mtgtfs/gtfs.zip")
                .retrieve()
                .bodyToMono(byte[].class)
                .block();
        if (zip == null) throw new IllegalStateException("Static GTFS download returned no data");
        return new ByteArrayInputStream(zip);
    }

    /** GET /mtgtfs/vehiclepositions.pb -> live vehicle positions (GTFS-realtime protobuf). Feed to {@code GTFSParser.parse}. */
    public InputStream getVehiclePositions() {
        return getRealtimeFeed("/mtgtfs/vehiclepositions.pb");
    }

    /** GET /mtgtfs/tripupdates.pb -> trip delay/prediction updates (GTFS-realtime protobuf). */
    public InputStream getTripUpdates() {
        return getRealtimeFeed("/mtgtfs/tripupdates.pb");
    }

    /** GET /mtgtfs/alerts.pb -> service alerts (GTFS-realtime protobuf). */
    public InputStream getAlerts() {
        return getRealtimeFeed("/mtgtfs/alerts.pb");
    }

    /** Downloads one realtime protobuf snapshot. Small (tens of KB), so it is buffered whole. */
    private InputStream getRealtimeFeed(String path) {
        byte[] feed = webClient.get()
                .uri(path)
                .retrieve()
                .bodyToMono(byte[].class)
                .timeout(Duration.ofSeconds(10))
                .block();
        if (feed == null) throw new IllegalStateException("Realtime feed " + path + " returned no data");
        return new ByteArrayInputStream(feed);
    }

    record RouteResponse(@JsonProperty("route_id") String routeId,
                         @JsonProperty("agency_id") Integer agencyId,
                         @JsonProperty("route_label") String routeLabel) {}

    record DirectionResponse(@JsonProperty("direction_id") Integer directionId,
                             @JsonProperty("direction_name") String directionName) {}
}

package io.github.lowvisjacket.lateagain.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/**
 * The transit agencies the app follows, from {@code late-again.agencies} in application.yaml.
 * The first one is the default, used when a request names no agency.
 */
@ConfigurationProperties("late-again")
public record TransitAgencies(List<Agency> agencies) {

    public TransitAgencies {
        if (agencies == null || agencies.isEmpty()) {
            throw new IllegalStateException("late-again.agencies must list at least one agency");
        }
        agencies = List.copyOf(agencies);
    }

    /**
     * One agency and its feeds.
     *
     * @param id                  short key used in the API and stored on rows as {@code feed}, for example "rpt"
     * @param name                the place, shown in the switch: "Twin Cities"
     * @param operator            who runs it, shown in credits: "Metro Transit"
     * @param tagline             the line under the app name: "Every Metro Transit bus and train, live."
     * @param idPrefix            put in front of every feed id (route, trip, vehicle, stop, shape) so two
     *                            agencies' "route 2" never collide. Empty for Metro, whose ids predate this.
     * @param nextripRoutes       true for Metro: routes and directions come from the NexTrip API.
     *                            Otherwise they are read from the static GTFS (routes.txt, trips.txt).
     * @param alertsUrl           service alerts feed. Kept for when alerts are shown; not polled yet, for any agency.
     * @param latitude            where the map centres when this agency is picked
     * @param longitude           ditto
     * @param zoom                ditto
     */
    public record Agency(String id, String name, String operator, String tagline, String idPrefix, boolean nextripRoutes,
                         String staticGtfsUrl, String vehiclePositionsUrl, String tripUpdatesUrl, String alertsUrl,
                         double latitude, double longitude, int zoom) {

        public Agency {
            if (idPrefix == null) idPrefix = "";
        }

        /** A feed id with this agency's prefix, or null for null/empty (protobuf's "not set"). */
        public String prefixed(String feedId) {
            return feedId == null || feedId.isEmpty() ? null : idPrefix + feedId;
        }
    }

    public Agency defaultAgency() {
        return agencies.getFirst();
    }

    /** The agency with this id; the default one for null. A 400 for an id we don't know. */
    public Agency get(String id) {
        if (id == null || id.isBlank()) return defaultAgency();
        return agencies.stream().filter(a -> a.id().equals(id)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown agency: " + id));
    }
}

package io.github.lowvisjacket.lateagain.logic.service;

import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Mono;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URI;
import java.time.Duration;

/**
 * Downloads GTFS files from any agency: the static schedule zip and the realtime protobuf snapshots.
 * The URLs come from {@code late-again.agencies} in application.yaml.
 */
@Service
public class GtfsFeedClient {

    private static final int MAX_DOWNLOAD_BYTES = 100 * 1024 * 1024;
    private static final Duration REALTIME_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration STATIC_TIMEOUT = Duration.ofMinutes(5);

    private final WebClient webClient = WebClient.builder()
            // the static GTFS zip is far bigger than the 256 KB default buffer limit
            .codecs(c -> c.defaultCodecs().maxInMemorySize(MAX_DOWNLOAD_BYTES))
            .build();

    /** The static GTFS zip (stops.txt, shapes.txt, trips.txt, ...). Wrap it in a ZipInputStream, or give it to GTFSZipReader. */
    public InputStream getStaticGtfs(String url) {
        return download(url, STATIC_TIMEOUT);
    }

    /** One realtime protobuf snapshot (vehicle positions, trip updates or alerts). Small, so it is buffered whole. */
    public InputStream getRealtimeFeed(String url) {
        return download(url, REALTIME_TIMEOUT);
    }

    private InputStream download(String url, Duration timeout) {
        byte[] body = webClient.get()
                .uri(URI.create(url))
                .retrieve()
                .onStatus(status -> status.value() == 404,
                        response -> Mono.error(new IllegalStateException("Feed not found: " + url)))
                .bodyToMono(byte[].class)
                .timeout(timeout)
                .block();
        if (body == null) throw new IllegalStateException(url + " returned no data");
        return new ByteArrayInputStream(body);
    }
}

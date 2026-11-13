package io.github.lowvisjacket.lateagain.logic.service;

import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

@Service
public class MetroAPIService {

    private final WebClient webClient;
    private final String apiBase = "https://svc.metrotransit.org";

    public MetroAPIService(WebClient webClient) {
        this.webClient = webClient;
    }

    protected void getRoutes() {
        webClient.get().uri(apiBase + "/nextrip/routes");
    }
}

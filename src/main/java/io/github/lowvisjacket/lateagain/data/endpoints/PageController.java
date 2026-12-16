package io.github.lowvisjacket.lateagain.data.endpoints;

import io.github.lowvisjacket.lateagain.config.TransitAgencies;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/** Serves the one HTML page. Returning "map" makes Thymeleaf render templates/map.html. */
@Controller
public class PageController {

    private final TransitAgencies agencies;

    private final String version;

    public PageController(TransitAgencies agencies, @Value("${late-again.version}") String version) {
        this.agencies = agencies;
        this.version = version;
    }

    /** The agencies go into the page itself, so the city switch and the first map view need no extra request. */
    @GetMapping("/")
    public String map(Model model) {
        model.addAttribute("agencies", agencies.agencies());
        model.addAttribute("version", version);
        return "map";
    }
}

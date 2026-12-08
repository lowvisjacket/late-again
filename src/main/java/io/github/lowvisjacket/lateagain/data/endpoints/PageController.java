package io.github.lowvisjacket.lateagain.data.endpoints;

import io.github.lowvisjacket.lateagain.config.TransitAgencies;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/** Serves the one HTML page. Returning "map" makes Thymeleaf render templates/map.html. */
@Controller
public class PageController {

    private final TransitAgencies agencies;

    public PageController(TransitAgencies agencies) {
        this.agencies = agencies;
    }

    /** The agencies go into the page itself, so the city switch and the first map view need no extra request. */
    @GetMapping("/")
    public String map(Model model) {
        model.addAttribute("agencies", agencies.agencies());
        return "map";
    }
}

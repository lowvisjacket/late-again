package io.github.lowvisjacket.lateagain.data.endpoints;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** Serves the one HTML page. Returning "map" makes Thymeleaf render templates/map.html. */
@Controller
public class PageController {

    @GetMapping("/")
    public String map() {
        return "map";
    }
}

package com.labellens.label_lens_backend.config;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * When the React build is bundled into the jar (classpath:/static), deep links such as
 * /scans/12 are forwarded to index.html so client-side routing works on refresh.
 * API, actuator and file paths (anything with a dot) are never forwarded.
 */
@Controller
public class SpaForwardingController {

    @GetMapping({
            "/{path:^(?!api$|actuator$|error$)[^.]*}",
            "/{path:^(?!api$|actuator$|error$)[^.]*}/{rest:[^.]*}",
            "/{path:^(?!api$|actuator$|error$)[^.]*}/{rest:[^.]*}/{more:[^.]*}"
    })
    public String forward() {
        return "forward:/index.html";
    }
}

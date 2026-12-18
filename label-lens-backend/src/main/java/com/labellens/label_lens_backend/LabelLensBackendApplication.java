package com.labellens.label_lens_backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

import java.util.TimeZone;

@SpringBootApplication
@ConfigurationPropertiesScan
public class LabelLensBackendApplication {

    public static void main(String[] args) {
        // All timestamps are stored and compared in UTC, independent of the server's locale.
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        SpringApplication.run(LabelLensBackendApplication.class, args);
    }
}

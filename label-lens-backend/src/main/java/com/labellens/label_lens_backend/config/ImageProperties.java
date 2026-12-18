package com.labellens.label_lens_backend.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

@ConfigurationProperties(prefix = "labellens.images")
public record ImageProperties(DataSize maxSize, long maxPixels, int minSidePixels) {

    public ImageProperties {
        maxSize = maxSize == null ? DataSize.ofMegabytes(8) : maxSize;
        maxPixels = maxPixels <= 0 ? 40_000_000L : maxPixels;
        minSidePixels = minSidePixels <= 0 ? 200 : minSidePixels;
    }
}

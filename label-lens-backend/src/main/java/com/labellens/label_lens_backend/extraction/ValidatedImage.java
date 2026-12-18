package com.labellens.label_lens_backend.extraction;

import java.awt.image.BufferedImage;

/**
 * An uploaded image that passed validation: known format (checked by file signature),
 * within size and pixel limits, fully decodable, upright (EXIF orientation applied) and not blank.
 */
public record ValidatedImage(String format, long sizeBytes, int width, int height, BufferedImage image, String sha256) {
}

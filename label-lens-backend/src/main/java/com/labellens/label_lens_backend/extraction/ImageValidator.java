package com.labellens.label_lens_backend.extraction;

import com.labellens.label_lens_backend.common.ApiException;
import com.labellens.label_lens_backend.config.ImageProperties;
import jakarta.annotation.PostConstruct;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * Validates uploaded label photos before any processing:
 * presence, size, real format (file signature, not the declared type), decodability,
 * pixel limits (decompression-bomb guard), minimum resolution and blank images.
 */
@Component
public class ImageValidator {

    private final ImageProperties properties;

    public ImageValidator(ImageProperties properties) {
        this.properties = properties;
    }

    @PostConstruct
    void registerImagePlugins() {
        // Make the WEBP/JPEG ImageIO plugins visible inside the Spring Boot fat jar.
        ImageIO.scanForPlugins();
    }

    public ValidatedImage validate(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest("IMAGE_REQUIRED", "Please choose a photo of the product label to upload.");
        }
        long maxBytes = properties.maxSize().toBytes();
        if (file.getSize() > maxBytes) {
            throw new ApiException(HttpStatus.CONTENT_TOO_LARGE, "IMAGE_TOO_LARGE",
                    "The photo is larger than " + properties.maxSize().toMegabytes() + " MB. Please upload a smaller photo.");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw ApiException.badRequest("IMAGE_UNREADABLE", "The upload could not be read. Please try again.");
        }
        return validate(bytes);
    }

    public ValidatedImage validate(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw ApiException.badRequest("IMAGE_REQUIRED", "The uploaded file is empty.");
        }
        if (bytes.length > properties.maxSize().toBytes()) {
            throw new ApiException(HttpStatus.CONTENT_TOO_LARGE, "IMAGE_TOO_LARGE",
                    "The photo is larger than " + properties.maxSize().toMegabytes() + " MB. Please upload a smaller photo.");
        }
        String format = detectFormat(bytes);
        if (format == null) {
            throw new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_IMAGE_TYPE",
                    "Only JPEG, PNG or WEBP photos are supported" + describeOtherFormat(bytes) + ".");
        }

        BufferedImage decoded;
        int width;
        int height;
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> readers = input == null ? null : ImageIO.getImageReaders(input);
            if (readers == null || !readers.hasNext()) {
                throw corrupted();
            }
            ImageReader reader = readers.next();
            // Decoders fill a truncated file with grey instead of failing; they only report a warning.
            List<String> decoderWarnings = new ArrayList<>();
            reader.addIIOReadWarningListener((source, warning) -> decoderWarnings.add(warning));
            try {
                reader.setInput(input, true, true);
                width = reader.getWidth(0);
                height = reader.getHeight(0);
                if ((long) width * height > properties.maxPixels()) {
                    throw ApiException.badRequest("IMAGE_DIMENSIONS_TOO_LARGE",
                            "The photo's resolution is too high (" + width + " x " + height + "). Please upload a smaller photo.");
                }
                if (Math.min(width, height) < properties.minSidePixels()) {
                    throw ApiException.badRequest("IMAGE_TOO_SMALL", "The photo is too small to read (" + width + " x "
                            + height + " px). Please upload a photo at least " + properties.minSidePixels() + " px on each side.");
                }
                decoded = reader.read(0);
            } finally {
                reader.dispose();
            }
            if (decoderWarnings.stream().anyMatch(ImageValidator::indicatesTruncation)) {
                throw corrupted();
            }
        } catch (ApiException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            throw corrupted();
        }
        if (decoded == null) {
            throw corrupted();
        }

        BufferedImage upright = toRgb(decoded);
        if ("jpeg".equals(format)) {
            upright = ExifOrientation.apply(upright, ExifOrientation.read(bytes));
        }
        if (isBlank(upright)) {
            throw ApiException.unprocessable("IMAGE_BLANK",
                    "The photo appears to be blank or almost a single colour. Please photograph the label itself.");
        }
        return new ValidatedImage(format, bytes.length, upright.getWidth(), upright.getHeight(), upright, sha256(bytes));
    }

    static String detectFormat(byte[] b) {
        if (b.length > 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return "jpeg";
        }
        if (b.length > 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') {
            return "png";
        }
        if (b.length > 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            return "webp";
        }
        return null;
    }

    private static String describeOtherFormat(byte[] b) {
        if (b.length > 4 && b[0] == 'G' && b[1] == 'I' && b[2] == 'F') {
            return " (GIF files are not accepted)";
        }
        if (b.length > 4 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F') {
            return " (PDF files are not accepted)";
        }
        if (b.length > 12 && b[4] == 'f' && b[5] == 't' && b[6] == 'y' && b[7] == 'p') {
            return " (HEIC/HEIF photos are not supported yet; set your camera to JPEG or share the photo as JPEG)";
        }
        return "; this file is not a supported image";
    }

    /** Warnings that mean part of the image data is missing (an incomplete upload or a damaged file). */
    static boolean indicatesTruncation(String warning) {
        if (warning == null) {
            return false;
        }
        String lower = warning.toLowerCase(Locale.ROOT);
        return lower.contains("premature end") || lower.contains("truncated") || lower.contains("missing eoi");
    }

    private static ApiException corrupted() {
        return ApiException.badRequest("IMAGE_CORRUPTED", "The file could not be read as an image. It may be damaged or incomplete.");
    }

    private static BufferedImage toRgb(BufferedImage source) {
        if (source.getType() == BufferedImage.TYPE_INT_RGB) {
            return source;
        }
        BufferedImage rgb = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = rgb.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, rgb.getWidth(), rgb.getHeight());
        g.drawImage(source, 0, 0, null);
        g.dispose();
        return rgb;
    }

    /** Luminance standard deviation on a sample grid; below ~4/255 the image carries no readable content. */
    static boolean isBlank(BufferedImage image) {
        int stepX = Math.max(1, image.getWidth() / 200);
        int stepY = Math.max(1, image.getHeight() / 200);
        double sum = 0;
        double sumSquares = 0;
        long count = 0;
        for (int y = 0; y < image.getHeight(); y += stepY) {
            for (int x = 0; x < image.getWidth(); x += stepX) {
                int rgb = image.getRGB(x, y);
                double lum = 0.299 * ((rgb >> 16) & 0xFF) + 0.587 * ((rgb >> 8) & 0xFF) + 0.114 * (rgb & 0xFF);
                sum += lum;
                sumSquares += lum * lum;
                count++;
            }
        }
        double mean = sum / count;
        double variance = Math.max(0, sumSquares / count - mean * mean);
        return Math.sqrt(variance) < 4.0;
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}

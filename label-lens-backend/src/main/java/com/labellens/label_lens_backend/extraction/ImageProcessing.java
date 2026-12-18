package com.labellens.label_lens_backend.extraction;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.WritableRaster;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Base64;

/** Image helpers: OCR preprocessing and metadata-free JPEG re-encoding for storage/display/vision. */
public final class ImageProcessing {

    private ImageProcessing() {
    }

    /**
     * Prepares an image for OCR: rescale so text is large enough, convert to greyscale and
     * stretch contrast. {@code enhanced} additionally binarises with Otsu's threshold, which
     * helps with low-contrast, shadowed or slightly blurry labels.
     */
    public static BufferedImage prepareForOcr(BufferedImage rgb, boolean enhanced) {
        int longest = Math.max(rgb.getWidth(), rgb.getHeight());
        double target = enhanced ? 2400 : 2000;
        double scale = Math.min(longest < 1000 ? 2.5 : 2.0, target / longest);
        BufferedImage scaled = scale(rgb, scale, BufferedImage.TYPE_INT_RGB);

        int w = scaled.getWidth();
        int h = scaled.getHeight();
        BufferedImage gray = new BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY);
        WritableRaster raster = gray.getRaster();
        int[] histogram = new int[256];
        int[] lum = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int p = scaled.getRGB(x, y);
                int value = (int) Math.round(0.299 * ((p >> 16) & 0xFF) + 0.587 * ((p >> 8) & 0xFF) + 0.114 * (p & 0xFF));
                lum[y * w + x] = value;
                histogram[value]++;
            }
        }
        int total = w * h;
        int low = percentile(histogram, total, 0.02);
        int high = Math.max(low + 1, percentile(histogram, total, 0.98));
        Integer threshold = enhanced ? otsu(histogram, total) : null;
        double stretchedThreshold = threshold == null ? -1 : (threshold - low) * 255.0 / (high - low);
        for (int i = 0; i < total; i++) {
            double value = (lum[i] - low) * 255.0 / (high - low);
            value = Math.max(0, Math.min(255, value));
            if (threshold != null) {
                value = value > stretchedThreshold ? 255 : 0;
            }
            raster.setSample(i % w, i / w, 0, (int) value);
        }
        return gray;
    }

    /** Re-encodes as JPEG with the longest side limited to maxSide (strips EXIF/location metadata). */
    public static byte[] toJpeg(BufferedImage image, int maxSide, float quality) {
        double scale = Math.min(1.0, (double) maxSide / Math.max(image.getWidth(), image.getHeight()));
        BufferedImage scaled = scale(image, scale, BufferedImage.TYPE_INT_RGB);
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        try (ByteArrayOutputStream out = new ByteArrayOutputStream();
             ImageOutputStream stream = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(stream);
            ImageWriteParam params = writer.getDefaultWriteParam();
            params.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            params.setCompressionQuality(quality);
            writer.write(null, new IIOImage(scaled, null, null), params);
            stream.flush();
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            writer.dispose();
        }
    }

    public static BufferedImage decode(byte[] jpeg) {
        try {
            return ImageIO.read(new java.io.ByteArrayInputStream(jpeg));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static String toDataUrl(byte[] jpeg) {
        return "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(jpeg);
    }

    static BufferedImage scale(BufferedImage source, double scale, int type) {
        if (Math.abs(scale - 1.0) < 0.01 && source.getType() == type) {
            return source;
        }
        int w = Math.max(1, (int) Math.round(source.getWidth() * scale));
        int h = Math.max(1, (int) Math.round(source.getHeight() * scale));
        BufferedImage out = new BufferedImage(w, h, type);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(source, 0, 0, w, h, null);
        g.dispose();
        return out;
    }

    private static int percentile(int[] histogram, int total, double fraction) {
        long count = 0;
        for (int value = 0; value < 256; value++) {
            count += histogram[value];
            if (count >= total * fraction) {
                return value;
            }
        }
        return 255;
    }

    private static int otsu(int[] histogram, int total) {
        double sum = 0;
        for (int i = 0; i < 256; i++) {
            sum += (double) i * histogram[i];
        }
        double sumBackground = 0;
        long weightBackground = 0;
        double best = 0;
        int threshold = 127;
        for (int i = 0; i < 256; i++) {
            weightBackground += histogram[i];
            if (weightBackground == 0) {
                continue;
            }
            long weightForeground = total - weightBackground;
            if (weightForeground == 0) {
                break;
            }
            sumBackground += (double) i * histogram[i];
            double meanBackground = sumBackground / weightBackground;
            double meanForeground = (sum - sumBackground) / weightForeground;
            double between = (double) weightBackground * weightForeground * Math.pow(meanBackground - meanForeground, 2);
            if (between > best) {
                best = between;
                threshold = i;
            }
        }
        return threshold;
    }
}

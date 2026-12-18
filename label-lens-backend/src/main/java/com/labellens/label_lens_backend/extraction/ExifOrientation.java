package com.labellens.label_lens_backend.extraction;

import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;

/**
 * Reads the EXIF orientation tag from JPEG bytes and rotates/flips the decoded image so
 * that phone photos are upright before OCR. No external metadata library needed.
 */
final class ExifOrientation {

    private ExifOrientation() {
    }

    /** Returns the EXIF orientation (1-8), or 1 when absent or unreadable. */
    static int read(byte[] jpeg) {
        try {
            if (jpeg.length < 4 || (jpeg[0] & 0xFF) != 0xFF || (jpeg[1] & 0xFF) != 0xD8) {
                return 1;
            }
            int offset = 2;
            while (offset + 4 < jpeg.length) {
                if ((jpeg[offset] & 0xFF) != 0xFF) {
                    return 1;
                }
                int marker = jpeg[offset + 1] & 0xFF;
                int length = ((jpeg[offset + 2] & 0xFF) << 8) | (jpeg[offset + 3] & 0xFF);
                if (marker == 0xDA || length < 2) {
                    return 1; // start of scan: no EXIF before image data
                }
                if (marker == 0xE1 && offset + 10 < jpeg.length
                        && jpeg[offset + 4] == 'E' && jpeg[offset + 5] == 'x' && jpeg[offset + 6] == 'i' && jpeg[offset + 7] == 'f') {
                    return parseTiff(jpeg, offset + 10, Math.min(jpeg.length, offset + 2 + length));
                }
                offset += 2 + length;
            }
        } catch (RuntimeException ignored) {
            // malformed metadata: treat as upright
        }
        return 1;
    }

    private static int parseTiff(byte[] data, int tiffStart, int end) {
        boolean little = data[tiffStart] == 'I' && data[tiffStart + 1] == 'I';
        int ifdOffset = readInt(data, tiffStart + 4, little);
        int ifd = tiffStart + ifdOffset;
        if (ifd + 2 > end) {
            return 1;
        }
        int entries = readShort(data, ifd, little);
        for (int i = 0; i < entries; i++) {
            int entry = ifd + 2 + i * 12;
            if (entry + 12 > end) {
                return 1;
            }
            if (readShort(data, entry, little) == 0x0112) {
                int value = readShort(data, entry + 8, little);
                return value >= 1 && value <= 8 ? value : 1;
            }
        }
        return 1;
    }

    private static int readShort(byte[] d, int i, boolean little) {
        return little ? (d[i] & 0xFF) | ((d[i + 1] & 0xFF) << 8) : ((d[i] & 0xFF) << 8) | (d[i + 1] & 0xFF);
    }

    private static int readInt(byte[] d, int i, boolean little) {
        return little
                ? (d[i] & 0xFF) | ((d[i + 1] & 0xFF) << 8) | ((d[i + 2] & 0xFF) << 16) | ((d[i + 3] & 0xFF) << 24)
                : ((d[i] & 0xFF) << 24) | ((d[i + 1] & 0xFF) << 16) | ((d[i + 2] & 0xFF) << 8) | (d[i + 3] & 0xFF);
    }

    static BufferedImage apply(BufferedImage image, int orientation) {
        if (orientation <= 1 || orientation > 8) {
            return image;
        }
        int w = image.getWidth();
        int h = image.getHeight();
        boolean swap = orientation >= 5;
        // Destination = M * source, written as AffineTransform(m00, m10, m01, m11, m02, m12).
        AffineTransform t = switch (orientation) {
            case 2 -> new AffineTransform(-1, 0, 0, 1, w, 0);     // mirror horizontally
            case 3 -> new AffineTransform(-1, 0, 0, -1, w, h);    // rotate 180
            case 4 -> new AffineTransform(1, 0, 0, -1, 0, h);     // mirror vertically
            case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);      // transpose
            case 6 -> new AffineTransform(0, 1, -1, 0, h, 0);     // rotate 90 clockwise
            case 7 -> new AffineTransform(0, -1, -1, 0, h, w);    // transverse
            case 8 -> new AffineTransform(0, -1, 1, 0, 0, w);     // rotate 90 counter-clockwise
            default -> new AffineTransform();
        };
        BufferedImage out = new BufferedImage(swap ? h : w, swap ? w : h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.drawImage(image, t, null);
        g.dispose();
        return out;
    }
}

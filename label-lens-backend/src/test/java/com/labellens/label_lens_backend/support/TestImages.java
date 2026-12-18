package com.labellens.label_lens_backend.support;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Random;

/** Generates label-like test images in memory. */
public final class TestImages {

    private TestImages() {
    }

    public static final String[] LABEL_LINES = {
            "GLOW NATURALS Daily Moisturising Lotion",
            "100% Natural - Chemical-Free - Dermatologically Tested",
            "",
            "INGREDIENTS: Aqua, Glycerin, Cetearyl Alcohol, Caprylic/Capric",
            "Triglyceride, Phenoxyethanol, Methylparaben, Parfum (Fragrance),",
            "Limonene, Almond Oil (Prunus Amygdalus Dulcis Oil), Citric Acid.",
            "",
            "Warning: For external use only. Avoid contact with eyes.",
            "Manufactured by: Glow Labs Pvt Ltd, Bengaluru, India",
            "Bottle: PET (1)   Cap: PP (5)"
    };

    public static BufferedImage label() {
        BufferedImage image = new BufferedImage(1400, 760, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, image.getWidth(), image.getHeight());
        g.setColor(Color.BLACK);
        int y = 70;
        for (int i = 0; i < LABEL_LINES.length; i++) {
            g.setFont(new Font(Font.SANS_SERIF, i == 0 ? Font.BOLD : Font.PLAIN, i == 0 ? 46 : 34));
            g.drawString(LABEL_LINES[i], 50, y);
            y += i == 0 ? 72 : 60;
        }
        g.dispose();
        return image;
    }

    public static BufferedImage noise(int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Random random = new Random(42);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int v = random.nextInt(256);
                image.setRGB(x, y, (v << 16) | ((255 - v) << 8) | random.nextInt(256));
            }
        }
        return image;
    }

    public static BufferedImage solid(int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(new Color(250, 250, 250));
        g.fillRect(0, 0, width, height);
        g.dispose();
        return image;
    }

    /** Rotates 90 degrees clockwise, like a label photographed sideways. */
    public static BufferedImage rotate90(BufferedImage source) {
        BufferedImage rotated = new BufferedImage(source.getHeight(), source.getWidth(), BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < source.getHeight(); y++) {
            for (int x = 0; x < source.getWidth(); x++) {
                rotated.setRGB(source.getHeight() - 1 - y, x, source.getRGB(x, y));
            }
        }
        return rotated;
    }

    public static byte[] png(BufferedImage image) {
        return encode(image, "png");
    }

    public static byte[] jpeg(BufferedImage image) {
        return encode(image, "jpeg");
    }

    private static byte[] encode(BufferedImage image, String format) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(image, format, out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Inserts an EXIF APP1 segment with the given orientation right after the JPEG SOI marker. */
    public static byte[] withExifOrientation(byte[] jpeg, int orientation) {
        byte[] tiff = {
                'M', 'M', 0, 42, 0, 0, 0, 8,          // big-endian TIFF header, IFD0 at offset 8
                0, 1,                                  // one entry
                0x01, 0x12, 0, 3, 0, 0, 0, 1,          // tag 0x0112 (Orientation), SHORT, count 1
                0, (byte) orientation, 0, 0,           // value
                0, 0, 0, 0                             // no next IFD
        };
        byte[] exifHeader = {'E', 'x', 'i', 'f', 0, 0};
        int length = 2 + exifHeader.length + tiff.length;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0xFF);
        out.write(0xD8);
        out.write(0xFF);
        out.write(0xE1);
        out.write((length >> 8) & 0xFF);
        out.write(length & 0xFF);
        out.writeBytes(exifHeader);
        out.writeBytes(tiff);
        out.write(jpeg, 2, jpeg.length - 2);
        return out.toByteArray();
    }
}

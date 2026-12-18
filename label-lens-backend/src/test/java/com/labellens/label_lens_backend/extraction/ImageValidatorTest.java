package com.labellens.label_lens_backend.extraction;

import com.labellens.label_lens_backend.common.ApiException;
import com.labellens.label_lens_backend.config.ImageProperties;
import com.labellens.label_lens_backend.support.TestImages;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ImageValidatorTest {

    private final ImageValidator validator = new ImageValidator(new ImageProperties(DataSize.ofMegabytes(2), 40_000_000, 200));

    @BeforeAll
    static void plugins() {
        ImageIO.scanForPlugins();
    }

    private void expect(byte[] bytes, int status, String code) {
        assertThatThrownBy(() -> validator.validate(bytes)).isInstanceOfSatisfying(ApiException.class, e -> {
            assertThat(e.getStatus().value()).isEqualTo(status);
            assertThat(e.getCode()).isEqualTo(code);
        });
    }

    @Test
    void acceptsPngAndJpeg() {
        ValidatedImage png = validator.validate(TestImages.png(TestImages.label()));
        assertThat(png.format()).isEqualTo("png");
        assertThat(png.width()).isEqualTo(1400);
        assertThat(validator.validate(TestImages.jpeg(TestImages.label())).format()).isEqualTo("jpeg");
    }

    @Test
    void rejectsUnsupportedCorruptedEmptyAndOversized() {
        expect(new byte[0], 400, "IMAGE_REQUIRED");
        expect("this is not an image".getBytes(StandardCharsets.UTF_8), 415, "UNSUPPORTED_IMAGE_TYPE");
        expect("GIF89a....".getBytes(StandardCharsets.US_ASCII), 415, "UNSUPPORTED_IMAGE_TYPE");
        byte[] truncated = Arrays.copyOf(TestImages.jpeg(TestImages.label()), 600);
        expect(truncated, 400, "IMAGE_CORRUPTED");
        byte[] fakePng = new byte[64];
        fakePng[0] = (byte) 0x89; fakePng[1] = 'P'; fakePng[2] = 'N'; fakePng[3] = 'G';
        expect(fakePng, 400, "IMAGE_CORRUPTED");
        expect(new byte[3 * 1024 * 1024], 413, "IMAGE_TOO_LARGE");
    }

    @Test
    void rejectsJpegTruncatedInsideTheImageData() {
        // Decoders paint the missing part grey and only warn; an incomplete upload must still be rejected.
        byte[] jpeg = TestImages.jpeg(TestImages.label());
        expect(Arrays.copyOf(jpeg, jpeg.length * 2 / 3), 400, "IMAGE_CORRUPTED");
        assertThat(ImageValidator.indicatesTruncation("Premature end of JPEG file")).isTrue();
        assertThat(ImageValidator.indicatesTruncation("Corrupt JPEG data: 1 extraneous bytes before marker 0xd9")).isFalse();
    }

    @Test
    void rejectsTinyAndBlankImages() {
        expect(TestImages.png(TestImages.noise(120, 90)), 400, "IMAGE_TOO_SMALL");
        expect(TestImages.png(TestImages.solid(800, 600)), 422, "IMAGE_BLANK");
    }

    @Test
    void appliesExifOrientation() {
        BufferedImage label = TestImages.label();
        byte[] rotated = TestImages.withExifOrientation(TestImages.jpeg(label), 6);
        assertThat(ExifOrientation.read(rotated)).isEqualTo(6);
        ValidatedImage result = validator.validate(rotated);
        assertThat(result.width()).isEqualTo(label.getHeight());
        assertThat(result.height()).isEqualTo(label.getWidth());
    }
}

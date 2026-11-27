package com.datingapp.media;

import com.datingapp.common.exception.ApiException;
import com.datingapp.common.exception.ErrorCode;
import com.datingapp.support.TestImages;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ImageSanitizerTest {

    private final ImageSanitizer sanitizer = new ImageSanitizer();

    @Test
    void outputsJpegWithoutAnyMetadataEvenWhenInputHasExif() throws IOException {
        byte[] input = withExifOrientation(TestImages.jpeg(400, 300), 1);
        assertThat(contains(input, "Exif")).isTrue();

        ImageSanitizer.SanitizedImage out = sanitizer.sanitize(input);

        assertThat(out.bytes()[0] & 0xFF).isEqualTo(0xFF);
        assertThat(out.bytes()[1] & 0xFF).isEqualTo(0xD8);
        assertThat(contains(out.bytes(), "Exif")).isFalse();
        assertThat(contains(out.bytes(), "GPS")).isFalse();
        assertThat(out.width()).isEqualTo(400);
        assertThat(out.height()).isEqualTo(300);
    }

    @Test
    void appliesExifRotationSoPhoneShotsAreUpright() throws IOException {
        // Stored landscape 400x300, red top-left; orientation 6 means "rotate 90 degrees clockwise to display".
        byte[] input = withExifOrientation(TestImages.jpeg(400, 300), 6);

        ImageSanitizer.SanitizedImage out = sanitizer.sanitize(input);

        assertThat(out.width()).isEqualTo(300);
        assertThat(out.height()).isEqualTo(400);
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(out.bytes()));
        // After a clockwise turn the red quadrant is at the top right.
        assertThat(isRed(img.getRGB(img.getWidth() - 20, 20))).isTrue();
        assertThat(isRed(img.getRGB(20, 20))).isFalse();
    }

    @Test
    void largeImagesAreScaledDownToTheMaximumEdge() {
        ImageSanitizer.SanitizedImage out = sanitizer.sanitize(TestImages.jpeg(4000, 3000));

        assertThat(out.width()).isEqualTo(ImageSanitizer.MAX_OUTPUT_EDGE);
        assertThat(out.height()).isEqualTo(1200);
    }

    @Test
    void transparentPngIsFlattenedToJpeg() throws IOException {
        BufferedImage transparent = new BufferedImage(300, 300, BufferedImage.TYPE_INT_ARGB);
        ImageSanitizer.SanitizedImage out = sanitizer.sanitize(TestImages.encode(transparent, "png"));

        BufferedImage img = ImageIO.read(new ByteArrayInputStream(out.bytes()));
        Color pixel = new Color(img.getRGB(150, 150));
        assertThat(pixel.getRed()).isGreaterThan(240);
        assertThat(pixel.getGreen()).isGreaterThan(240);
    }

    @Test
    void rejectsNonImagesTinyImagesAndOtherFormats() {
        assertInvalid("hello".getBytes(StandardCharsets.UTF_8));
        assertInvalid(TestImages.png(150, 400));
        assertInvalid(TestImages.encode(TestImages.image(300, 300, BufferedImage.TYPE_INT_RGB), "gif"));
        // Looks like a JPEG from its first bytes but is not decodable.
        assertInvalid(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x00, 0x01, 0x02});
    }

    @Test
    void exifReaderIgnoresMalformedSegments() {
        byte[] truncated = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE1, 0x7F, 0x7F, 'E', 'x'};
        assertThat(ImageSanitizer.ExifOrientation.read(truncated)).isEqualTo(1);
    }

    private void assertInvalid(byte[] input) {
        assertThatThrownBy(() -> sanitizer.sanitize(input))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_IMAGE));
    }

    private static boolean isRed(int rgb) {
        Color c = new Color(rgb);
        return c.getRed() > 200 && c.getBlue() < 60;
    }

    /** Inserts an APP1 Exif segment (big-endian TIFF, one IFD entry: Orientation) right after SOI. */
    private static byte[] withExifOrientation(byte[] jpeg, int orientation) {
        byte[] tiff = {
                'M', 'M', 0x00, 0x2A, 0x00, 0x00, 0x00, 0x08, // header, IFD0 at offset 8
                0x00, 0x01,                                   // one entry
                0x01, 0x12, 0x00, 0x03, 0x00, 0x00, 0x00, 0x01, 0x00, (byte) orientation, 0x00, 0x00,
                0x00, 0x00, 0x00, 0x00                        // no next IFD
        };
        byte[] header = "Exif\0\0".getBytes(StandardCharsets.ISO_8859_1);
        int length = 2 + header.length + tiff.length;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(jpeg, 0, 2);
        out.write(0xFF);
        out.write(0xE1);
        out.write(length >> 8);
        out.write(length & 0xFF);
        out.writeBytes(header);
        out.writeBytes(tiff);
        out.write(jpeg, 2, jpeg.length - 2);
        return out.toByteArray();
    }

    private static boolean contains(byte[] haystack, String needle) {
        return new String(haystack, StandardCharsets.ISO_8859_1).contains(needle);
    }
}

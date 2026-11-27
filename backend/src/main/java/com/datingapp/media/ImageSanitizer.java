package com.datingapp.media;

import com.datingapp.common.exception.ApiException;
import com.datingapp.common.exception.ErrorCode;
import org.springframework.stereotype.Component;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;

/**
 * Turns an uploaded JPEG or PNG into a clean JPEG:
 * <ul>
 *   <li>the file type is checked from its content (magic bytes), not from the client's claim;</li>
 *   <li>EXIF orientation is applied, then <strong>all metadata is dropped</strong> (including GPS
 *       coordinates, which would otherwise reveal where the photo was taken);</li>
 *   <li>the image is scaled down to at most {@value #MAX_OUTPUT_EDGE} px on its long edge;</li>
 *   <li>very large images are subsampled while decoding, so memory use stays bounded.</li>
 * </ul>
 */
@Component
public class ImageSanitizer {

    public static final String OUTPUT_CONTENT_TYPE = "image/jpeg";
    static final int MIN_DIMENSION = 200;
    static final int MAX_OUTPUT_EDGE = 1600;
    private static final long MAX_SOURCE_PIXELS = 100_000_000L;
    private static final float JPEG_QUALITY = 0.85f;

    public record SanitizedImage(byte[] bytes, int width, int height) {
    }

    private enum Format { JPEG, PNG }

    public SanitizedImage sanitize(byte[] input) {
        Format format = detect(input);
        BufferedImage decoded = decode(input);
        int orientation = format == Format.JPEG ? ExifOrientation.read(input) : 1;
        BufferedImage oriented = orientAndFlatten(decoded, orientation);
        BufferedImage scaled = scaleDown(oriented, MAX_OUTPUT_EDGE);
        return new SanitizedImage(encodeJpeg(scaled), scaled.getWidth(), scaled.getHeight());
    }

    private static Format detect(byte[] d) {
        if (d.length > 3 && (d[0] & 0xFF) == 0xFF && (d[1] & 0xFF) == 0xD8 && (d[2] & 0xFF) == 0xFF) {
            return Format.JPEG;
        }
        if (d.length > 8 && (d[0] & 0xFF) == 0x89 && d[1] == 'P' && d[2] == 'N' && d[3] == 'G') {
            return Format.PNG;
        }
        throw invalid();
    }

    private static BufferedImage decode(byte[] input) {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(input))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                throw invalid();
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width < MIN_DIMENSION || height < MIN_DIMENSION
                        || (long) width * height > MAX_SOURCE_PIXELS) {
                    throw invalid();
                }
                // Decode at most ~2x the output size: enough for a sharp downscale, bounded memory.
                int subsampling = Math.max(1, Math.max(width, height) / (2 * MAX_OUTPUT_EDGE));
                ImageReadParam param = reader.getDefaultReadParam();
                param.setSourceSubsampling(subsampling, subsampling, 0, 0);
                return reader.read(0, param);
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException e) {
            if (e instanceof ApiException apiException) {
                throw apiException;
            }
            // Corrupt files and unsupported variants (e.g. CMYK JPEG) end up here.
            throw invalid();
        }
    }

    /** Applies the EXIF orientation (1-8) and draws onto an opaque RGB canvas (transparent PNG areas become white). */
    private static BufferedImage orientAndFlatten(BufferedImage src, int orientation) {
        int w = src.getWidth();
        int h = src.getHeight();
        boolean swap = orientation >= 5 && orientation <= 8;
        AffineTransform t = switch (orientation) {
            case 2 -> new AffineTransform(-1, 0, 0, 1, w, 0);   // mirror horizontally
            case 3 -> new AffineTransform(-1, 0, 0, -1, w, h);  // rotate 180
            case 4 -> new AffineTransform(1, 0, 0, -1, 0, h);   // mirror vertically
            case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);    // transpose
            case 6 -> new AffineTransform(0, 1, -1, 0, h, 0);   // rotate 90 clockwise
            case 7 -> new AffineTransform(0, -1, -1, 0, h, w);  // transverse
            case 8 -> new AffineTransform(0, -1, 1, 0, 0, w);   // rotate 90 counter-clockwise
            default -> new AffineTransform();
        };
        BufferedImage out = new BufferedImage(swap ? h : w, swap ? w : h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, out.getWidth(), out.getHeight());
            g.drawImage(src, t, null);
        } finally {
            g.dispose();
        }
        return out;
    }

    /** Halves repeatedly, then does a final bilinear step; this avoids the aliasing of a single big downscale. */
    private static BufferedImage scaleDown(BufferedImage src, int maxEdge) {
        int longEdge = Math.max(src.getWidth(), src.getHeight());
        if (longEdge <= maxEdge) {
            return src;
        }
        double scale = (double) maxEdge / longEdge;
        int targetW = Math.max(1, (int) Math.round(src.getWidth() * scale));
        int targetH = Math.max(1, (int) Math.round(src.getHeight() * scale));
        BufferedImage current = src;
        while (current.getWidth() / 2 >= targetW && current.getHeight() / 2 >= targetH) {
            current = resize(current, current.getWidth() / 2, current.getHeight() / 2);
        }
        return resize(current, targetW, targetH);
    }

    private static BufferedImage resize(BufferedImage src, int w, int h) {
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(src, 0, 0, w, h, null);
        } finally {
            g.dispose();
        }
        return out;
    }

    private static byte[] encodeJpeg(BufferedImage image) {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ImageOutputStream out = ImageIO.createImageOutputStream(bytes)) {
            writer.setOutput(out);
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(JPEG_QUALITY);
            // No metadata is passed, so the output carries none.
            writer.write(null, new IIOImage(image, null, null), param);
        } catch (IOException e) {
            throw new IllegalStateException("JPEG encoding failed", e);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }

    private static ApiException invalid() {
        return new ApiException(ErrorCode.INVALID_IMAGE);
    }

    /** Minimal reader for the EXIF Orientation tag (0x0112) in a JPEG's APP1 segment. */
    static final class ExifOrientation {

        private ExifOrientation() {
        }

        static int read(byte[] d) {
            int i = 2; // skip SOI
            while (i + 4 <= d.length) {
                if ((d[i] & 0xFF) != 0xFF) {
                    return 1;
                }
                int marker = d[i + 1] & 0xFF;
                if (marker == 0xDA || marker == 0xD9) {
                    return 1; // start of image data: no more metadata segments
                }
                int length = ((d[i + 2] & 0xFF) << 8) | (d[i + 3] & 0xFF);
                if (length < 2 || i + 2 + length > d.length) {
                    return 1;
                }
                if (marker == 0xE1 && length >= 16 && d[i + 4] == 'E' && d[i + 5] == 'x' && d[i + 6] == 'i'
                        && d[i + 7] == 'f' && d[i + 8] == 0 && d[i + 9] == 0) {
                    return readTiff(d, i + 10, i + 2 + length);
                }
                i += 2 + length;
            }
            return 1;
        }

        private static int readTiff(byte[] d, int start, int end) {
            boolean little;
            if (d[start] == 'I' && d[start + 1] == 'I') {
                little = true;
            } else if (d[start] == 'M' && d[start + 1] == 'M') {
                little = false;
            } else {
                return 1;
            }
            long ifdOffset = u32(d, start + 4, little);
            if (ifdOffset < 8 || start + ifdOffset + 2 > end) {
                return 1;
            }
            int ifd = start + (int) ifdOffset;
            int entries = u16(d, ifd, little);
            for (int k = 0; k < entries; k++) {
                int entry = ifd + 2 + k * 12;
                if (entry + 12 > end) {
                    return 1;
                }
                if (u16(d, entry, little) == 0x0112) {
                    int value = u16(d, entry + 8, little);
                    return value >= 1 && value <= 8 ? value : 1;
                }
            }
            return 1;
        }

        private static int u16(byte[] d, int i, boolean little) {
            int a = d[i] & 0xFF;
            int b = d[i + 1] & 0xFF;
            return little ? (b << 8) | a : (a << 8) | b;
        }

        private static long u32(byte[] d, int i, boolean little) {
            long a = d[i] & 0xFF;
            long b = d[i + 1] & 0xFF;
            long c = d[i + 2] & 0xFF;
            long e = d[i + 3] & 0xFF;
            return little ? (e << 24) | (c << 16) | (b << 8) | a : (a << 24) | (b << 16) | (c << 8) | e;
        }
    }
}

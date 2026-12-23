package com.barkwalk.storage;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

// Décode, applique l'orientation EXIF, réduit à une taille compatible, puis ré-encode.
final class ImageSanitizer {
    static final int MAX_SIDE = 1600;
    static final int MAX_DECODE_SIDE = 12000;
    static final int CATALOG_THUMB_SIDE = 640;
    private static final float JPEG_QUALITY = 0.85f;

    private ImageSanitizer() {}

    static SanitizedImage sanitize(byte[] bytes, String detectedType) {
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            if (input == null) {
                throw bad("Fichier image illisible");
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw bad("Formats acceptés : JPEG, PNG");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width <= 0 || height <= 0 || width > MAX_DECODE_SIDE || height > MAX_DECODE_SIDE) {
                    throw bad("Image trop grande");
                }
                ImageReadParam param = reader.getDefaultReadParam();
                int subsample = subsampleFor(width, height, MAX_SIDE);
                if (subsample > 1) {
                    param.setSourceSubsampling(subsample, subsample, 0, 0);
                }
                BufferedImage decoded = reader.read(0, param);
                if (decoded == null) {
                    throw bad("Fichier image illisible");
                }
                int orientation = "image/jpeg".equals(detectedType) ? readExifOrientation(bytes) : 1;
                BufferedImage oriented = applyOrientation(decoded, orientation);
                BufferedImage compatible = fitWithin(oriented, MAX_SIDE);
                boolean png = "image/png".equals(detectedType);
                byte[] encoded = png ? writePng(compatible) : writeJpeg(compatible);
                return png
                        ? new SanitizedImage(encoded, "image/png", "png")
                        : new SanitizedImage(encoded, "image/jpeg", "jpg");
            } finally {
                reader.dispose();
            }
        } catch (ResponseStatusException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            throw bad("Fichier image illisible");
        }
    }

    private static byte[] writeJpeg(BufferedImage image) throws IOException {
        BufferedImage rgb = image;
        if (image.getType() != BufferedImage.TYPE_INT_RGB) {
            rgb = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = rgb.createGraphics();
            g.drawImage(image, 0, 0, null);
            g.dispose();
        }
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
        if (!writers.hasNext()) {
            throw new IOException("jpeg writer missing");
        }
        ImageWriter writer = writers.next();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ImageOutputStream ios = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(ios);
            ImageWriteParam param = writer.getDefaultWriteParam();
            if (param.canWriteCompressed()) {
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(JPEG_QUALITY);
            }
            writer.write(null, new IIOImage(rgb, null, null), param);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }

    private static byte[] writePng(BufferedImage image) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (!ImageIO.write(image, "png", out)) {
            throw new IOException("png writer missing");
        }
        return out.toByteArray();
    }

    static int readExifOrientation(byte[] jpeg) {
        if (jpeg == null || jpeg.length < 4 || (jpeg[0] & 0xFF) != 0xFF || (jpeg[1] & 0xFF) != 0xD8) {
            return 1;
        }
        int i = 2;
        while (i + 4 <= jpeg.length) {
            if ((jpeg[i] & 0xFF) != 0xFF) {
                break;
            }
            int marker = jpeg[i + 1] & 0xFF;
            if (marker == 0xDA || marker == 0xD9) {
                break;
            }
            int len = ((jpeg[i + 2] & 0xFF) << 8) | (jpeg[i + 3] & 0xFF);
            if (len < 2 || i + 2 + len > jpeg.length) {
                break;
            }
            if (marker == 0xE1 && len >= 8) {
                int start = i + 4;
                if (jpeg[start] == 'E'
                        && jpeg[start + 1] == 'x'
                        && jpeg[start + 2] == 'i'
                        && jpeg[start + 3] == 'f'
                        && jpeg[start + 4] == 0
                        && jpeg[start + 5] == 0) {
                    return parseOrientation(jpeg, start + 6, i + 2 + len);
                }
            }
            i += 2 + len;
        }
        return 1;
    }

    private static int parseOrientation(byte[] data, int tiff, int end) {
        if (tiff + 8 > end) {
            return 1;
        }
        boolean le = data[tiff] == 'I' && data[tiff + 1] == 'I';
        boolean be = data[tiff] == 'M' && data[tiff + 1] == 'M';
        if (!le && !be) {
            return 1;
        }
        int ifd = tiff + readInt(data, tiff + 4, le);
        if (ifd + 2 > end) {
            return 1;
        }
        int entries = readShort(data, ifd, le);
        for (int n = 0; n < entries; n++) {
            int entry = ifd + 2 + n * 12;
            if (entry + 12 > end) {
                break;
            }
            int tag = readShort(data, entry, le);
            if (tag == 0x0112) {
                int value = readShort(data, entry + 8, le);
                return value >= 1 && value <= 8 ? value : 1;
            }
        }
        return 1;
    }

    private static int readShort(byte[] data, int offset, boolean le) {
        int a = data[offset] & 0xFF;
        int b = data[offset + 1] & 0xFF;
        return le ? (b << 8) | a : (a << 8) | b;
    }

    private static int readInt(byte[] data, int offset, boolean le) {
        int a = data[offset] & 0xFF;
        int b = data[offset + 1] & 0xFF;
        int c = data[offset + 2] & 0xFF;
        int d = data[offset + 3] & 0xFF;
        return le ? (d << 24) | (c << 16) | (b << 8) | a : (a << 24) | (b << 16) | (c << 8) | d;
    }

    static BufferedImage applyOrientation(BufferedImage src, int orientation) {
        if (orientation <= 1 || orientation > 8) {
            return src;
        }
        int w = src.getWidth();
        int h = src.getHeight();
        AffineTransform tx = new AffineTransform();
        int outW = w;
        int outH = h;
        switch (orientation) {
            case 2 -> {
                tx.scale(-1, 1);
                tx.translate(-w, 0);
            }
            case 3 -> {
                tx.translate(w, h);
                tx.rotate(Math.PI);
            }
            case 4 -> {
                tx.scale(1, -1);
                tx.translate(0, -h);
            }
            case 5 -> {
                outW = h;
                outH = w;
                tx.rotate(Math.PI / 2);
                tx.scale(1, -1);
            }
            case 6 -> {
                outW = h;
                outH = w;
                tx.translate(h, 0);
                tx.rotate(Math.PI / 2);
            }
            case 7 -> {
                outW = h;
                outH = w;
                tx.scale(-1, 1);
                tx.translate(-h, 0);
                tx.translate(0, w);
                tx.rotate(3 * Math.PI / 2);
            }
            case 8 -> {
                outW = h;
                outH = w;
                tx.translate(0, w);
                tx.rotate(3 * Math.PI / 2);
            }
            default -> {
                return src;
            }
        }
        BufferedImage dst = new BufferedImage(outW, outH, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = dst.createGraphics();
        g.drawImage(src, tx, null);
        g.dispose();
        return dst;
    }

    static SanitizedImage thumbnail(byte[] bytes, String detectedType, int maxSide) {
        SanitizedImage sanitized = sanitize(bytes, detectedType);
        if (maxSide <= 0 || maxSide >= MAX_SIDE) {
            return sanitized;
        }
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(sanitized.bytes()))) {
            if (input == null) {
                return sanitized;
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                return sanitized;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                BufferedImage decoded = reader.read(0);
                if (decoded == null) {
                    return sanitized;
                }
                BufferedImage fitted = fitWithin(decoded, maxSide);
                if (fitted.getWidth() == decoded.getWidth() && fitted.getHeight() == decoded.getHeight()) {
                    return sanitized;
                }
                boolean png = "image/png".equals(sanitized.contentType());
                byte[] encoded = png ? writePng(fitted) : writeJpeg(fitted);
                return png
                        ? new SanitizedImage(encoded, "image/png", "png")
                        : new SanitizedImage(encoded, "image/jpeg", "jpg");
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException e) {
            return sanitized;
        }
    }

    static int clampThumbSide(Integer requested) {
        if (requested == null || requested <= 0) {
            return MAX_SIDE;
        }
        int[] allowed = {160, 320, 640, 1024, 1600};
        for (int side : allowed) {
            if (requested <= side) {
                return side;
            }
        }
        return MAX_SIDE;
    }

    private static int subsampleFor(int width, int height, int maxSide) {
        int subsample = 1;
        int longest = Math.max(width, height);
        while (longest / (subsample * 2) >= maxSide) {
            subsample *= 2;
        }
        return subsample;
    }

    static BufferedImage fitWithin(BufferedImage src, int maxSide) {
        int width = src.getWidth();
        int height = src.getHeight();
        int longest = Math.max(width, height);
        if (longest <= maxSide) {
            return src;
        }
        double scale = (double) maxSide / (double) longest;
        int nextW = Math.max(1, (int) Math.round(width * scale));
        int nextH = Math.max(1, (int) Math.round(height * scale));
        BufferedImage dst = new BufferedImage(nextW, nextH, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = dst.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(src, 0, 0, nextW, nextH, null);
        g.dispose();
        return dst;
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    record SanitizedImage(byte[] bytes, String contentType, String extension) {}
}

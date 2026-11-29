package com.demarket.common.storage;

import com.demarket.common.config.AppProperties;
import com.demarket.common.exception.ApiException;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/**
 * Validates uploaded files by content (magic numbers, not the client-supplied type) and re-encodes images as
 * optimised JPEGs, which also strips metadata and any embedded payloads.
 */
@Component
public class ImageProcessor {

    private final AppProperties props;

    public ImageProcessor(AppProperties props) {
        this.props = props;
    }

    public byte[] readBytes(MultipartFile file, long maxBytes) {
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest("EMPTY_FILE", "No file was uploaded.");
        }
        if (file.getSize() > maxBytes) {
            throw new ApiException(org.springframework.http.HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE",
                    "The file is larger than " + (maxBytes / (1024 * 1024)) + " MB.");
        }
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw ApiException.badRequest("UNREADABLE_FILE", "The uploaded file could not be read.");
        }
    }

    public boolean isJpeg(byte[] b) {
        return b.length > 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF;
    }

    public boolean isPng(byte[] b) {
        return b.length > 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G';
    }

    public boolean isPdf(byte[] b) {
        return b.length > 5 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F' && b[4] == '-';
    }

    /** Returns a resized, re-encoded JPEG. */
    public byte[] optimiseImage(MultipartFile file) {
        byte[] raw = readBytes(file, props.getStorage().getMaxImageBytes());
        if (!isJpeg(raw) && !isPng(raw)) {
            throw ApiException.badRequest("UNSUPPORTED_IMAGE", "Only JPEG and PNG images are allowed.");
        }
        try {
            BufferedImage src = ImageIO.read(new ByteArrayInputStream(raw));
            if (src == null || src.getWidth() < 50 || src.getHeight() < 50) {
                throw ApiException.badRequest("INVALID_IMAGE", "The image is invalid or too small.");
            }
            if ((long) src.getWidth() * src.getHeight() > 60_000_000L) {
                throw ApiException.badRequest("INVALID_IMAGE", "The image dimensions are too large.");
            }
            int max = props.getStorage().getMaxImageDimension();
            double scale = Math.min(1.0, (double) max / Math.max(src.getWidth(), src.getHeight()));
            int w = Math.max(1, (int) Math.round(src.getWidth() * scale));
            int h = Math.max(1, (int) Math.round(src.getHeight() * scale));

            BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = out.createGraphics();
            try {
                g.setColor(Color.WHITE);
                g.fillRect(0, 0, w, h);
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                g.drawImage(src, 0, 0, w, h, null);
            } finally {
                g.dispose();
            }
            return encodeJpeg(out, 0.82f);
        } catch (IOException e) {
            throw ApiException.badRequest("INVALID_IMAGE", "The image could not be processed.");
        }
    }

    private static byte[] encodeJpeg(BufferedImage image, float quality) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        try (ByteArrayOutputStream bos = new ByteArrayOutputStream();
             MemoryCacheImageOutputStream ios = new MemoryCacheImageOutputStream(bos)) {
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(quality);
            writer.setOutput(ios);
            writer.write(null, new IIOImage(image, null, null), param);
            ios.flush();
            return bos.toByteArray();
        } finally {
            writer.dispose();
        }
    }
}

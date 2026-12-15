package com.fix.fixnow.service;

import com.fix.fixnow.exception.BadRequestException;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public final class PhotoUploads {
    private PhotoUploads() {}

    public static List<byte[]> read(List<MultipartFile> files) {
        List<byte[]> result = new ArrayList<>();
        if (files == null) return result;
        if (files.size() > 4) throw new BadRequestException("Choose up to four photos.");
        for (MultipartFile file : files) {
            if (file.isEmpty() && "".equals(file.getOriginalFilename())) continue;
            if (file.getSize() > 5 * 1024 * 1024) throw new BadRequestException("Each photo must be 5 MB or smaller.");
            try {
                result.add(normalize(file));
            } catch (IOException | IllegalArgumentException e) {
                throw new BadRequestException("Choose a readable JPEG or PNG photo up to 24 megapixels.");
            }
        }
        return result;
    }

    // Inspect the actual image before decoding. Store only resized pixels, without names or EXIF data.
    private static byte[] normalize(MultipartFile file) throws IOException {
        try (var stream = file.getInputStream(); var input = new MemoryCacheImageInputStream(stream)) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IOException();
            var reader = readers.next();
            try {
                String format = reader.getFormatName();
                if (!"JPEG".equalsIgnoreCase(format) && !"PNG".equalsIgnoreCase(format)) throw new IOException();
                reader.setInput(input, true, true);
                int w = reader.getWidth(0), h = reader.getHeight(0);
                if ((long) w * h > 24_000_000L || Math.max(w, h) > 12000) throw new IOException();
                int sample = Math.max(1, Math.max(w, h) / 1600);
                var params = reader.getDefaultReadParam();
                params.setSourceSubsampling(sample, sample, 0, 0);
                BufferedImage source = reader.read(0, params);
                double scale = Math.min(1.0, 1600.0 / Math.max(w, h));
                var image = new BufferedImage(Math.max(1, (int)(w * scale)), Math.max(1, (int)(h * scale)),
                        BufferedImage.TYPE_INT_RGB);
                var graphics = image.createGraphics();
                try {
                    graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    graphics.drawImage(source, 0, 0, image.getWidth(), image.getHeight(), Color.WHITE, null);
                } finally {
                    graphics.dispose();
                }
                var output = new ByteArrayOutputStream();
                if (!ImageIO.write(image, "jpeg", output)) throw new IOException();
                return output.toByteArray();
            } finally {
                reader.dispose();
            }
        }
    }
}

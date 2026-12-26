package com.example.inventory.infrastructure.images;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Iterator;
import java.util.concurrent.locks.ReentrantLock;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;

import org.springframework.core.io.InputStreamSource;
import org.springframework.stereotype.Component;

import com.example.inventory.application.ports.PhotoProcessor;

import net.coobird.thumbnailator.Thumbnails;

/** Works on one picture at a time, because a decoded one needs up to about 200 MB of memory. */
@Component
public class ThumbnailatorPhotoProcessor implements PhotoProcessor {

    static final int SMALL_SIDE = 480;
    static final int LARGE_SIDE = 1200;
    private static final long MAX_PIXELS = 25_000_000;
    private static final double JPEG_QUALITY = 0.85;

    private final ReentrantLock oneAtATime = new ReentrantLock();

    @Override
    public Photo process(InputStreamSource upload) {
        oneAtATime.lock();
        try {
            byte[] file = read(upload);
            requireJpegOrPng(file);
            return makeBothSizes(file);
        } finally {
            oneAtATime.unlock();
        }
    }

    private static byte[] read(InputStreamSource upload) {
        try (InputStream in = upload.getInputStream()) {
            return in.readAllBytes();
        } catch (IOException ex) {
            throw new UncheckedIOException("Cannot read the upload", ex);
        }
    }

    private static void requireJpegOrPng(byte[] file) {
        if (!startsWith(file, 0xFF, 0xD8, 0xFF) && !startsWith(file, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)) {
            throw new IllegalArgumentException("The photo must be a JPEG or PNG file");
        }
    }

    private static boolean startsWith(byte[] file, int... signature) {
        if (file.length < signature.length) {
            return false;
        }
        for (int i = 0; i < signature.length; i++) {
            if ((file[i] & 0xFF) != signature[i]) {
                return false;
            }
        }
        return true;
    }

    /** Image readers throw all kinds of exceptions for damaged files, not only IOException. */
    private static Photo makeBothSizes(byte[] file) {
        long pixels;
        int longerSide;
        try (MemoryCacheImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(file))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                pixels = (long) reader.getWidth(0) * reader.getHeight(0);
                longerSide = Math.max(reader.getWidth(0), reader.getHeight(0));
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException ex) {
            throw damaged(ex);
        }
        if (pixels > MAX_PIXELS) {
            throw new IllegalArgumentException("The photo has more than 25 megapixels");
        }

        try {
            BufferedImage large = onWhite(resize(Thumbnails.of(new ByteArrayInputStream(file)), longerSide, LARGE_SIDE));
            BufferedImage small = onWhite(resize(Thumbnails.of(large), longerSide, SMALL_SIDE));
            return new Photo(jpeg(small), jpeg(large));
        } catch (IOException | RuntimeException ex) {
            throw damaged(ex);
        }
    }

    private static IllegalArgumentException damaged(Exception cause) {
        return new IllegalArgumentException("The photo is damaged or of an unusual kind and cannot be read", cause);
    }

    /** Thumbnailator would enlarge a smaller picture, so the target is never larger than the original. */
    private static BufferedImage resize(Thumbnails.Builder<?> picture, int longerSide, int target)
            throws IOException {
        int side = Math.min(longerSide, target);
        return picture.size(side, side).imageType(BufferedImage.TYPE_INT_ARGB).asBufferedImage();
    }

    /** JPEG has no transparency, and without this it would turn black. */
    private static BufferedImage onWhite(BufferedImage image) {
        BufferedImage result = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = result.createGraphics();
        graphics.drawImage(image, 0, 0, Color.WHITE, null);
        graphics.dispose();
        return result;
    }

    private static byte[] jpeg(BufferedImage image) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Thumbnails.of(image).scale(1).outputFormat("jpg").outputQuality(JPEG_QUALITY).toOutputStream(out);
        return out.toByteArray();
    }
}

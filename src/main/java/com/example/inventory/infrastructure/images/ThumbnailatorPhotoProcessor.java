package com.example.inventory.infrastructure.images;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.awt.image.Raster;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;

import org.springframework.core.io.InputStreamSource;
import org.springframework.stereotype.Component;

import com.example.inventory.application.ports.PhotoProcessor;

import net.coobird.thumbnailator.Thumbnails;

/** Works on one picture at a time, because the largest ones need up to about 400 MB of memory. */
@Component
public class ThumbnailatorPhotoProcessor implements PhotoProcessor {

    static final int SMALL_SIDE = 480;
    static final int LARGE_SIDE = 1200;
    private static final long MAX_PIXELS = 25_000_000;
    private static final double JPEG_QUALITY = 0.85;
    /** Usual files have about ten. Each one can cost a quarter of a second. */
    private static final int MAX_JPEG_SCANS = 50;
    private static final int START_OF_SCAN = 0xDA;
    private static final int END_OF_IMAGE = 0xD9;

    private final ReentrantLock oneAtATime = new ReentrantLock();

    private final Duration patience;

    public ThumbnailatorPhotoProcessor() {
        this(Duration.ofSeconds(30));
    }

    ThumbnailatorPhotoProcessor(Duration patience) {
        this.patience = patience;
    }

    @Override
    public Photo process(InputStreamSource upload) {
        waitForTurn();
        try {
            byte[] file = read(upload);
            boolean jpeg = startsWith(file, 0xFF, 0xD8, 0xFF);
            if (!jpeg && !startsWith(file, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)) {
                throw new IllegalArgumentException("The photo must be a JPEG or PNG file");
            }
            return makeBothSizes(file, jpeg);
        } finally {
            oneAtATime.unlock();
        }
    }

    private void waitForTurn() {
        boolean myTurn = false;
        try {
            myTurn = oneAtATime.tryLock(patience.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
        if (!myTurn) {
            throw new IllegalStateException("The server is busy with other photos. Try again in a minute");
        }
    }

    private static byte[] read(InputStreamSource upload) {
        try (InputStream in = upload.getInputStream()) {
            return in.readAllBytes();
        } catch (IOException ex) {
            throw new UncheckedIOException("Cannot read the upload", ex);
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
    private static Photo makeBothSizes(byte[] file, boolean jpeg) {
        try (MemoryCacheImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(file))) {
            ImageReader reader = ImageIO.getImageReaders(in).next();
            try {
                // Without the metadata, because a hidden text in a small PNG can unpack to gigabytes
                reader.setInput(in, true, true);
                int longerSide = Math.max(reader.getWidth(0), reader.getHeight(0));
                if ((long) reader.getWidth(0) * reader.getHeight(0) > MAX_PIXELS) {
                    throw new TooLargeException();
                }
                if (jpeg) {
                    requireCompleteJpeg(file);
                }
                // From the file, Thumbnailator also turns a JPEG upright
                Thumbnails.Builder<?> picture = jpeg
                        ? Thumbnails.of(new ByteArrayInputStream(file))
                        : Thumbnails.of(withExactGrays(reader.read(0)));
                BufferedImage large = onWhite(resize(picture, longerSide, LARGE_SIDE));
                BufferedImage small = onWhite(resize(Thumbnails.of(large), longerSide, SMALL_SIDE));
                return new Photo(jpeg(small), jpeg(large));
            } finally {
                reader.dispose();
            }
        } catch (TooLargeException ex) {
            throw new IllegalArgumentException("The photo has more than 25 megapixels");
        } catch (IOException | RuntimeException ex) {
            throw damaged(ex);
        }
    }

    private static final class TooLargeException extends RuntimeException {
    }

    /**
     * Java's reader fills the rest of a cut-off JPEG with gray and goes through the whole picture once per scan, so both
     * are checked here. Between the scans, markers follow the data directly; all other blocks tell their length.
     */
    private static void requireCompleteJpeg(byte[] file) throws IOException {
        int scans = 0;
        int position = 2;
        while (position + 1 < file.length) {
            int marker = file[position + 1] & 0xFF;
            if ((file[position] & 0xFF) != 0xFF || marker == 0xFF) {
                position++;
            } else if (marker == END_OF_IMAGE) {
                return;
            } else if (marker <= 0x01 || marker >= 0xD0 && marker <= 0xD8) {
                position += 2;
            } else {
                if (marker == START_OF_SCAN && ++scans > MAX_JPEG_SCANS) {
                    throw new IOException("More than " + MAX_JPEG_SCANS + " scans");
                }
                if (position + 3 >= file.length) {
                    break;
                }
                position += 2 + ((file[position + 2] & 0xFF) << 8 | file[position + 3] & 0xFF);
            }
        }
        throw new IOException("The end is missing");
    }

    /** Java draws gray pictures with transparency too bright, so their values are copied as they are. */
    private static BufferedImage withExactGrays(BufferedImage image) {
        Raster raster = image.getRaster();
        if (raster.getNumBands() != 2) {
            return image;
        }
        int shift = raster.getSampleModel().getSampleSize(0) - 8;
        int width = image.getWidth();
        BufferedImage result = new BufferedImage(width, image.getHeight(), BufferedImage.TYPE_INT_ARGB);
        int[] samples = new int[2 * width];
        int[] colors = new int[width];
        for (int y = 0; y < image.getHeight(); y++) {
            raster.getPixels(0, y, width, 1, samples);
            for (int x = 0; x < width; x++) {
                colors[x] = (samples[2 * x + 1] >> shift) << 24 | (samples[2 * x] >> shift) * 0x010101;
            }
            result.setRGB(0, y, width, 1, colors, 0, width);
        }
        return result;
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

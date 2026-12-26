package com.example.inventory;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Random;
import java.util.zip.CRC32;
import java.util.zip.Deflater;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;

/** Pictures for tests, made on the spot. */
public final class TestPictures {

    private TestPictures() {
    }

    public static byte[] jpeg(int width, int height) {
        return encode(plain(width, height, BufferedImage.TYPE_INT_RGB, Color.BLUE), "jpg");
    }

    public static byte[] png(int width, int height, Color color) {
        return encode(plain(width, height, BufferedImage.TYPE_INT_ARGB, color), "png");
    }

    public static byte[] encode(BufferedImage image, String format) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            if (!ImageIO.write(image, format, out)) {
                throw new IllegalArgumentException("Cannot write " + format);
            }
            return out.toByteArray();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    public static BufferedImage decode(byte[] file) {
        try {
            return ImageIO.read(new ByteArrayInputStream(file));
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /** The left half is red and the right half blue, as the camera stored it. The phone was held sideways. */
    public static byte[] sidewaysJpeg(int width, int height, String hiddenText) {
        BufferedImage image = plain(width, height, BufferedImage.TYPE_INT_RGB, Color.BLUE);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(Color.RED);
        graphics.fillRect(0, 0, width / 2, height);
        graphics.dispose();
        return withExif(encode(image, "jpg"), hiddenText);
    }

    /** Only the start of a PNG file, which claims a size that it does not have. */
    public static byte[] pngHeader(int width, int height) {
        byte[] type = "IHDR".getBytes(StandardCharsets.US_ASCII);
        ByteBuffer header = ByteBuffer.allocate(33);
        header.put(new byte[] { (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n' }).putInt(13).put(type)
                .putInt(width).putInt(height).put(new byte[] { 8, 2, 0, 0, 0 });
        CRC32 checksum = new CRC32();
        checksum.update(header.array(), 12, 17);
        return header.putInt((int) checksum.getValue()).array();
    }

    /** Fine detail, so that the file is large and has data for every part of the picture. */
    public static byte[] noisyJpeg(int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Random random = new Random(1);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                image.setRGB(x, y, random.nextInt(0x1000000));
            }
        }
        return encode(image, "jpg");
    }

    /** A progressive JPEG that repeats its last scan. The reader goes through the whole picture for each one. */
    public static byte[] jpegThatRepeatsItself(int scans) {
        byte[] jpeg = progressiveJpeg();
        int start = jpeg.length - 2;
        while ((jpeg[start] & 0xFF) != 0xFF || (jpeg[start + 1] & 0xFF) != 0xDA) {
            start--;
        }
        int length = jpeg.length - 2 - start;
        ByteBuffer file = ByteBuffer.allocate(jpeg.length + (scans - 1) * length);
        file.put(jpeg, 0, start);
        for (int i = 0; i < scans; i++) {
            file.put(jpeg, start, length);
        }
        return file.put(jpeg, jpeg.length - 2, 2).array();
    }

    private static byte[] progressiveJpeg() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpg").next();
        try (ImageOutputStream target = ImageIO.createImageOutputStream(out)) {
            ImageWriteParam progressive = writer.getDefaultWriteParam();
            progressive.setProgressiveMode(ImageWriteParam.MODE_DEFAULT);
            writer.setOutput(target);
            writer.write(null, new IIOImage(plain(16, 16, BufferedImage.TYPE_INT_RGB, Color.BLUE), null, null),
                    progressive);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }

    /** A small file with a hidden text that takes more than 2 GB when unpacked. */
    public static byte[] pngWithHugeText() {
        byte[] block = new byte[4096];
        Deflater deflater = new Deflater(9, true);
        deflater.setInput(new byte[1 << 20]);
        int length = deflater.deflate(block, 0, block.length, Deflater.FULL_FLUSH);
        deflater.end();

        ByteBuffer chunk = ByteBuffer.allocate(4 + 9 + 2 + 2200 * length);
        chunk.put("zTXtComment\0\0".getBytes(StandardCharsets.US_ASCII)).put(new byte[] { 0x78, (byte) 0xDA });
        for (int i = 0; i < 2200; i++) {
            chunk.put(block, 0, length);
        }
        CRC32 checksum = new CRC32();
        checksum.update(chunk.array());

        byte[] png = png(600, 600, Color.GREEN);
        ByteBuffer file = ByteBuffer.allocate(png.length + 8 + chunk.capacity());
        file.put(png, 0, 33).putInt(chunk.capacity() - 4).put(chunk.array()).putInt((int) checksum.getValue());
        return file.put(png, 33, png.length - 33).array();
    }

    private static BufferedImage plain(int width, int height, int type, Color color) {
        BufferedImage image = new BufferedImage(width, height, type);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(color);
        graphics.fillRect(0, 0, width, height);
        graphics.dispose();
        return image;
    }

    /** Adds a description, as cameras add the place, and orientation 6: to be turned 90 degrees clockwise. */
    private static byte[] withExif(byte[] jpeg, String description) {
        byte[] text = (description + "\0").getBytes(StandardCharsets.US_ASCII);
        ByteBuffer tiff = ByteBuffer.allocate(38 + text.length);
        tiff.put(new byte[] { 'M', 'M' }).putShort((short) 42).putInt(8).putShort((short) 2);
        tiff.putShort((short) 0x010E).putShort((short) 2).putInt(text.length).putInt(38);
        tiff.putShort((short) 0x0112).putShort((short) 3).putInt(1).putShort((short) 6).putShort((short) 0);
        tiff.putInt(0).put(text);

        ByteBuffer file = ByteBuffer.allocate(jpeg.length + 10 + tiff.capacity());
        file.put(jpeg, 0, 2).putShort((short) 0xFFE1).putShort((short) (8 + tiff.capacity()));
        file.put("Exif\0\0".getBytes(StandardCharsets.US_ASCII)).put(tiff.array());
        return file.put(jpeg, 2, jpeg.length - 2).array();
    }
}

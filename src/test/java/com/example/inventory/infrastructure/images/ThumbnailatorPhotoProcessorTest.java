package com.example.inventory.infrastructure.images;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.within;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.awt.Color;
import java.awt.Transparency;
import java.awt.color.ColorSpace;
import java.awt.image.BufferedImage;
import java.awt.image.ComponentColorModel;
import java.awt.image.DataBuffer;
import java.awt.image.WritableRaster;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ByteArrayResource;

import com.example.inventory.TestPictures;
import com.example.inventory.application.ports.PhotoProcessor.Photo;

class ThumbnailatorPhotoProcessorTest {

    private final ThumbnailatorPhotoProcessor processor = new ThumbnailatorPhotoProcessor();

    @ParameterizedTest
    @CsvSource({
            "2000, 1000, 480, 240, 1200, 600",
            "1000, 2000, 240, 480, 600, 1200",
            "1200, 1200, 480, 480, 1200, 1200",
            "800, 600, 480, 360, 800, 600",
            // Smaller ones are not enlarged
            "300, 200, 300, 200, 300, 200",
            "1, 1, 1, 1, 1, 1",
            // The short side never disappears
            "3000, 2, 480, 1, 1200, 1" })
    void makesASmallAndALargePicture(int width, int height, int smallWidth, int smallHeight, int largeWidth,
            int largeHeight) {
        Photo photo = process(TestPictures.jpeg(width, height));

        assertSize(photo.small(), smallWidth, smallHeight);
        assertSize(photo.large(), largeWidth, largeHeight);
    }

    @Test
    void aPngBecomesAJpeg() {
        Photo photo = process(TestPictures.png(600, 600, Color.GREEN));

        for (byte[] file : new byte[][] { photo.small(), photo.large() }) {
            assertThat(file).startsWith(0xFF, 0xD8, 0xFF);
            assertColor(TestPictures.decode(file), 100, 100, Color.GREEN);
        }
    }

    @Test
    void transparentAreasBecomeWhite() {
        Photo photo = process(TestPictures.png(600, 600, new Color(0, 0, 0, 0)));

        assertColor(TestPictures.decode(photo.small()), 100, 100, Color.WHITE);
        assertColor(TestPictures.decode(photo.large()), 100, 100, Color.WHITE);
    }

    @Test
    void grayPicturesKeepTheirBrightness() {
        BufferedImage gray = new BufferedImage(600, 600, BufferedImage.TYPE_BYTE_GRAY);
        for (int y = 0; y < 600; y++) {
            for (int x = 0; x < 600; x++) {
                gray.getRaster().setSample(x, y, 0, 100);
            }
        }

        for (String format : new String[] { "jpg", "png" }) {
            assertColor(TestPictures.decode(process(TestPictures.encode(gray, format)).small()), 100, 100,
                    new Color(100, 100, 100));
        }
    }

    /** Java draws gray pictures with transparency too bright. */
    @ParameterizedTest
    @ValueSource(ints = { DataBuffer.TYPE_BYTE, DataBuffer.TYPE_USHORT })
    void grayPicturesWithTransparencyKeepTheirBrightness(int sampleType) {
        ComponentColorModel colors = new ComponentColorModel(ColorSpace.getInstance(ColorSpace.CS_GRAY), true, false,
                Transparency.TRANSLUCENT, sampleType);
        WritableRaster raster = colors.createCompatibleWritableRaster(600, 600);
        int unit = sampleType == DataBuffer.TYPE_BYTE ? 1 : 257;
        for (int y = 0; y < 600; y++) {
            for (int x = 0; x < 600; x++) {
                raster.setSample(x, y, 0, 60 * unit);
                raster.setSample(x, y, 1, x < 300 ? 255 * unit : 0);
            }
        }
        byte[] png = TestPictures.encode(new BufferedImage(colors, raster, false, null), "png");

        BufferedImage large = TestPictures.decode(process(png).large());

        assertColor(large, 100, 100, new Color(60, 60, 60));
        assertColor(large, 500, 100, Color.WHITE);
    }

    @Test
    void aSidewaysPictureIsTurnedUpright() {
        Photo photo = process(TestPictures.sidewaysJpeg(800, 400, "none"));

        assertSize(photo.small(), 240, 480);
        assertSize(photo.large(), 400, 800);
        BufferedImage large = TestPictures.decode(photo.large());
        assertColor(large, 200, 100, Color.RED);
        assertColor(large, 200, 700, Color.BLUE);
    }

    @Test
    void hiddenDataIsGone() {
        String place = "Tahrir Square 30.0444 N";
        byte[] upload = TestPictures.sidewaysJpeg(800, 400, place);
        assertThat(new String(upload, StandardCharsets.ISO_8859_1)).contains(place);

        Photo photo = process(upload);

        for (byte[] file : new byte[][] { photo.small(), photo.large() }) {
            assertThat(new String(file, StandardCharsets.ISO_8859_1)).doesNotContain(place).doesNotContain("Exif");
        }
    }

    @Test
    void onlyJpegAndPngAreAccepted() {
        BufferedImage image = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);

        assertRefused(TestPictures.encode(image, "gif"), "JPEG or PNG");
        assertRefused(TestPictures.encode(image, "bmp"), "JPEG or PNG");
        assertRefused("<svg xmlns='http://www.w3.org/2000/svg'/>".getBytes(StandardCharsets.UTF_8), "JPEG or PNG");
        assertRefused(new byte[0], "JPEG or PNG");
    }

    /** The file ends after its header, so any attempt to decode it would fail with another message. */
    @Test
    void morethan25MegapixelsAreRefusedBeforeDecoding() {
        assertRefused(TestPictures.pngHeader(5001, 5000), "25 megapixels");
        assertRefused(TestPictures.pngHeader(Integer.MAX_VALUE, Integer.MAX_VALUE), "25 megapixels");
        assertRefused(TestPictures.pngHeader(5000, 5000), "damaged");
    }

    @Test
    void damagedPicturesAreRefused() {
        byte[] png = TestPictures.png(600, 600, Color.GREEN);
        byte[] jpeg = TestPictures.jpeg(600, 600);

        assertRefused(Arrays.copyOf(png, png.length / 2), "damaged");
        assertRefused(Arrays.copyOf(png, 20), "damaged");
        assertRefused(Arrays.copyOf(jpeg, 4), "damaged");
        assertRefused(Arrays.copyOf(jpeg, 200), "damaged");
    }

    @Test
    void aHalfUploadedJpegIsRefused() {
        byte[] jpeg = TestPictures.noisyJpeg(600, 600);

        assertRefused(Arrays.copyOf(jpeg, jpeg.length / 2), "damaged");
        // Some phones add more data after the picture
        assertSize(process(Arrays.copyOf(jpeg, jpeg.length + 1000)).large(), 600, 600);
    }

    @Test
    void aJpegThatKeepsTheReaderBusyIsRefused() {
        assertSize(process(TestPictures.jpegThatRepeatsItself(10)).large(), 16, 16);
        assertRefused(TestPictures.jpegThatRepeatsItself(60), "unusual");
    }

    @Test
    void hugeHiddenTextIsNotUnpacked() {
        assertSize(process(TestPictures.pngWithHugeText()).large(), 600, 600);
    }

    @Test
    void anUploadDoesNotWaitForeverForAnotherOne() throws Exception {
        var impatient = new ThumbnailatorPhotoProcessor(Duration.ofMillis(50));
        var started = new CountDownLatch(1);
        var finish = new CountDownLatch(1);
        byte[] picture = TestPictures.jpeg(10, 10);
        try (var executor = Executors.newSingleThreadExecutor()) {
            var first = executor.submit(() -> impatient.process(() -> {
                started.countDown();
                try {
                    finish.await(20, TimeUnit.SECONDS);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
                return new ByteArrayInputStream(picture);
            }));
            try {
                assertThat(started.await(20, TimeUnit.SECONDS)).isTrue();
                assertTimeoutPreemptively(Duration.ofSeconds(5), () -> assertThatIllegalStateException()
                        .isThrownBy(() -> impatient.process(new ByteArrayResource(picture)))
                        .withMessageContaining("Try again"));
            } finally {
                finish.countDown();
            }
            assertSize(first.get().large(), 10, 10);
        }
        assertSize(impatient.process(new ByteArrayResource(picture)).large(), 10, 10);
    }

    private Photo process(byte[] upload) {
        return processor.process(new ByteArrayResource(upload));
    }

    private void assertRefused(byte[] upload, String reason) {
        assertThatIllegalArgumentException().isThrownBy(() -> process(upload)).withMessageContaining(reason);
    }

    private static void assertSize(byte[] file, int width, int height) {
        BufferedImage image = TestPictures.decode(file);
        assertThat(new int[] { image.getWidth(), image.getHeight() }).containsExactly(width, height);
    }

    private static void assertColor(BufferedImage image, int x, int y, Color expected) {
        Color color = new Color(image.getRGB(x, y));
        assertThat(color.getRed()).as("red").isCloseTo(expected.getRed(), within(6));
        assertThat(color.getGreen()).as("green").isCloseTo(expected.getGreen(), within(6));
        assertThat(color.getBlue()).as("blue").isCloseTo(expected.getBlue(), within(6));
    }
}

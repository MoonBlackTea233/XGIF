import io.github.xgif.GifEncoder;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Random;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.MemoryCacheImageInputStream;

/** Standalone JVM tests. The JDK's ImageIO GIF reader independently decodes each frame. */
public final class GifEncoderTest {
    public static void main(String[] args) throws Exception {
        checkLifecycle();
        roundTrip(1, 1, new int[][] {{0x00112233}, {0xffabcdef}}, 0);
        roundTrip(3, 1, new int[][] {{0, 1, 0}}, 0); // final LZW code-width change

        // Cross local palette sizes, code-width changes, sub-blocks and dictionary resets.
        Random random = new Random(173);
        int[] colors = {1, 2, 3, 4, 5, 16, 17, 64, 128, 129, 255, 256};
        int[][] indexed = new int[colors.length][320 * 180];
        for (int i = 0; i < indexed.length; i++) {
            for (int j = 0; j < indexed[i].length; j++) {
                indexed[i][j] = 0xffaabb00 | random.nextInt(colors[i]);
            }
        }
        roundTrip(320, 180, indexed, 0);

        // More than 256 distinct colors in a single histogram bin, then a full gradient.
        int[][] rich = new int[3][256 * 256];
        for (int i = 0; i < rich[0].length; i++) {
            rich[0][i] = (i & 7) << 16 | ((i >> 3) & 7) << 8 | ((i >> 6) & 7);
            rich[1][i] = (i << 8) | (((i >> 8) + (i & 255)) >> 1);
            rich[2][i] = random.nextInt();
        }
        roundTrip(256, 256, rich, 14);
        System.out.println("GifEncoderTest passed");
    }

    private static void checkLifecycle() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            new GifEncoder(out, 0, 2);
            throw new AssertionError("Accepted zero width");
        } catch (IllegalArgumentException expected) {
            check(out.size() == 0, "Bad dimensions wrote a header");
        }
        GifEncoder encoder = new GifEncoder(out, 1, 1);
        try {
            encoder.finish();
            throw new AssertionError("Accepted empty animation");
        } catch (IllegalStateException expected) { }
        try {
            encoder.addFrame(new int[2], 3);
            throw new AssertionError("Accepted mismatched pixel count");
        } catch (IllegalArgumentException expected) { }
        try {
            encoder.addFrame(new int[1], 65536);
            throw new AssertionError("Accepted oversized frame delay");
        } catch (IllegalArgumentException expected) { }
        encoder.addFrame(new int[1], 65535);
        encoder.finish();
        int size = out.size();
        encoder.finish();
        check(out.size() == size, "Repeated finish appended data");
        try {
            encoder.addFrame(new int[1], 1);
            throw new AssertionError("Accepted a frame after finish");
        } catch (IllegalStateException expected) { }
    }

    private static void roundTrip(int w, int h, int[][] frames, double maxRms) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        GifEncoder encoder = new GifEncoder(out, w, h);
        for (int i = 0; i < frames.length; i++) encoder.addFrame(frames[i], 5 + i);
        encoder.finish();
        byte[] bytes = out.toByteArray();
        check("GIF89a".equals(new String(bytes, 0, 6, StandardCharsets.US_ASCII)), "Header");
        check(bytes[bytes.length - 1] == 0x3b, "Trailer");
        ImageReader reader = ImageIO.getImageReadersByFormatName("gif").next();
        try (MemoryCacheImageInputStream in =
                     new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            reader.setInput(in);
            check(reader.getNumImages(true) == frames.length, "Frame count");
            for (int i = 0; i < frames.length; i++) {
                BufferedImage decoded = reader.read(i);
                check(decoded.getWidth() == w && decoded.getHeight() == h, "Dimensions");
                IIOMetadata meta = reader.getImageMetadata(i);
                IIOMetadataNode tree = (IIOMetadataNode) meta.getAsTree(meta.getNativeMetadataFormatName());
                IIOMetadataNode control = (IIOMetadataNode) tree.getElementsByTagName("GraphicControlExtension").item(0);
                check(Integer.parseInt(control.getAttribute("delayTime")) == 5 + i, "Delay");
                if (i == 0) {
                    IIOMetadataNode loop = (IIOMetadataNode) tree.getElementsByTagName("ApplicationExtension").item(0);
                    check("NETSCAPE".equals(loop.getAttribute("applicationID")), "Loop extension");
                    check("2.0".equals(loop.getAttribute("authenticationCode")), "Loop version");
                    check(Arrays.equals(new byte[] {1, 0, 0}, (byte[]) loop.getUserObject()), "Infinite loop");
                }
                int[] pixels = decoded.getRGB(0, 0, w, h, null, 0, w);
                long error = 0;
                for (int j = 0; j < pixels.length; j++) {
                    check((pixels[j] >>> 24) == 255, "Unexpected transparency");
                    for (int shift = 0; shift < 24; shift += 8) {
                        int diff = ((pixels[j] >> shift) & 255) - ((frames[i][j] >> shift) & 255);
                        error += diff * diff;
                    }
                }
                double rms = Math.sqrt(error / (pixels.length * 3.0));
                check(rms <= maxRms, "Frame " + i + " RMS " + rms + " > " + maxRms);
            }
        } finally {
            reader.dispose();
        }
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}

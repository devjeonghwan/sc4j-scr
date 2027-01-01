package org.fogofwarlabs.sc4j.scr.data.test;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.scr.data.format.image.AnimFile;
import org.fogofwarlabs.sc4j.scr.data.format.image.DdsFile;
import org.fogofwarlabs.sc4j.scr.data.resource.importer.AnimTextureUtils;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * Writes single-entry anim files that {@link AnimFile} reads.
 */
public final class AnimFileTestUtils {
    /**
     * The values of one frame of {@link #encodeAnim}: atlas x, atlas y, canvas x, canvas y, width, height, flags.
     */
    public static final int FRAME_VALUES = 7;

    private static final int MAGIC = 0x4D494E41;
    private static final int SINGLE_ENTRY_TYPE = 2;
    private static final int VERSION = 0x0202;
    private static final int LAYER_NAME_COUNT = 10;
    private static final int LAYER_NAME_SIZE = 32;
    private static final int HEADER_SIZE = 12 + LAYER_NAME_COUNT * LAYER_NAME_SIZE;
    private static final int ENTRY_HEADER_SIZE = 12;
    private static final int LAYER_RECORD_SIZE = 12;
    private static final int FRAME_SIZE = 16;

    /**
     * Encodes a single-entry anim file: a canvas, one frame record per frame and one DDS texture per named layer. The canvas and every frame
     * value except the flags are in {@link AnimTextureUtils#UNIT_SCALE} units per SD pixel; the textures hold the atlas at {@code scale}
     * texels per SD pixel.
     *
     * @param scale  the texels per SD pixel: {@code 4} for HD, {@code 2} for HD2
     * @param width  the canvas width in units
     * @param height the canvas height in units
     * @param frames the {@link #FRAME_VALUES} values of each frame: atlas x, atlas y, canvas x, canvas y, width, height, flags
     * @param layers the DDS file of each layer by layer name ({@code diffuse}, {@code teamcolor}), at most ten, in order
     * @return the anim file contents
     * @throws IllegalArgumentException if there are more than ten layers or a frame has another value count
     * @throws IOException              if a layer is not a DDS file
     */
    public static byte @NotNull [] encodeAnim(int scale, int width, int height, @NotNull List<int @NotNull []> frames,
                                              @NotNull Map<String, byte @NotNull []> layers) throws IOException {
        if (layers.size() > LAYER_NAME_COUNT) {
            throw Exceptions.newIllegalArgumentException("An ANIM file holds at most {0} layers, not {1}.", LAYER_NAME_COUNT, layers.size());
        }

        int frameTable = HEADER_SIZE + ENTRY_HEADER_SIZE + layers.size() * LAYER_RECORD_SIZE;
        int textureOffset = frameTable + frames.size() * FRAME_SIZE;
        int size = textureOffset + layers.values().stream().mapToInt(texture -> texture.length).sum();
        ByteBuffer output = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);

        output.putInt(MAGIC).put((byte) scale).put((byte) SINGLE_ENTRY_TYPE).putShort((short) VERSION);
        output.putShort((short) layers.size()).putShort((short) 1);

        int nameOffset = output.position();

        for (String name : layers.keySet()) {
            output.put(nameOffset, name.getBytes(StandardCharsets.US_ASCII));

            nameOffset += LAYER_NAME_SIZE;
        }

        output.position(HEADER_SIZE);
        output.putShort((short) frames.size()).putShort((short) 0);
        output.putShort((short) width).putShort((short) height).putInt(frameTable);

        for (byte[] texture : layers.values()) {
            DdsFile parsed = DdsFile.parse(texture);

            output.putInt(textureOffset).putInt(texture.length);
            output.putShort((short) parsed.getWidth()).putShort((short) parsed.getHeight());

            textureOffset += texture.length;
        }

        for (int[] frame : frames) {
            if (frame.length != FRAME_VALUES) {
                throw Exceptions.newIllegalArgumentException("An ANIM frame has {0} values, not {1}.", FRAME_VALUES, frame.length);
            }

            for (int value = 0; value < FRAME_VALUES - 1; value++) {
                output.putShort((short) frame[value]);
            }

            output.putInt(frame[FRAME_VALUES - 1]);
        }

        for (byte[] texture : layers.values()) {
            output.put(texture);
        }

        return output.array();
    }

    private AnimFileTestUtils() {
    }
}

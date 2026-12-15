package org.fogofwarlabs.sc4j.scr.client.ui.dialog;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

/**
 * Verifies the font selection of a dialog control by its text size flags and the text range fill and pointer index measured within a drawn line.
 */
final class ControlPainterUtilsTest {
    /**
     * The interface font slots from the smallest to the biggest font.
     */
    private static final int SMALL_FONT = 0;
    private static final int NORMAL_FONT = 1;
    private static final int BIG_FONT = 2;
    private static final int BIGGER_FONT = 3;

    /**
     * The left and top edges of the filled line and the height of its fill: the line height less the line gap.
     */
    private static final float LINE_LEFT = 100;
    private static final float LINE_TOP = 50;
    private static final float FILL_HEIGHT = 12;

    /**
     * Fills a range of a line with the kerned measure.
     *
     * @param line  the drawn line
     * @param start the first filled index
     * @param end   the index after the filled characters
     * @return the fills as {@code {left, top, width, height}}
     */
    private static @NotNull List<float[]> fillTextRange(@NotNull String line, int start, int end) {
        RecordingDialogPainter painter = new RecordingDialogPainter(RecordingDialogPainter.KERNED_MEASURE);

        ControlPainterUtils.fillTextRange(painter, NORMAL_FONT, line, start, end, LINE_LEFT, LINE_TOP);

        return painter.getFills();
    }

    @Test
    void get_font_slot_should_select_font_by_text_size_flags() {
        Assertions.assertEquals(NORMAL_FONT, ControlPainterUtils.getFontSlot(Set.of()));
        Assertions.assertEquals(SMALL_FONT, ControlPainterUtils.getFontSlot(Set.of("RC_SMALLTEXT", "RC_BIGTEXT")));
        Assertions.assertEquals(BIG_FONT, ControlPainterUtils.getFontSlot(Set.of("RC_BIGTEXT")));
        Assertions.assertEquals(BIG_FONT, ControlPainterUtils.getFontSlot(Set.of("RC_BIGTEXT", "RC_BIGGERTEXT")));
        Assertions.assertEquals(BIGGER_FONT, ControlPainterUtils.getFontSlot(Set.of("RC_BIGGERTEXT")));
    }

    @Test
    void fill_text_range_should_measure_the_range_within_the_drawn_line() {
        // A before V advances 9 - 1.5: the range [1, 3) starts at floor(7.5) and is ceil(24 - 7.5) wide.
        Assertions.assertArrayEquals(new float[]{107, LINE_TOP, 17, FILL_HEIGHT}, fillTextRange("AVAV", 1, 3).getFirst());
        // A line with Hangul takes the wide path for every glyph: A 11, B 12.
        Assertions.assertArrayEquals(new float[]{111, LINE_TOP, 12, FILL_HEIGHT}, fillTextRange("AB한", 1, 2).getFirst());
        // The range is clamped to the line; an empty range fills nothing.
        Assertions.assertArrayEquals(new float[]{LINE_LEFT, LINE_TOP, 17, FILL_HEIGHT}, fillTextRange("AV", -2, 9).getFirst());
        Assertions.assertTrue(fillTextRange("AVAV", 2, 2).isEmpty());
    }

    @Test
    void find_index_at_should_measure_each_leading_part_within_the_line() {
        // The boundaries of AVAV stand at 0, 7.5, 16.5, 24 and 33; a position before a character's middle falls before it.
        Assertions.assertEquals(0, ControlPainterUtils.findIndexAt("AVAV", 3.5f, RecordingDialogPainter.KERNED_MEASURE));
        Assertions.assertEquals(1, ControlPainterUtils.findIndexAt("AVAV", 4, RecordingDialogPainter.KERNED_MEASURE));
        Assertions.assertEquals(2, ControlPainterUtils.findIndexAt("AVAV", 12, RecordingDialogPainter.KERNED_MEASURE));
        Assertions.assertEquals(3, ControlPainterUtils.findIndexAt("AVAV", 28, RecordingDialogPainter.KERNED_MEASURE));
        Assertions.assertEquals(4, ControlPainterUtils.findIndexAt("AVAV", 28.5f, RecordingDialogPainter.KERNED_MEASURE));
        // On the wide path Hangul advances 12.
        Assertions.assertEquals(1, ControlPainterUtils.findIndexAt("한A", 6, RecordingDialogPainter.KERNED_MEASURE));
    }
}

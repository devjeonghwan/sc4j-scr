package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.scr.client.configuration.ClientOptions;
import org.fogofwarlabs.sc4j.scr.client.configuration.GraphicsChoice;
import org.fogofwarlabs.sc4j.scr.client.configuration.InstallLayout;
import org.fogofwarlabs.sc4j.scr.client.configuration.OptionStore;
import org.fogofwarlabs.sc4j.scr.client.configuration.ScrOptions;
import org.fogofwarlabs.sc4j.scr.render.hd.HdRenderAssets;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Verifies the graphics option on a fresh install: HD by default, and every F5 press selects the next graphics and keeps them in the run's options
 * at once, saved under the option the options popup writes ({@code graphics.renderer}), so that the next start reads them.
 */
final class GlueStateGraphicsTest {
    private static final @NotNull String RENDERER = "graphics.renderer";

    /**
     * The client's graphics as {@code Main} keeps them, recording every selection.
     */
    private static final class RecordingSelection implements GlueState.GraphicsSelection {
        private final @NotNull List<GraphicsChoice> selected;

        private HdRenderAssets.@Nullable Quality quality;

        private RecordingSelection(HdRenderAssets.@Nullable Quality quality) {
            this.selected = new ArrayList<>();

            this.quality = quality;
        }

        @Override
        public HdRenderAssets.@Nullable Quality getQuality() {
            return this.quality;
        }

        @Override
        public void select(HdRenderAssets.@Nullable Quality selectedQuality) {
            this.quality = selectedQuality;
            this.selected.add(GraphicsChoice.of(selectedQuality));
        }
    }

    @TempDir
    @Nullable Path root;

    private @NotNull InstallLayout createLayout() {
        Path directory = this.root;

        Assertions.assertNotNull(directory);

        return InstallLayout.of(directory);
    }

    private static @NotNull OptionStore createStore(@NotNull List<SettingValues> saves) throws SettingValuesException {
        SettingValues options = SettingValues.ofDefaults(ScrOptions.SCHEMA);

        return new OptionStore(options, SettingValues.ofDefaults(EngineSettings.SCHEMA), () -> saves.add(options));
    }

    @Test
    void fresh_install_defaults_to_hd() throws SettingValuesException {
        InstallLayout layout = this.createLayout();
        OptionStore store = createStore(new ArrayList<>());

        Assertions.assertTrue(store.getOptions().toSavedValues().isEmpty());
        Assertions.assertEquals(HdRenderAssets.Quality.HD, ClientOptions.parse(new String[0], layout, store).getSceneQuality());
    }

    @Test
    void f5_selects_the_next_graphics_and_keeps_them_at_once() throws SettingValuesException {
        InstallLayout layout = this.createLayout();
        List<SettingValues> saves = new ArrayList<>();
        OptionStore store = createStore(saves);
        ClientOptions options = ClientOptions.parse(new String[0], layout, store);
        RecordingSelection selection = new RecordingSelection(options.getSceneQuality());
        GlueState glueState = new GlueState(options, selection);

        for (GraphicsChoice expected : List.of(GraphicsChoice.CLASSIC, GraphicsChoice.HD2, GraphicsChoice.HD)) {
            Assertions.assertEquals(expected, glueState.cycleGraphics());
            Assertions.assertEquals(expected, selection.selected.getLast());

            Assertions.assertEquals(expected.getName(), store.getOptions().toSavedValues().get(RENDERER));
            Assertions.assertSame(store.getOptions(), saves.getLast());
            Assertions.assertEquals(expected.getQuality(), ClientOptions.parse(new String[0], layout, store).getSceneQuality());
        }

        Assertions.assertEquals(List.of(GraphicsChoice.CLASSIC, GraphicsChoice.HD2, GraphicsChoice.HD), selection.selected);
    }
}

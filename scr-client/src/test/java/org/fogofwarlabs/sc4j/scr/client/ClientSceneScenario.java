package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.audio.AudioMixer;
import org.fogofwarlabs.sc4j.engine.client.audio.SilentAudioDevice;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.platform.HeadlessHostWindow;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ReplayRequest;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.session.SimulationAdvance;
import org.fogofwarlabs.sc4j.engine.session.SimulationControl;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.scr.ScrModTestResources;
import org.fogofwarlabs.sc4j.scr.client.configuration.ScrLaunchOptions;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;

/**
 * Runs the scenes of the SC:R client headless on the engine's offscreen scene client, with the installed game data and a test install folder. The
 * scene time advances by {@value #FRAME_MILLISECONDS} ms a client frame.
 */
final class ClientSceneScenario implements AutoCloseable {
    private static final int FRAME_WIDTH = 1280;
    private static final int FRAME_HEIGHT = 720;
    private static final long FRAME_MILLISECONDS = 16L;

    /**
     * The client frames a loading may take.
     */
    private static final int LOADING_FRAME_LIMIT = 1500;

    private static @NotNull ModHost openHost(@NotNull Path directory) throws IOException, ManifestException, SettingValuesException, ModException {
        return ScrModTestResources.openHost(directory.resolve("install"), ExternalInput.INSTALLATION.getPath().toString(),
                                            CompletableFuture::completedFuture);
    }

    /**
     * Creates a {@link ClientSceneScenario} instance whose client has a control, which holds each game the client loads before its first frame.
     *
     * @param directory the folder of the test install
     * @param options   the launch options by name
     * @return the created {@link ClientSceneScenario} instance, closed by the caller
     */
    static @NotNull ClientSceneScenario openControlled(@NotNull Path directory,
                                                       @NotNull Map<@NotNull String, @NotNull Object> options) throws IOException, ManifestException,
                                                                                                                      SettingValuesException, ModException {
        return new ClientSceneScenario(directory, options, null, true);
    }

    /**
     * Creates a {@link ClientSceneScenario} instance whose client has a control and plays a replay.
     *
     * @param directory the folder of the test install
     * @param options   the launch options by name
     * @param replay    the replay file
     * @return the created {@link ClientSceneScenario} instance, closed by the caller
     */
    static @NotNull ClientSceneScenario openControlledReplay(@NotNull Path directory, @NotNull Map<@NotNull String, @NotNull Object> options,
                                                             @NotNull Path replay) throws IOException, ManifestException, SettingValuesException,
                                                                                          ModException {
        return new ClientSceneScenario(directory, options, replay, true);
    }


    private final @NotNull ModHost host;
    private final @NotNull SceneClient client;
    private final @NotNull Main main;

    private long time;

    /**
     * Creates a {@link ClientSceneScenario} instance whose client is started on its first scene.
     *
     * @param directory the folder of the test install
     * @param options   the launch options by name
     */
    ClientSceneScenario(@NotNull Path directory, @NotNull Map<@NotNull String, @NotNull Object> options) throws IOException, ManifestException,
                                                                                                                SettingValuesException, ModException {
        this(directory, options, null, false);
    }

    private ClientSceneScenario(@NotNull Path directory, @NotNull Map<@NotNull String, @NotNull Object> options, @Nullable Path replay,
                                boolean controlled) throws IOException, ManifestException, SettingValuesException, ModException {
        this.host = openHost(directory);

        LaunchRequest request = new LaunchRequest.Builder()
                .setOptions(SettingValues.resolve(ScrLaunchOptions.SCHEMA, options))
                .setReplay(replay != null ? ReplayRequest.find(LocalFile.of(replay), this.host.getRun().getReplays().getFormats()) : null)
                .setControlPort(controlled ? 0 : null)
                .build();

        this.client = new SceneClient(this.host.getRun(), request, new ImageCanvas(FRAME_WIDTH, FRAME_HEIGHT),
                                      new AudioMixer(new SilentAudioDevice(() -> 0)));

        this.client.start(this.host.findClient());

        this.main = ((ScrClientScene) this.client.getScenes().requireScene()).getMain();
        this.time = 0L;
    }

    /**
     * @return the engine client the scenes run on
     */
    @NotNull SceneClient getClient() {
        return this.client;
    }

    /**
     * @return the SC:R client the scenes share
     */
    @NotNull Main getMain() {
        return this.main;
    }

    /**
     * @return the control of the client's games
     */
    @NotNull SimulationControl getControl() {
        return Objects.requireNonNull(this.client.findControl()).getSimulation();
    }

    /**
     * @return the current scene, the covering scene while there is one
     */
    @NotNull ClientScene getScene() {
        return this.client.getScenes().requireScene();
    }

    /**
     * @return the covered scene, or {@code null} if no scene covers the current scene
     */
    @Nullable ClientScene getCoveredScene() {
        return this.client.getScenes().findCoveredScene();
    }

    /**
     * @return the frames a scene presented within its passes ({@link SceneClient#presentFrame})
     */
    int getPresentedFrames() {
        return ((HeadlessHostWindow) this.client.getDisplay().getWindow()).getPresentedFrameCount();
    }

    /**
     * Drops a file on the window.
     *
     * @param file the file
     */
    void dropFile(@NotNull Path file) {
        this.client.handleInput(InputEvent.createFilesDropped(List.of(LocalFile.of(file)), List.of(), 0, 0));
    }

    /**
     * Runs one client frame.
     *
     * @throws IOException if the frame fails
     */
    void runFrame() throws IOException {
        this.time += FRAME_MILLISECONDS;

        this.client.runFrame(this.time, FRAME_WIDTH, FRAME_HEIGHT);
    }

    /**
     * Runs client frames until the condition holds after a frame.
     *
     * @param condition the condition that ends the frames
     * @throws IOException if a frame fails
     */
    void runFrames(@NotNull BooleanSupplier condition) throws IOException {
        for (int frame = 0; frame < LOADING_FRAME_LIMIT; frame++) {
            this.runFrame();

            if (condition.getAsBoolean()) {
                return;
            }
        }

        Assertions.fail("The condition did not hold within " + LOADING_FRAME_LIMIT + " frames.");
    }

    /**
     * Runs a number of client frames.
     *
     * @param frames the number of frames
     * @throws IOException if a frame fails
     */
    void runFrames(int frames) throws IOException {
        for (int frame = 0; frame < frames; frame++) {
            this.runFrame();
        }
    }

    /**
     * Runs client frames until the control shows a held game.
     *
     * @throws IOException if a frame fails
     */
    void runToHeldGame() throws IOException {
        this.runFrames(() -> this.getControl().getState() == SimulationControl.State.HELD);
    }

    /**
     * Advances the held game, or the next one that loads, and runs client frames until the advance is done.
     *
     * @param ticks the most ticks to run
     * @return the advance
     * @throws IOException if a frame fails
     */
    @NotNull SimulationAdvance advance(int ticks) throws IOException {
        SimulationAdvance advance = new SimulationAdvance.Builder(ticks).build();

        this.getControl().advance(advance);
        this.runFrames(advance::isDone);

        return advance;
    }

    /**
     * Runs client frames until the loading of the start is over and a menu shows.
     *
     * @throws IOException if a frame fails
     */
    void runToMenus() throws IOException {
        this.runFrames(() -> this.getCoveredScene() != null);
        this.runFrames(() -> this.getCoveredScene() == null && !this.main.getLoading().isLoading());

        Assertions.assertInstanceOf(GlueScene.class, this.getScene());
    }

    @Override
    public void close() throws IOException, ModException {
        try {
            this.client.close();
        } finally {
            this.host.close();
        }
    }
}

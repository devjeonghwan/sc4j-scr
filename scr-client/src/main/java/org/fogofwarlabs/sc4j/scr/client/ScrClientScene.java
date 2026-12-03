package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.beaconlink.api.BeaconLink;
import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.FrameContext;
import org.fogofwarlabs.sc4j.engine.app.FrameRenderer;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ReplayRequest;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.scr.client.configuration.InstallLayout;
import org.fogofwarlabs.sc4j.scr.client.configuration.ScrLaunchOptions;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrTextPresenter;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.InputMethod;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Runs the SC:R client as the one scene of the engine client shell: the shell owns the window, polls its events, runs the frames and presents
 * them; the scene runs the client's passes ({@link Main#update}) and renders their frame with the client's own passes straight into the window's
 * target ({@link #findFrameRenderer}).
 */
public final class ScrClientScene implements ClientScene {
    private static final @NotNull Logger LOGGER = Logger.of(ScrClientScene.class);

    /**
     * Creates the first scene of an SC:R run on the engine client: the client in the mod's files ({@link ModContext#getFiles}), with the launch
     * options and the replay of the launch request. The installation and the locale the mod chose stand in for the launch options
     * {@code --data} and {@code --locale} the request does not give.
     *
     * @param client        the engine client
     * @param installation  the opened StarCraft: Remastered installation of the mod's settings, which the client reads and the mod closes
     * @param locale        the installed locale the mod chose
     * @param textPresenter how the client shows map texts and the texts of other players
     * @param build         the run's build identity, which the desync dumps of network games name
     * @return the created {@link ScrClientScene} instance
     * @throws ModException if the launch request names a game to join (the SC:R client joins games from its multiplayer menus), the
     *                      installation or the locale is no value of its launch option
     */
    public static @NotNull ScrClientScene create(@NotNull SceneClient client, @NotNull ScrInstallation installation, @NotNull String locale,
                                                 @NotNull ScrTextPresenter textPresenter, @NotNull String build) throws ModException {
        LaunchRequest request = client.getLaunchRequest();

        if (request.getJoin() != null) {
            throw ModException.create("The SC:R mod cannot join {0} from the command line; join a LAN or Beacon.Link game from the Multiplayer menu.",
                                      request.getJoin());
        }

        Map<String, Object> savedValues = new LinkedHashMap<>();
        SettingValues launchOptions;

        savedValues.put(ScrLaunchOptions.DATA.getName(), installation.getDirectory().toString());
        savedValues.put(ScrLaunchOptions.LOCALE.getName(), locale);
        savedValues.putAll(request.getOptions().toSavedValues());

        try {
            launchOptions = SettingValues.resolve(ScrLaunchOptions.SCHEMA, savedValues);
        } catch (SettingValuesException exception) {
            throw ModException.create(exception, "The SC:R client cannot start with the launch options {0}: {1}", savedValues, exception.getMessage());
        }

        ReplayRequest replay = request.getReplay();
        BeaconLink beaconLink = client.getRun().getServices().findBeaconLink();
        InstallLayout layout = InstallLayout.of(client.getRun().getContext().getFiles());
        Main main = Main.create(client.getPlatform(), client.getRun(), layout, installation, beaconLink, textPresenter, build, launchOptions,
                                replay == null ? null : replay.getFile());

        return new ScrClientScene(main);
    }


    private final @NotNull Main main;
    private final @NotNull FrameRenderer frameRenderer;

    private @Nullable SceneClient client;

    private ScrClientScene(@NotNull Main main) {
        this.main          = main;
        this.frameRenderer = this::render;

        this.client = null;
    }

    /**
     * Returns what the scene shows, which chooses the frame limit of the run's engine settings while it is current. The default is
     * {@link FrameContext#MENU}.
     *
     * @return the frame context of the scene
     * @implSpec {@link FrameContext#GAME} while the SC:R client shows a game's screen ({@link Main#isGameFrame}), {@link FrameContext#MENU} in the
     *         menus.
     */
    @Override
    public @NotNull FrameContext getFrameContext() {
        return this.main.isGameFrame() ? FrameContext.GAME : FrameContext.MENU;
    }

    /**
     * Finds the renderer of the scene's own render passes, which renders each frame into the window's target before the canvas drawing. The
     * default is none: the client draws a black background and then the scene on the canvas.
     *
     * @return the renderer, or {@code null} if the scene draws only on the canvas
     * @implSpec Renders the frame of the SC:R client's last pass ({@link Main#render}); its last frame asks the engine client to end.
     */
    @Override
    public @NotNull FrameRenderer findFrameRenderer() {
        return this.frameRenderer;
    }

    /**
     * Opens the scene: loads what it shows. Called once, before the first {@link #update}.
     *
     * @param context the client's shared services
     * @throws IOException if a resource of the scene cannot be read
     * @implSpec Opens the SC:R client on the engine client's window ({@link Main#open}).
     */
    @Override
    public void open(@NotNull SceneClient context) throws IOException {
        this.client = context;
        this.main.open(context);
    }

    /**
     * Updates the scene at the supplied time.
     *
     * @param time the client time in milliseconds
     * @implSpec Runs the SC:R client's passes of the frame ({@link Main#update}).
     */
    @Override
    public void update(long time) {
        try {
            this.main.update();
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }

    /**
     * Draws the scene.
     *
     * @param surface the surface
     * @implSpec Draws nothing: the SC:R client renders its whole frame with its own passes ({@link #findFrameRenderer}).
     */
    @Override
    public void draw(@NotNull Canvas surface) {
    }

    /**
     * Handles an input event the scene's switcher hands to it ({@link org.fogofwarlabs.sc4j.engine.client.scene.SceneSwitcher#handleInput}) while
     * it is the current scene and no layer over it took the event.
     *
     * @param event the event
     * @return {@code true} if the scene used the event, {@code false} otherwise
     * @implSpec Hands every event to the SC:R client ({@link Main#handleInput}), which takes all of them.
     */
    @Override
    public boolean handleInput(@NotNull InputEvent event) {
        this.main.handleInput(event);

        return true;
    }

    /**
     * Returns whether an edit control of the scene has the focus, for example a focused text input of its layer ({@link
     * org.fogofwarlabs.sc4j.engine.client.ui.UiLayer#isTakingText}): while it does, the client enables the window's input method and hands the
     * scene the composition events ({@link org.fogofwarlabs.sc4j.engine.client.input.InputEvent#isCompositionEvent}). The default is
     * {@code false}: keys reach the scene as plain keys and typed characters.
     *
     * @return {@code true} if the scene takes composed text, {@code false} otherwise
     * @implSpec Whether an SC:R edit control takes text ({@link InputMethod#isTakingText}). The SC:R client takes the compositions through its own
     *         listener of the window's input method ({@link InputMethod#install}), so the client only keeps the input method on meanwhile.
     */
    @Override
    public boolean isTakingText() {
        return InputMethod.isTakingText();
    }

    /**
     * Closes the scene: releases what it holds.
     *
     * @implSpec Finishes the SC:R client's run (the live game's replay, the end report) and releases its resources.
     */
    @Override
    public void close() {
        try {
            this.main.finishRun();
        } catch (IOException | RuntimeException exception) {
            LOGGER.warning("CLIENT END FAILED: " + exception.getMessage());
        }

        this.main.close();
        LOGGER.info("CLIENT END");
    }

    private void render(@NotNull GraphicsDevice device, @NotNull UiSurface surface) throws IOException {
        SceneClient current = this.client;

        if (this.main.render() && current != null) {
            current.requestQuit();
        }
    }
}

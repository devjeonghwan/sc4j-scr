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
 * Runs the SC:R client as scenes of the engine client shell: the shell owns the window, polls its events, runs the frames and presents them;
 * the current scene runs the client's passes ({@link Main#update}) and renders their frame with the client's own passes straight into the
 * window's target ({@link #findFrameRenderer}).
 * <p>
 * Each glue screen is a scene of its own ({@link GlueScene}), and the game, or the client while no glue screen shows, is the game scene
 * ({@link GameScene}); the client's scenes switch them. The scenes share one SC:R client, which opens with the first scene and ends with the
 * last ({@link Main#openScene}, {@link Main#closeScene}).
 */
public abstract class ScrClientScene implements ClientScene {
    private static final @NotNull Logger LOGGER = Logger.of(ScrClientScene.class);

    /**
     * Creates the first scene of an SC:R run on the engine client, the game scene: the client in the mod's files ({@link ModContext#getFiles}),
     * with the launch options and the replay of the launch request. The installation and the locale the mod chose stand in for the launch options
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

        return new GameScene(main);
    }


    private final @NotNull Main main;
    private final @NotNull FrameRenderer frameRenderer;

    private @Nullable SceneClient client;
    private boolean opened;

    /**
     * Creates a {@link ScrClientScene} instance of an SC:R client.
     *
     * @param main the client, which the scenes share
     */
    ScrClientScene(@NotNull Main main) {
        this.main          = main;
        this.frameRenderer = this::render;

        this.client = null;
        this.opened = false;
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
     * @implSpec Opens the SC:R client on the engine client's window with the first scene ({@link Main#openScene}) and enters what the scene
     *         shows ({@link #enter}). An open scene stays as it is.
     */
    @Override
    public final void open(@NotNull SceneClient context) throws IOException {
        if (this.opened) {
            return;
        }

        this.client = context;
        this.main.openScene(context);

        try {
            this.enter();
        } catch (IOException | RuntimeException exception) {
            this.main.closeScene();

            throw exception;
        }

        this.opened = true;
    }

    /**
     * Updates the scene at the supplied time.
     *
     * @param time the client time in milliseconds
     * @implSpec Runs the SC:R client's passes of the frame and updates its glue at the time ({@link Main#update}).
     */
    @Override
    public final void update(long time) {
        try {
            this.main.update(time);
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
    public final void draw(@NotNull Canvas surface) {
    }

    /**
     * Handles an input event the scene's switcher hands to it ({@link org.fogofwarlabs.sc4j.engine.client.scene.SceneSwitcher#handleInput}) while
     * it is the current scene and no layer over it took the event.
     *
     * @param event the event
     * @return {@code true} if the scene used the event, {@code false} otherwise
     * @implSpec Hands every event to the SC:R client ({@link Main#handleInput}): the client routes the event its client-wide input recorded
     *         to its active state unless an open dialog routed it, and hands a composition event to the chat prompt.
     */
    @Override
    public final boolean handleInput(@NotNull InputEvent event) {
        return this.main.handleInput(event);
    }

    /**
     * Returns whether an edit control of the scene has the focus, for example a focused text input of its layer ({@link
     * org.fogofwarlabs.sc4j.engine.client.ui.UiLayer#isTakingText}): while it does, the client enables the window's input method and hands the
     * scene the composition events ({@link org.fogofwarlabs.sc4j.engine.client.input.InputEvent#isCompositionEvent}). The default is
     * {@code false}: keys reach the scene as plain keys and typed characters.
     *
     * @return {@code true} if the scene takes composed text, {@code false} otherwise
     * @implSpec Whether the chat prompt takes text; the scene hands the composition events to the SC:R client, which shows them in the prompt
     *         ({@link InputMethod#handleComposition}). The open dialogs take the composition on the layers: into their edit controls, and for the
     *         chat prompt through their input procedure ({@link org.fogofwarlabs.sc4j.scr.client.ui.dialog.ScrDialog#isTakingText}).
     */
    @Override
    public final boolean isTakingText() {
        return this.main.isTakingText();
    }

    /**
     * Enters what the scene shows once the scene is open, after the SC:R client is open.
     *
     * @throws IOException if a resource of what the scene shows cannot be read
     */
    abstract void enter() throws IOException;

    /**
     * Leaves what the scene shows as the scene closes, before the last scene ends the SC:R client.
     */
    abstract void leave();

    private void render(@NotNull GraphicsDevice device, @NotNull UiSurface surface) throws IOException {
        SceneClient current = this.client;

        if (this.main.render() && current != null) {
            current.requestQuit();
        }
    }


    /**
     * Closes the scene: releases what it holds.
     *
     * @implSpec Leaves what the scene shows ({@link #leave}). The last open scene first finishes the SC:R client's run (the live game's replay,
     *         the end report) and then releases the client's resources ({@link Main#closeScene}), also when leaving what it shows failed.
     */
    @Override
    public final void close() {
        if (!this.opened) {
            return;
        }

        this.opened = false;

        boolean last = this.main.isLastScene();

        if (last) {
            try {
                this.main.finishRun();
            } catch (IOException | RuntimeException exception) {
                LOGGER.warning("CLIENT END FAILED: " + exception.getMessage());
            }
        }

        try {
            this.leave();
        } finally {
            this.main.closeScene();
        }

        if (last) {
            LOGGER.info("CLIENT END");
        }
    }
}

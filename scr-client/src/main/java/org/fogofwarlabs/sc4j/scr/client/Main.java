package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.log.Logging;
import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.permission.PermissionStatus;
import org.fogofwarlabs.sc4j.base.permission.Permissions;
import org.fogofwarlabs.sc4j.beaconlink.api.BeaconLink;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.host.HostWindow;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.scene.LoadingService;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModRun;
import org.fogofwarlabs.sc4j.engine.session.TickWatch;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingArgumentsUtils;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.scr.client.configuration.*;
import org.fogofwarlabs.sc4j.scr.client.debug.CommandFeed;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrClientExtensionUtils;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrTextPresenter;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueFolders;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueGameRequest;
import org.fogofwarlabs.sc4j.scr.client.glue.lobby.CreateGameScreen;
import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleLayout;
import org.fogofwarlabs.sc4j.scr.client.ui.console.MessageAreaUtils;
import org.fogofwarlabs.sc4j.scr.client.ui.dialog.InputMethod;
import org.fogofwarlabs.sc4j.scr.client.ui.overlay.StatusOverlay;
import org.fogofwarlabs.sc4j.scr.client.world.*;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkUnit;
import org.fogofwarlabs.sc4j.scr.data.format.mpq.MpqArchive;
import org.fogofwarlabs.sc4j.scr.game.presentation.ImageScriptPreview;
import org.fogofwarlabs.sc4j.scr.game.session.DesyncReport;
import org.fogofwarlabs.sc4j.scr.game.session.LiveGame;
import org.fogofwarlabs.sc4j.scr.game.session.NativePeerIds;
import org.fogofwarlabs.sc4j.scr.game.session.setup.GameTemplate;
import org.fogofwarlabs.sc4j.scr.game.session.setup.MeleeGameSetup;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalView;
import org.fogofwarlabs.sc4j.scr.net.lan.LanClient;
import org.fogofwarlabs.sc4j.scr.net.lan.LanGameChat;
import org.fogofwarlabs.sc4j.scr.net.lan.LanLobby;
import org.fogofwarlabs.sc4j.scr.net.provider.ProviderSession;
import org.fogofwarlabs.sc4j.scr.net.room.*;
import org.fogofwarlabs.sc4j.scr.render.WorldRenderer;
import org.fogofwarlabs.sc4j.scr.render.hd.HdImageSet;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceFonts;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.IntUnaryOperator;

/**
 * Runs the SC:R client: its menus, rendering resources, game sessions and replay controls. It presents the presentation effects of the running
 * game's frames as the game's presentation sink ({@link ClientSession#setPresentationSink}).
 */
public final class Main {
    private static final @NotNull Logger LOGGER = Logger.of(Main.class);

    /**
     * The default turns in transit for new and saved LAN games.
     */
    private static final int DEFAULT_NETWORK_TURNS_IN_TRANSIT = 3;

    /**
     * Milliseconds in one game-clock or host-clock second.
     */
    private static final int MILLISECONDS_PER_SECOND = 1000;

    private static final int MESSAGE_TEXT_WIDTH_RESERVE = 20;

    /**
     * The divisor that halves a length to its center in floating point.
     */
    private static final float CENTER_FLOAT_DIVISOR = 2.0f;

    private static final int START_SCREEN_X_INDEX = 0;
    private static final int START_SCREEN_Y_INDEX = 1;

    /**
     * Writes the running live game's replay for a tick that does not return.
     */
    private final class StallListener implements TickWatch.Listener {
        /**
         * Creates a {@link StallListener} instance.
         */
        private StallListener() {
        }

        /**
         * Called once for a tick that has run for {@value TickWatch#STALL_MILLISECONDS} ms.
         * <p>
         * Writes the replay ({@link LiveReplayWriter#saveStalled}).
         *
         * @param tick         the tick
         * @param milliseconds the time that the tick has run in milliseconds
         */
        @Override
        public void onTickStalled(int tick, long milliseconds) {
            Main.this.replayWriter.saveStalled(Main.this.games.findSession());
        }
    }

    /**
     * Creates the client of a run in the mod's files: relative launch paths resolve in the mod's storage folder, the client folders (maps,
     * replays, saves, characters) are the mod's ({@link InstallLayout}), and the client starts from the run's options and keeps the menus'
     * choices in them. The engine client shell runs the client ({@link ScrClientScene}). The log is the runtime's: the client opens no log file
     * of its own.
     *
     * @param client        the engine client of the run
     * @param run           the run of the client
     * @param layout        the client's folders in the mod's files
     * @param installation  the mod's opened installation, which the client reads and the mod closes
     * @param beaconLink    the run's Beacon.Link, or {@code null} if the run offers none
     * @param textPresenter how the client shows map texts and the texts of other players
     * @param build         the run's build identity, which the desync dumps of network games name
     * @param launchOptions the values of the launch options ({@link ScrLaunchOptions#createSchema()}), those of the extensions included
     * @param request       the launch request, which gives the replay, the input script, the control port and the hidden window
     * @return the created {@link Main} instance
     */
    static @NotNull Main create(@NotNull SceneClient client, @NotNull ModRun run, @NotNull InstallLayout layout,
                                @NotNull ScrInstallation installation, @Nullable BeaconLink beaconLink, @NotNull ScrTextPresenter textPresenter,
                                @NotNull String build, @NotNull SettingValues launchOptions, @NotNull LaunchRequest request) {
        OptionStore store = new OptionStore(run.getOptions(), run.getContext().getSettings());
        ClientOptions options = ClientOptions.create(launchOptions, request, layout, store);
        List<String> arguments = SettingArgumentsUtils.toArguments(launchOptions.getSchema(), launchOptions.toSavedValues());

        Logging.setLevel(options.getLogLevel());
        LOGGER.info("CLIENT START: {0} replay {1}", String.join(" ", arguments), options.getReplayPath());

        return new Main(client, options, installation, new BeaconLinkAccess(beaconLink, run.getIdentity()), textPresenter, build);
    }

    /**
     * Starts a LAN game whose lobby counted down: the lobby's table resolves with the host's seed, the local player plays its own record, and the
     * game takes over the lobby's turn stream with three own turns in transit.
     * <p>
     * The game of an engine room ({@link EngineRoomClient}) starts instead on the room's network game ({@link #startSessionGame}).
     * <p>
     * The game writes its desync dump to the desync folder ({@link DesyncReport#setTarget}).
     *
     * @param clientContext the client resources
     * @param request       the network game request of the lobby
     * @param gameDirectory the StarCraft: Remastered data folder
     * @param locale        the session locale, or {@code null} for the installed one
     * @param build         the run's build identity, which the desync dump names
     * @return the started session
     * @throws IOException if the LAN game has no lobby or map, or the game cannot be loaded
     */
    private static @NotNull ClientSession startNetworkGame(@NotNull ClientContext clientContext,
                                                           @NotNull GlueGameRequest request,
                                                           @NotNull LocalFolder gameDirectory,
                                                           @Nullable String locale, @NotNull String build) throws IOException {
        if (request.getRoomClient() instanceof EngineRoomClient<?> engineClient) {
            return startSessionGame(clientContext, request, engineClient, gameDirectory, locale, build);
        }

        LanClient lanClient = request.getLanClient();
        LocalFile mapPath = request.getPath();
        LanLobby lobby = lanClient == null ? null : lanClient.getLobby();
        ProviderSession providerSession = lanClient == null ? null : lanClient.getSession();

        if (mapPath == null || lobby == null || providerSession == null) {
            throw Exceptions.newIOException("The LAN game has no lobby or map.");
        }

        SavedGame saved = lanClient.getSavedGame();

        if (saved != null) {
            ClientSession started = ClientSession.startNetworkSavedGame(clientContext.getWork(), gameDirectory, clientContext.getInstallation(),
                                                                        saved.getFile(), saved.findMapFile(), lobby.createSavedGamePlayers(),
                                                                        providerSession.getGameName(), lobby.getTurnRate(),
                                                                        providerSession.getLocalId(),
                                                                        lanClient.createTurnTransport(),
                                                                        DEFAULT_NETWORK_TURNS_IN_TRANSIT,
                                                                        locale);

            attachChats(started, lanClient, request.getCommunityChat());
            started.setGameFlags(lanClient.getGameFlags());
            setDesyncDumpTarget(started, clientContext, mapPath, build);

            return started;
        }

        MpqArchive mapArchive = MpqArchive.open(mapPath);
        MeleeGameSetup setup = lobby.createGameSetup(mapArchive.readFile(ChkFile.ARCHIVE_ENTRY), request.getSpeed(), request.isExpansion());

        setup.setMapArchive(mapArchive);
        setup.setClassicLimits((lanClient.getGameFlags() & CreateGameScreen.ORIGINAL_LIMITS_FLAG) != 0);
        LOGGER.info("LAN GAME SETUP: local player " + providerSession.getLocalId() + ", seed 0x" + Integer.toHexString(lobby.getSeed()) +
                    ", speed " + request.getSpeed() + ", options " + HexFormat.of().formatHex(providerSession.getGameData()));

        CommandFeed feed = CommandFeed.fromProperty(clientContext.getInstallLayout());
        ClientSession started = ClientSession.startNetwork(clientContext.getWork(), gameDirectory, clientContext.getInstallation(),
                                                           mapPath, setup, feed != null ? feed.getSeed() : lobby.getSeed(),
                                                           providerSession.getLocalId(),
                                                           lanClient.createTurnTransport(),
                                                           DEFAULT_NETWORK_TURNS_IN_TRANSIT,
                                                           locale);

        attachChats(started, lanClient, request.getCommunityChat());
        started.setGameFlags(lanClient.getGameFlags());
        setDesyncDumpTarget(started, clientContext, mapPath, build);

        if (feed != null) {
            feed.attach(started);
        }

        return started;
    }

    /**
     * Starts the game of an engine room whose network game started: the room's resolution gives the setup, the seed and the native network ids
     * of the participants, and the game runs on the room's network game ({@link ClientSession#startSession}). The original unit limits follow
     * the room's game flags.
     * <p>
     * The game writes its desync dump to the desync folder ({@link DesyncReport#setTarget}).
     *
     * @param clientContext the client resources
     * @param request       the network game request of the room
     * @param client        the room client whose network game started
     * @param gameDirectory the StarCraft: Remastered data folder
     * @param locale        the session locale, or {@code null} for the installed one
     * @param build         the run's build identity, which the desync dump names
     * @param <A>           the type of the network's addresses
     * @return the started session
     * @throws IOException if the room's game has not started or has no map, or the game cannot be loaded
     */
    private static <A> @NotNull ClientSession startSessionGame(@NotNull ClientContext clientContext,
                                                               @NotNull GlueGameRequest request,
                                                               @NotNull EngineRoomClient<A> client,
                                                               @NotNull LocalFolder gameDirectory,
                                                               @Nullable String locale, @NotNull String build) throws IOException {
        LocalFile mapPath = request.getPath();
        ScrRoomResolution resolution;
        NativePeerIds peerIds;

        synchronized (client) {
            ScrGameStartSource<A> source = client.getStartSource();

            resolution = source == null ? null : source.getResolution();
            peerIds    = resolution == null ? null : source.createPeerIds();
        }

        if (mapPath == null || resolution == null || peerIds == null) {
            throw Exceptions.newIOException("The room's game has not started or has no map.");
        }

        MpqArchive mapArchive = MpqArchive.open(mapPath);
        MeleeGameSetup setup = resolution.createGameSetup(mapArchive.readFile(ChkFile.ARCHIVE_ENTRY), peerIds.getLocalPeer(),
                                                          ScrRoomClient.DEFAULT_TURN_RATE, request.isExpansion());
        int gameFlags = ScrLobbyOptions.read(resolution.getRoom().getOptions()).getGameFlags();

        setup.setMapArchive(mapArchive);
        setup.setClassicLimits((gameFlags & ScrRoomClient.ORIGINAL_LIMITS_FLAG) != 0);
        LOGGER.info("SESSION GAME SETUP: local player " + peerIds.getLocalPlayerId() + ", seed 0x" + Integer.toHexString(resolution.getSeed()) +
                    ", speed " + setup.getSpeed() + ", flags " + gameFlags);

        ClientSession started = ClientSession.startSession(clientContext.getWork(), gameDirectory, clientContext.getInstallation(),
                                                           mapPath, setup, resolution.getSeed(),
                                                           client, peerIds,
                                                           locale);
        GameCommunityChat communityChat = request.getCommunityChat();

        if (communityChat != null) {
            started.attachCommunityChat(communityChat);
        }

        started.setGameFlags(gameFlags);
        setDesyncDumpTarget(started, clientContext, mapPath, build);

        return started;
    }

    /**
     * Attaches the game's chat to the LAN client and, for a game over Beacon.Link with the channel chat, the community.
     *
     * @param started       the started session
     * @param lanClient     the LAN client of the game
     * @param communityChat the community part of the game, or {@code null}
     */
    private static void attachChats(@NotNull ClientSession started, @NotNull LanClient lanClient, @Nullable GameCommunityChat communityChat) {
        started.attachNetworkChat(lanClient, new LanGameChat(lanClient));

        if (communityChat != null) {
            started.attachCommunityChat(communityChat);
        }
    }

    private static void setDesyncDumpTarget(@NotNull ClientSession started, @NotNull ClientContext clientContext, @NotNull LocalFile mapPath,
                                            @NotNull String build) {
        LiveGame liveGame = started.getLiveGame();
        String mapName = mapPath.getName();
        LocalFolder folder = clientContext.getInstallLayout().getDesyncDirectory();

        if (liveGame != null) {
            liveGame.getDesyncReport().setTarget(started.getWork(), folder, mapName, build);
        }
    }

    /**
     * The engine client the client runs on.
     */
    private final @NotNull SceneClient sceneClient;
    private final @NotNull HostWindow hostWindow;
    final @NotNull ClientOptions options;

    /**
     * The number of open scenes of the client ({@link ScrClientScene}): the client opens with the first ({@link #openScene}) and ends with the
     * last ({@link #closeScene}).
     */
    private int openScenes;

    /**
     * Shows the compositions of the window's input method in the edit controls and the chat line.
     */
    private final @NotNull InputMethod inputMethod;
    /**
     * The typed line of the game: chat text or a command.
     */
    final @NotNull ChatPrompt chatPrompt;
    /**
     * The client's loading service: startup, graphics changes (F5, glue included) and game start run their tasks here.
     */
    private final @NotNull LoadingService loading;

    /**
     * The loaded game with its interface.
     */
    final @NotNull ClientGames games;
    final @NotNull AssetWarnings warnings;
    /**
     * The client resources for the whole run ({@link ClientContext}), opened on first use.
     */
    final @NotNull ClientContextSource contexts;
    final @NotNull WorldGraphics graphics;
    /**
     * The client's pointer in framebuffer pixels.
     */
    final @NotNull WindowPointer windowPointer;
    final @NotNull ViewGeometry geometry;
    private final @NotNull WindowCursor cursor;
    final @NotNull ReplayPlayback playback;

    /**
     * The game that waits for its load and the request of the played one.
     */
    final @NotNull GameRequests requests;
    /**
     * The writer of the live games' replays: at the end, from the thread of the tick watch, under a chosen name.
     */
    private final @NotNull LiveReplayWriter replayWriter;
    /**
     * The listener of the client's tick watch, which writes the running game's replay for a tick that does not return.
     */
    private final TickWatch.@NotNull Listener stallListener;

    /**
     * The run's build identity, which the desync dumps of network games name.
     */
    private final @NotNull String build;

    final @NotNull UnitInspection inspection;
    private final @NotNull InterfaceCapture capture;

    /**
     * The target of the client's camera, replay, console and preview commands.
     */
    final @NotNull ClientCommandTarget commandTarget;

    final @NotNull GameScreenFactory screens;
    /**
     * The pointer over the loaded game.
     */
    final @NotNull GamePointer gamePointer;

    private final @NotNull TriggerSounds triggerSounds;
    final @NotNull ClientSound sound;
    private final @NotNull GameExit exit;
    private final @NotNull ScoreScreens scoreScreens;

    /**
     * The out-of-game menus, shown while no session runs ({@code org.fogofwarlabs.sc4j.scr.client.glue}).
     */
    final @NotNull GlueState glueState;
    private final @NotNull StagedLatency stagedLatency;
    private final @NotNull WindowDisplay display;

    final @NotNull GameDialogs dialogs;
    final @NotNull PlayerDialogs playerDialogs;

    /**
     * The games on the stage of the engine client.
     */
    final @NotNull ClientStage clientStage;
    /**
     * The layer of the world pass that draws the map placements of a preview.
     */
    private final @NotNull PlacementPreviewLayer placementLayer;
    /**
     * The SC:R sections of the engine client's frame profile.
     */
    private final @NotNull ClientProfile clientProfile;
    private final @NotNull ConsolePainter consolePainter;
    /**
     * The picture of a frame, which the scenes draw.
     */
    final @NotNull ClientFrame frame;

    /**
     * The time of the client's passes.
     */
    final @NotNull PassClock passClock;
    private final @NotNull RunPacing runPacing;
    private final @NotNull EndNotice endNotice;
    private final @NotNull ReplaySeek seek;
    private final @NotNull SessionPlayback sessionPlayback;

    final @NotNull DeveloperHud developerHud;
    final @NotNull ClientCommands commands;

    /**
     * The input state that the interface of the running game reads and writes.
     */
    final @NotNull LocalInput localInput;
    final @NotNull InterfaceBuilder interfaceBuilder;
    final @NotNull GameClientState gameClientState;
    final @NotNull ClientInput input;

    /**
     * Creates a {@link Main} instance on an engine client. The client opens with its first scene ({@link #openScene}).
     *
     * @param sceneClient   the engine client the client runs on
     * @param options       the configured launch and live client settings
     * @param installation  the mod's opened installation, or {@code null} to open one from the game directory
     * @param beaconLink    the access to the run's Beacon.Link ({@link BeaconLinkAccess#NONE} if the run offers none)
     * @param textPresenter how the client shows map texts and the texts of other players
     * @param build         the run's build identity, which the desync dumps of network games name
     */
    Main(@NotNull SceneClient sceneClient, @NotNull ClientOptions options, @Nullable ScrInstallation installation,
         @NotNull BeaconLinkAccess beaconLink, @NotNull ScrTextPresenter textPresenter, @NotNull String build) {
        this.sceneClient = sceneClient;
        this.hostWindow  = sceneClient.getDisplay().getWindow();
        this.options     = options;

        this.openScenes = 0;

        this.inputMethod = new InputMethod(this.hostWindow::getTextInputMethod, this::routeComposedInput);
        this.chatPrompt  = new ChatPrompt(ScrClientExtensionUtils.allowsChatCaretKeys(), this.inputMethod);
        this.loading     = new LoadingService();

        this.games    = new ClientGames(options);
        this.warnings = new AssetWarnings();
        this.contexts = new ClientContextSource(sceneClient, options, this.games, this.loading, installation, beaconLink, textPresenter,
                                                this.inputMethod);

        this.graphics      = new WorldGraphics(sceneClient, options, this.games, this.warnings, this.loading, this.contexts);
        this.windowPointer = new WindowPointer(options, sceneClient::isInputScripted, sceneClient::canClipPointer);
        this.geometry      = new ViewGeometry(sceneClient, options, this.games, this.graphics.getSkin(), this.windowPointer);
        this.cursor        = new WindowCursor(sceneClient, options, this.games, this.contexts, this.warnings, this.geometry, this.windowPointer);
        this.playback      = new ReplayPlayback(options.getSpeedIndex());
        this.inspection    = new UnitInspection();

        PluginOverlay pluginOverlay = new PluginOverlay(this.games, this.contexts, this.graphics, this.geometry, textPresenter);
        SessionWorldContext worldContext = new SessionWorldContext(this.games, this.warnings, pluginOverlay);

        this.placementLayer = new PlacementPreviewLayer(this.games::findSession, this.inspection, worldContext);

        ScrWorldPass worldPass = new ScrWorldPass(worldContext, List.of(this.placementLayer));

        this.placementLayer.setPass(worldPass);

        this.clientProfile = new ClientProfile(sceneClient.getProfile(), sceneClient.getUpdateSection(), sceneClient.getDrawSection(), worldPass,
                                               this.graphics.getSkin()::getHdScene);
        this.clientStage   = new ClientStage(sceneClient);

        this.requests      = new GameRequests(sceneClient, options);
        this.replayWriter  = new LiveReplayWriter(options);
        this.stallListener = new StallListener();
        this.build         = build;
        this.passClock     = new PassClock(sceneClient, this.games);
        this.runPacing     = new RunPacing(options, sceneClient);

        this.glueState     = new GlueState(options, this.games, this.contexts, this.warnings, this.graphics);
        this.stagedLatency = new StagedLatency(this.games, this.glueState);
        this.display       = new WindowDisplay(sceneClient, options, this.games, this.glueState);

        this.glueState.setScreenSwitch(new GlueScenes(this, this.glueState, sceneClient.getScenes()));
        this.glueState.setOptionAvailability(this::isOptionAvailable);
        // The Network tab's latency radio: the running game's latency (a staged choice shows at once), sent at the close.
        this.glueState.setLatencyAccess(this.stagedLatency::getShown, this.stagedLatency::stage);

        this.capture       = new InterfaceCapture(this.contexts);
        this.dialogs       = new GameDialogs(sceneClient, this.games, this.glueState);
        this.playerDialogs = new PlayerDialogs(this.games);

        GameDialogLayers dialogLayers = new GameDialogLayers(sceneClient, this.games, this.contexts, this.warnings, this.chatPrompt, this.glueState,
                                                             this.capture);

        this.triggerSounds = new TriggerSounds(options, this.games);
        this.sound         = new ClientSound(sceneClient, options, this.games, this.contexts, this.triggerSounds);
        this.exit          = new GameExit(sceneClient, this.games, this.clientStage, this.contexts, this.requests, this.replayWriter, this.glueState,
                                          this.playback, this.triggerSounds, this.cursor, dialogLayers);
        this.scoreScreens  = new ScoreScreens(options, this.games, this.triggerSounds, this.replayWriter, this.requests, this.exit);

        GameViewport viewport = this.geometry.getViewport();
        StatusOverlay statusOverlay = new StatusOverlay();

        this.developerHud = new DeveloperHud(options, this.games, this.playback, this.inspection, this.warnings, this.contexts,
                                             this.graphics.getSkin(), viewport, this.windowPointer, statusOverlay);
        this.seek         = new ReplaySeek(this.games, this.geometry, this.graphics, this.playback, this.inspection, this.developerHud);

        MouseCamera mouseCamera = new MouseCamera(this.games, this.geometry, this.windowPointer, this.capture);

        this.commandTarget = new ClientCommandTarget(this.games, viewport, this.playback, this.inspection, mouseCamera, this.requests,
                                                     this.seek);

        this.screens     = new GameScreenFactory(sceneClient, options, this.games, this.contexts, this.geometry, this.windowPointer, this.cursor,
                                                 this.dialogs, this.chatPrompt, this.capture, this.commandTarget);
        this.gamePointer = new GamePointer(sceneClient, this.games, this.windowPointer, viewport, this.screens.getCameraDriver());
        this.commands    = new ClientCommands(sceneClient, options, this.games, this.warnings, this.glueState, this.developerHud,
                                              this.commandTarget);

        PendingInput pendingInput = new PendingInput(sceneClient, this.windowPointer);

        this.localInput = new LocalInput(sceneClient, this.games, this.geometry, this.windowPointer, pendingInput, this.glueState, this.chatPrompt);

        GameAcceleratorHandler accelerators = new GameAcceleratorHandler(sceneClient, this.games, this.chatPrompt, this.glueState, this.dialogs,
                                                                         this.display);
        ChatInput chatInput = new ChatInput(sceneClient, this.games, this.chatPrompt, this.localInput, this.commands, this.sound, this.exit);

        this.interfaceBuilder = new InterfaceBuilder(sceneClient, options, this.games, this.contexts, this.warnings, viewport, this.gamePointer,
                                                     this.playback, this.display, textPresenter, this.glueState, this.dialogs, this.triggerSounds,
                                                     this.exit);
        this.gameClientState  = new GameClientState(sceneClient, this.games, this.warnings, this.geometry, this.windowPointer, this.gamePointer,
                                                    this.screens.getCameraDriver(), mouseCamera, this.capture, this.chatPrompt, chatInput,
                                                    this.localInput, accelerators, dialogLayers, this.playerDialogs, this.playback,
                                                    this.inspection, this.developerHud, this.interfaceBuilder);
        this.input            = new ClientInput(sceneClient, this.games, this.contexts, this.display, this.geometry, this.windowPointer,
                                                this.glueState, this.gameClientState, accelerators, this.chatPrompt, this.localInput, pendingInput,
                                                this.requests);

        this.contexts.setDialogInput(this.input);

        this.consolePainter = new ConsolePainter(sceneClient, this.games, this.contexts, this.warnings, this.graphics, this.geometry, pluginOverlay,
                                                 this.developerHud, this.screens, this.chatPrompt, this.localInput, this.input, this.capture,
                                                 this.cursor);
        this.frame          = new ClientFrame(sceneClient, options, this.loading, this.games, this.contexts, this.warnings, this.graphics,
                                              this.geometry, worldPass, this.consolePainter, this.glueState, this.developerHud, statusOverlay,
                                              this.clientProfile);

        this.endNotice       = new EndNotice(this.games, this.contexts, this.glueState);
        this.sessionPlayback = new SessionPlayback(options, this.games, this.clientStage, this.playback, this.seek, this.localInput, this.glueState,
                                                   this.dialogs, this.requests, this.exit, this.endNotice, this.replayWriter);
    }

    /**
     * @return the engine client the client runs on
     */
    @NotNull SceneClient getSceneClient() {
        return this.sceneClient;
    }

    /**
     * @return the client's loading service, which runs the loading of the start, the graphics changes and the terrain of a started game
     */
    @NotNull LoadingService getLoading() {
        return this.loading;
    }

    /**
     * Sets the camera to the requested map top-left position, subject to its bounds.
     *
     * @param x the map column of the new top-left corner
     * @param y the map row of the new top-left corner
     */
    private void setCameraTopLeft(int x, int y) {
        if (!this.games.isLoaded()) {
            return;
        }

        GameScreenCamera.ofPlayView(this.games.requireSession().getCamera(), this.geometry.getViewport()).moveTo(x, y);
    }

    private boolean isOptionAvailable(@NotNull SettingKey<?> key) {
        if (key.equals(ScrOptions.GAME_SPEED)) {
            return !this.games.isLoaded() || this.games.requireSession().isLive() && !this.games.requireSession().isNetworkGame();
        }

        if (key.equals(ScrOptions.MOUSE_CONFINE)) {
            return !this.display.isFullScreen();
        }

        if (key.equals(ScrOptions.CINEMATIC_SUBTITLES) || key.equals(ScrOptions.ORIGINAL_UNIT_VOICES) || key.equals(ScrOptions.ORIGINAL_CAMPAIGN)) {
            return !this.games.isLoaded();
        }

        // Disable Hardware Cursor while Mouse Scaling is enabled.
        if (key.equals(ScrOptions.HARDWARE_CURSOR)) {
            return !this.options.getInterfaceSettings().isMouseScaling();
        }

        return true;
    }

    /**
     * Opens a scene of the client ({@link ScrClientScene}); the first scene opens the client on the engine client ({@link #open}).
     *
     * @throws IOException if the world renderer cannot be created
     */
    void openScene() throws IOException {
        if (this.openScenes == 0) {
            this.open();
        }

        this.openScenes++;
    }

    /**
     * @return {@code true} if one scene of the client is open, whose close ends the client, {@code false} otherwise
     */
    boolean isLastScene() {
        return this.openScenes == 1;
    }

    /**
     * Closes a scene of the client; the last scene ends the client ({@link #close}).
     */
    void closeScene() {
        this.openScenes--;

        if (this.openScenes == 0) {
            this.close();
        }
    }

    /**
     * Opens the client on the engine client: applies the display options to its window, selects the starting graphics and creates the world
     * renderer ({@link WorldGraphics#open}), registers the frame profile command ({@link ClientCommands#open}) and adds the client-wide input
     * handlers ({@link ClientInput#open}) and the listener of the ticks that do not return ({@link StallListener}); compositions and dropped files
     * arrive as input events. The client's scenes run the passes and render the frames ({@link ScrClientScene}); the engine client shell presents
     * them.
     *
     * @throws IOException if the world renderer cannot be created
     */
    private void open() throws IOException {
        // Set the archive locale before opening maps. The configured language takes effect on the next startup; languages other than enUS, deDE,
        // esES, frFR and itIT use enUS for map archives.
        MpqArchive.setLocale(MpqArchive.toStormLocale(this.contexts.getTextLocale()));

        SceneClient client = this.sceneClient;
        GraphicsDevice device = this.hostWindow.getGraphicsDevice();
        long videoMemory = device.getCapabilities().getVideoMemory();

        this.display.open();
        this.graphics.open();

        this.commands.open();

        this.geometry.update();
        this.geometry.placeOpeningPointer();

        // A double press needs the second press on the same pixel, as in the native client.
        client.getDoublePresses().setDistanceLimit(0);

        this.input.open();

        client.getTickWatch().addListener(this.stallListener);

        LOGGER.debug("GRAPHICS: " + device.getCapabilities().getDescription() + ", video memory " +
                     (videoMemory >> HdImageSet.MEBIBYTE_SHIFT) + " MiB");

        this.passClock.finish(client.getTime());
    }

    /**
     * Begins the pass of one client frame, which the current scene then runs ({@link ScrClientScene#update}): stamps the clocks, takes the
     * interface ticks the pass runs and applies the window, display, pacing and graphics options. A pass that follows a game load or a loading step
     * takes no time: it restarts the pass clock at its own scene time and restamps the interface clock of a loaded game.
     *
     * @param time the scene time in milliseconds
     */
    void beginPass(long time) {
        this.clientProfile.follow(this.games.findSession());

        this.passClock.begin(time);

        this.display.update();
        this.sessionPlayback.applyGameSpeedOption();

        this.geometry.update();
        // The screen geometry of this pass, before input reads it (edge scroll, minimap, camera jumps).
        this.geometry.updateViewport();

        this.display.applyGamma();
        this.graphics.applySettings();
    }

    /**
     * Loads the game that waits for its load ({@link GameRequests#isPending}): a replay, a map of the launch options or the game the glue asked
     * for, among them the network game of a started room. The load runs after the scene time of its pass was taken, so neither that pass nor the next one takes
     * time: the next pass restarts the pass clock at its own scene time and restamps the interface clock of the loaded game. If the client
     * time is held after the load, the clocks restart at the held time in this pass.
     */
    void loadPendingGame() {
        PendingGame game = this.requests.takePending();

        if (game == null) {
            return;
        }

        // Queues the image set load of a game started before the selected graphics loaded (--ums, --replay); it runs on the loading
        // screen after the map loads below, with the images the game data's mods add.
        this.graphics.ensureImageSet(this.loading);

        boolean loaded = this.loadReplay(game);

        this.passClock.markLoaded();

        if (this.options.getSeekFrame() >= 0 && this.games.isLoaded() && this.games.requireSession().isPlaybackRequested()) {
            this.playback.requestSeek(this.options.getSeekFrame());
        }

        if (this.options.isPlayRequested() && this.games.isLoaded() && this.games.requireSession().canStep()) {
            this.playback.setPlaying(true);
            this.runPacing.markPlaybackStarted();
        }

        if (loaded) {
            this.playback.setPlaying(this.playback.isPlaying() || this.runPacing.isPlayingOnLoad() && this.games.requireSession().canStep());

            this.clientStage.load(this.games.requireSession());

            if (this.sceneClient.isTimeHeld()) {
                this.passClock.restartHeld();
            }
        }
    }

    /**
     * Runs the client's steps of a pass without loading: the session pass of a running game ({@link #updateInput}: its camera, screen parts
     * and playback), the sound and the pointer speed, for the scene time since the previous pass ({@link PassClock#measure}).
     * A pass whose frame is not drawn (a live game under its draw throttle before the next client frame, a graphics load the pass started) skips
     * the frame ({@link SceneClient#skipFrame}): the engine client neither draws nor presents it and runs the next frame at once.
     *
     * @param time the scene time in milliseconds
     * @return {@code true} if the engine client draws the frame of the pass, {@code false} if the pass skipped it or the window has no framebuffer
     */
    boolean updateClient(long time) {
        this.updateInput(this.passClock.measure(time));
        this.sound.update();
        this.cursor.updateSpeed();

        this.passClock.finish(time);

        if (!this.geometry.hasFramebuffer()) {
            return false;
        }

        if (this.loading.isLoading()) {
            // A graphics change during this pass's input (F5, the options, /graphics) started a load: the next pass draws its first loading
            // frame instead of building the HD scene on a set still loading.
            this.sceneClient.skipFrame();

            return false;
        }

        if (!this.display.takePresentDue()) {
            this.sceneClient.skipFrame();

            return false;
        }

        return true;
    }

    /**
     * Renders the frame of a scene into the window's target, completed with the status overlay and the cursor ({@link ClientFrame#complete}); the engine
     * client presents it afterwards.
     *
     * @param shown the scene whose frame shows ({@link ScrClientScene#drawFrame})
     * @return {@code true} for the frame that ends the run: the playback that {@code --play} started stopped, {@code false} otherwise
     */
    boolean renderFrame(@NotNull ScrClientScene shown) {
        shown.drawFrame();
        this.frame.complete();

        return this.runPacing.isEndingWithPlayback() && !this.playback.isPlaying() && this.playback.getSeekTarget() < 0;
    }

    /**
     * Finishes a run whose frame loop ended normally: saves the live game's replay and reports the automatic playback's end.
     */
    void finishRun() {
        this.replayWriter.saveAtEnd(this.games.findSession());

        ClientSession finished = this.games.findSession();

        if (this.runPacing.isPlaybackStarted() && finished != null) {
            if (finished.isFinished() || finished.getFailureBoundary() != null) {
                LOGGER.info("PLAYBACK END: completed frame " + finished.getLastCompletedFrame() + ", status " + finished.getStatus());
            } else {
                LOGGER.info("PLAYBACK STOPPED: completed frame " + finished.getLastCompletedFrame() + " of " +
                            finished.getReplay().getHeader().getFrames());
            }

            LOGGER.debug("JAVA RNG DIAGNOSTIC: state " + Integer.toUnsignedString(finished.getView().getRandomState()) +
                         ", calls " + finished.getView().getRandomCallCount() +
                         "; original runtime state not collected.");
        }
    }

    /**
     * Ends a run, also after a failure: restores the pointer speed, saves the live game's replay, leaves the running game and closes its session,
     * then closes the menus with their network and releases the client resources; the window and its pointer belong to the engine client.
     */
    private void close() {
        this.cursor.restoreSpeed();

        // An exception out of the frame loop ends the running game too: write its replay before the session goes.
        try {
            this.replayWriter.saveAtEnd(this.games.findSession());
        } catch (RuntimeException exception) {
            LOGGER.warning("LIVE REPLAY SAVE FAILED: " + exception);
        }

        // A failing step is logged and the later steps still run. The session of a network game leaves over the network of the menus, which
        // therefore closes after it; the GL objects go before the windows and the host.
        IgnoreException.execute(
                this::removeClientListeners,
                this::endProfile,
                this.loading::cancel,
                this.exit::closeInterface,
                this.clientStage::leave,
                this.clientStage::close,
                this::closeSession,
                this.glueState::close,
                this.graphics::closeImageSet,
                this.graphics::closeScenes,
                this.contexts::close,
                this.graphics::close
        );
    }

    /**
     * Removes the client-wide input handlers and the listener of the tick watch from the engine client.
     */
    private void removeClientListeners() {
        this.input.close();

        this.sceneClient.getTickWatch().removeListener(this.stallListener);
    }

    private void closeSession() {
        ClientSession running = this.games.findSession();

        if (running != null) {
            running.close();
        }
    }

    /**
     * Ends the profile session of the running game.
     */
    private void endProfile() {
        // The report of the session describes the sources that the client's profile then removes.
        this.clientStage.endProfile();
        this.clientProfile.follow(null);
    }

    /**
     * Routes a key or a typed character of a composition update to the input of the client ({@link ClientInput#routeComposedInput}).
     *
     * @param event the key event or typed character
     */
    private void routeComposedInput(@NotNull InputEvent event) {
        this.input.routeComposedInput(event);
    }

    /**
     * Updates the glue a client frame of a scene shows at the scene time. While no session runs and no game loads, the glue's screens show,
     * opened on first use, at the screen the last game resumes at ({@link GlueState#leaveGame}), which makes their scene current; a game or exit
     * the glue asks for is taken. Once a session exists the one glue stays open with its empty screen over the game ({@link #updateGlueOverGame}).
     *
     * @param time         the scene time in milliseconds
     * @param loadingShown whether the frame is a loading frame of the loading scene ({@link LoadingScene})
     */
    void updateGlue(long time, boolean loadingShown) {
        if (this.games.isLoaded()) {
            this.updateGlueOverGame(time, loadingShown);

            return;
        }

        // While a game loads the glue stays open; a failed start returns to it.
        if (this.requests.isPending()) {
            return;
        }

        this.glueState.openOnFirstUse();

        if (!this.glueState.isOpen()) {
            return;
        }

        this.glueState.leaveGame();

        boolean inside = this.cursor.showGlueCursor();
        GlueGameRequest request = this.glueState.update(time, this.windowPointer.getX(), this.windowPointer.getY(), inside, this.loading.isLoading());

        if (this.glueState.isExitRequested()) {
            this.hostWindow.requestClose();
        }

        if (request != null) {
            this.requests.request(request);
        }
    }

    /**
     * Updates the glue over a running game: a loading frame opens it there, the glue enters the game, which makes the game scene current
     * ({@link GlueScenes#showGame}), and the glue updates while it shows its popup (the options popup of the game menu, a modal dialog) or the
     * loading panel over the game.
     *
     * @param time         the scene time in milliseconds
     * @param loadingShown whether the frame is a loading frame, which shows the loading panel
     */
    private void updateGlueOverGame(long time, boolean loadingShown) {
        if (loadingShown) {
            this.glueState.openOverGame();
        } else {
            this.glueState.enterGame();
        }

        if (!this.glueState.isOverGame() || !loadingShown && !this.glueState.isPopupOpen()) {
            return;
        }

        boolean inside = this.windowPointer.isWithin(this.geometry.getFramebufferWidth(), this.geometry.getFramebufferHeight());

        this.glueState.update(time, this.windowPointer.getX(), this.windowPointer.getY(), inside, loadingShown);
    }

    /**
     * Updates the running game's camera, the screen's parts, the playback and the console for the elapsed time of the pass.
     *
     * @param elapsedMilliseconds the scene time since the previous pass
     */
    private void updateInput(long elapsedMilliseconds) {
        if (!this.games.isLoaded()) {
            return;
        }

        double elapsedSeconds = elapsedMilliseconds / (double) MILLISECONDS_PER_SECOND;
        ClientCamera camera = this.games.requireSession().getCamera();
        GameScreen screen = GameScene.findScreen(this.sceneClient);
        int interfaceTicks = this.passClock.getInterfaceTicks();

        // The client's animated zoom (wheel zoom, /zoom) advances on the scene time before the scroll reads the camera.
        camera.advanceZoom(elapsedSeconds);

        float startX = camera.getX();
        float startY = camera.getY();

        // The screen's parts move the camera by the native scroll and the Center View scroll once per interface tick, at the screen's pointer,
        // and cycle the display palette. Without a game screen the camera does not scroll.
        if (screen != null) {
            screen.updateParts(elapsedMilliseconds, interfaceTicks);
        }

        if (interfaceTicks > 0) {
            LOGGER.debug(() -> "CAMERA SCROLL: " + startX + "," + startY + " -> " + camera.getX() + "," + camera.getY() +
                               " ticks " + interfaceTicks +
                               " edge " + this.screens.getCameraDriver().getScrollEdgeX() + "," +
                               this.screens.getCameraDriver().getScrollEdgeY() +
                               " pointer " + this.windowPointer.getX() + "," + this.windowPointer.getY() +
                               " inWindow " + this.screens.isPointerInWindow() +
                               " view " + this.geometry.getViewWidth() + "x" + this.geometry.getViewHeight());
        }

        this.sessionPlayback.advance(elapsedMilliseconds);

        this.clientStage.checkEnd();

        this.stagedLatency.send();

        // The interface loop pumps the client's timer list once per pass; in game this is the console's step, which then updates the console for
        // the state after the pass's frames. A timer that ends the game (the defeat box's close shows the score screen) leaves no console.
        if (this.games.isConsoleShown()) {
            this.games.requireConsoleView().pumpTimers();
        }

        if (this.games.isConsoleShown()) {
            this.interfaceBuilder.updateConsole();

            if (this.runPacing.isPreparingInterface()) {
                this.consolePainter.prepareInterface();
            }
        }
    }

    /**
     * Loads a replay, a map of the launch options or the game the glue asked for into a new session and renderer, which replace the running ones. A
     * failed load closes what it created and shows the load error.
     *
     * @param game the game to load
     * @return {@code true} if the session of the game was loaded, {@code false} if the load failed
     */
    private boolean loadReplay(@NotNull PendingGame game) {
        ClientSession loadedSession = null;
        WorldRenderer loadedRenderer = null;

        this.playback.setPlaying(false);
        this.warnings.clear();
        this.developerHud.clearError();
        this.placementLayer.clearUnavailableUnitTypes();

        GlueGameRequest request = game.findRequest();

        try {
            ClientOptions.Melee melee = this.options.getMelee();
            LocalFile file = game.findFile();

            if (request != null) {
                loadedSession = this.startGlueGame(request);
            } else if (melee != null && melee.getCampaign() != null && file == null) {
                loadedSession = ClientSession.startCampaign(this.contexts.require().getWork(),
                                                            this.options.requireGameDirectory(), this.contexts.require().getInstallation(),
                                                            melee.getCampaign(), melee.getName(), melee.getSpeed(), melee.findRandomSeed(),
                                                            this.options.getLocale());
            } else if (melee != null && file != null && file.equals(melee.getMap())) {
                MeleeGameSetup setup = melee.isUsingMapSettings()
                                       ? MeleeGameSetup.loadUseMapSettings(file,
                                                                           melee.getName(), melee.getRace(), melee.getSlot(),
                                                                           melee.getSpeed(),
                                                                           this.options.isMapCompatibility())
                                       : MeleeGameSetup.load(file,
                                                             melee.getName(), melee.getRace(),
                                                             melee.getComputers(),
                                                             melee.getSlot(),
                                                             melee.getSpeed(),
                                                             this.options.isMapCompatibility());

                loadedSession = ClientSession.startMelee(this.contexts.require().getWork(),
                                                         this.options.requireGameDirectory(), this.contexts.require().getInstallation(),
                                                         file, setup, melee.findRandomSeed(),
                                                         this.options.getLocale());
            } else if (file != null) {
                loadedSession = ClientSession.load(this.contexts.require().getWork(),
                                                   this.options.requireGameDirectory(), this.contexts.require().getInstallation(),
                                                   file,
                                                   this.options.getLocale());
            } else {
                throw Exceptions.newIOException("The game {0} has no file.", game);
            }

            loadedSession.setAudioSet(this.options.getAudioSet());
            loadedSession.setOriginalUnitVoices(this.options.getSoundSettings().isOriginalUnitVoices());

            if (loadedSession.isLive() && loadedSession.getSaveDirectory() == null) {
                String player = request != null ? request.getPlayerName() : melee != null ? melee.getName() : "";

                if (!player.isEmpty()) {
                    GlueFolders folders = GlueFolders.of(this.options.getInstallLayout());
                    ClientPlayer clientPlayer = this.contexts.require().getPlayer();
                    LocalFolder saveDirectory = loadedSession.isNetworkGame() ? folders.getNetworkSaveDirectory()
                                                                              : folders.getSaveDirectory(clientPlayer);

                    loadedSession.setSaveDirectory(saveDirectory);
                }
            } else if (!loadedSession.isLive()) {
                // The saved games of a replay played back go into the run player's single-player folder.
                GlueFolders folders = GlueFolders.of(this.options.getInstallLayout());

                loadedSession.setSaveDirectory(folders.getSaveDirectory(this.contexts.require().getPlayer()));
            }

            this.geometry.attachCamera(loadedSession.getCamera());

            GameViewport viewport = this.geometry.getViewport();

            // A replay starts on the start screen of the native scale's screen size.
            float startZoom = loadedSession.getCamera().getNativeZoom();

            loadedSession.setScreenSize(viewport.getViewTileWidth(startZoom), viewport.getViewTileHeight(startZoom));
            loadedSession.setInteractiveReplay(!this.options.isHidden());
            loadedSession.setReplaySpeedSetting(this.options.getGameSpeed());

            if (!this.options.isInspectMap()) {
                // The game writes its message lines from the first frame: the client's text tables (reloaded when the session locale differs) and the
                // display layout are installed before the start.
                ClientContext client = this.contexts.require();

                loadedSession.setTextTables(client.getTextTables(loadedSession.getLocale()));
                loadedSession.setMusicRotation(client.getMusicRotation());
                // A game that replaces a running one (a restart) keeps cheat flags of that game, else of the last game that ended.
                loadedSession.setPreviousCheatFlags(this.games.isLoaded() ? this.games.requireSession().getView().getCheatFlags()
                                                                               : client.getCheatFlags());
                loadedSession.setPlayerColorMode(client.getPlayerColorMode());
                loadedSession.setAudio(client.getAudio());

                loadedSession.setHostTickClock(this.runPacing.createTickClock());
                loadedSession.setInterfaceClock(this.sceneClient::getTime);
                loadedSession.setSoundCodecs(this.sceneClient.getPlatform().getSoundCodecs());
                loadedSession.setMessageLayout(MessageAreaUtils.createTextLayout(client.getGameFonts().getFont(InterfaceFonts.NORMAL),
                                                                                 () -> ConsoleLayout.INTERFACE_WIDTH - MESSAGE_TEXT_WIDTH_RESERVE));

                loadedSession.startReplay();

                if (loadedSession.isSavedGame()) {
                    this.showSavedScreen(loadedSession);
                }
            }

            for (int previewStep = 0; previewStep < this.options.getPreviewSteps(); previewStep++) {
                if (!loadedSession.stepFrame()) {
                    break;
                }
            }

            if (this.options.getPreviewSteps() > 0) {
                LOGGER.debug("REPLAY STATE: completed frame " + loadedSession.getLastCompletedFrame() +
                             ", state frame " + loadedSession.getView().getCurrentFrame() +
                             ", turn marker count " + loadedSession.getView().getCommandDispatchMarkerCount() +
                             ", status " + loadedSession.getStatus());
                LOGGER.debug("JAVA RNG DIAGNOSTIC: state " + Integer.toUnsignedString(loadedSession.getView().getRandomState()) +
                             ", enabled " + loadedSession.getView().getRandomEnabled() +
                             ", calls " + loadedSession.getView().getRandomCallCount() +
                             "; original runtime state not collected.");
            }

            if (this.options.getFocusUnit() >= loadedSession.getPlacements().size()) {
                throw Exceptions.newIOException("Focus unit index {0} exceeds the loaded unit count {1}",
                                                this.options.getFocusUnit(), loadedSession.getPlacements().size());
            }

            GameMap map = loadedSession.getView().getMap();
            IntUnaryOperator tileIds = loadedSession.getView().createTileReader();
            int[] tiles = new int[map.getWidth() * map.getHeight()];

            for (int tileIndex = 0; tileIndex < tiles.length; tileIndex++) {
                tiles[tileIndex] = tileIds.applyAsInt(tileIndex);
            }

            loadedRenderer = new WorldRenderer(this.hostWindow.getGraphicsDevice());
            loadedRenderer.loadMap(this.contexts.require().getResources(),
                                   loadedSession.getGameData().getGameDefinition().getContentDefinition(),
                                   map.getTileset(), map.getWidth(), map.getHeight(), tiles);

            int loadedFrameCount = 0;

            this.geometry.attachCamera(loadedSession.getCamera());

            if (this.options.getFocusUnit() >= 0) {
                ChkUnit focusUnit = loadedSession.getPlacements().get(this.options.getFocusUnit());
                ClientCamera camera = loadedSession.getCamera();

                camera.zoomAt(1 / camera.getZoom(),
                              this.geometry.getViewWidth() / CENTER_FLOAT_DIVISOR, this.geometry.getViewHeight() / CENTER_FLOAT_DIVISOR);
                camera.centerOn(focusUnit.getX(), focusUnit.getY());

                ChkUnit inspectedUnit = loadedSession.selectPlacementForInspection(this.options.getFocusUnit());

                loadedFrameCount = loadedRenderer.getUnitFrameCount(inspectedUnit.getUnitId());

                if (this.options.getUnitFrame() >= loadedFrameCount) {
                    throw Exceptions.newIOException("GRP frame {0} exceeds the selected unit frame count {1}",
                                                    this.options.getUnitFrame(), loadedFrameCount);
                }

                LOGGER.debug("FOCUS UNIT: index " + this.options.getFocusUnit() + ", type " + inspectedUnit.getUnitId() +
                             ", owner " + inspectedUnit.getOwner() + ", position " + inspectedUnit.getX() + "," + inspectedUnit.getY() +
                             ", manual GRP frame " + this.options.getUnitFrame() + "/" + loadedFrameCount +
                             ", mirrored " + this.options.isMirrorUnit());
            }

            LoadedGame previousGame = this.games.findGame();
            ClientSession previousSession = this.games.findSession();
            WorldRenderer previousRenderer = this.graphics.requireRenderer();

            if (previousSession != null) {
                // A previous live game that ended without writing its replay writes it now, before its session closes.
                this.replayWriter.saveAtEnd(this.games.findSession());
            }

            this.triggerSounds.stop();

            GamePresenter presenter = new GamePresenter(loadedSession, loadedRenderer, this.sceneClient, this.options, this.games, viewport,
                                                        this.screens.getCameraDriver(), this.triggerSounds, this.localInput,
                                                        this.clientStage, this.endNotice);

            OutcomeDialogs outcomes = new OutcomeDialogs(loadedSession, this.sceneClient, this.games, this.contexts, this.triggerSounds,
                                                         this.warnings, this.scoreScreens);

            if (previousGame != null) {
                previousGame.getOutcomes().close();
            }

            // The loaded session and renderer are installed before the previous ones close.
            LoadedGame loadedGame = new LoadedGame(loadedSession, presenter, outcomes, new ActionRates(loadedSession, this.options));

            this.games.setGame(loadedGame);
            this.graphics.setRenderer(loadedRenderer);

            loadedSession.setPresentationSink(presenter);

            this.replayWriter.startSession();

            this.clientStage.leave();

            // The HD image set stays resident (ClientContext); only the scene of the previous map closes. A failing close is logged and the later
            // ones still run.
            IgnoreException.execute(
                    this.graphics::closeScenes,
                    previousRenderer::close,
                    () -> {
                        if (previousSession != null) {
                            this.contexts.require().keepGlobalState(previousSession);
                            previousSession.close();
                        }
                    }
            );

            this.sound.startGameMusic(loadedSession);
            this.gameClientState.resetGameInterface();

            this.games.resetConsole();

            if (loadedSession.isLive()) {
                // A live game runs at once.
                this.playback.setPlaying(true);
            }

            this.exit.closeInterface();
            this.interfaceBuilder.open(loadedGame);

            this.inspection.load(this.options.getUnitFrame(), loadedFrameCount, this.options.isMirrorUnit(), this.options.getImageAnimation());

            ImageScriptPreview preview = this.options.getImageAnimation() >= 0 && this.inspection.startPreview(this.games.findSession())
                                         ? this.inspection.getPreview()
                                         : null;

            if (preview != null) {
                this.playback.setPlaying(false);

                for (int invocationIndex = 0; invocationIndex < this.options.getImageSteps() &&
                                              preview.getStopReason() == null && !preview.isEnded(); invocationIndex++) {
                    preview.step();
                }

                LOGGER.debug("IMAGE PREVIEW: script " + preview.getScriptId() +
                             ", animation " + preview.getImage().getAnimationType() +
                             ", frame " + preview.getImage().getDrawnFrameIndex() +
                             ", wait " + preview.getImage().getWait() +
                             ", images " + preview.getSprite().getImages().size() +
                             ", calls " + preview.getInvocationCount() +
                             ", status " + (preview.getStopReason() != null ? preview.getStopReason() : preview.isEnded() ? "ended" : "ready") +
                             ", world frame " + this.games.requireSession().getView().getCurrentFrame());
            }

            if (this.options.getFocusUnit() < 0) {
                this.games.requireSession().getCamera().fitMap();
            }

            if (this.games.requireSession().isLive()) {
                this.centerOnStartLocation();
            }

            ClientCamera loadedCamera = this.games.requireSession().getCamera();

            if (!Float.isNaN(this.options.getZoom())) {
                loadedCamera.zoomAt(this.options.getZoom() / loadedCamera.getZoom(),
                                    this.geometry.getViewWidth() / CENTER_FLOAT_DIVISOR, this.geometry.getViewHeight() / CENTER_FLOAT_DIVISOR);
            } else if (!this.games.requireSession().isLive() && this.options.getFocusUnit() < 0) {
                loadedCamera.setNativeZoom();

                int[] start = this.games.requireSession().placeStartScreen(viewport.getViewTileWidth(loadedCamera.getZoom()),
                                                                           viewport.getViewTileHeight(loadedCamera.getZoom()));

                if (start != null) {
                    this.setCameraTopLeft(start[START_SCREEN_X_INDEX], start[START_SCREEN_Y_INDEX]);
                }
            }

            if (!Float.isNaN(this.options.getCameraX())) {
                loadedCamera.centerOn(this.options.getCameraX(), this.options.getCameraY());
            }

            LOGGER.info((this.games.requireSession().isLive() ? "MAP LOADED: " : "REPLAY LOADED: ") + game + " | " + map.getWidth() + "x" +
                        map.getHeight() + " tiles | " + this.games.requireSession().getPlacements().size() + " map placements");
            LOGGER.debug("INITIALIZATION INPUTS: " + this.games.requireSession().getInitializationRequests().size() +
                         " THG2/UNIT records; " + this.games.requireSession().getStatus());

            return true;
        } catch (IOException | RuntimeException exception) {
            if (loadedRenderer != null && loadedRenderer != this.graphics.findRenderer()) {
                loadedRenderer.close();
            }

            if (loadedSession != null && loadedSession != this.games.findSession()) {
                loadedSession.close();
            }

            String message = "Load failed: " + exception.getMessage();

            this.developerHud.showError(message);
            LOGGER.error(message);

            this.glueState.showReplayLoadError();

            this.clientStage.leave();
            this.clientStage.failLoad(exception);

            return false;
        }
    }

    /**
     * Starts a campaign mission or custom game the glue asked for.
     *
     * @param request the game the glue asked for
     * @return the started session
     * @throws IOException if the request has no map or file, the data directory holds no data pack, the client resources cannot be opened or the game cannot be loaded
     */
    private @NotNull ClientSession startGlueGame(@NotNull GlueGameRequest request) throws IOException {
        LocalFile map = request.getPath();

        this.scoreScreens.setClassicLimits(false);

        switch (request.getKind()) {
            case MELEE, USE_MAP_SETTINGS -> {
                if (map == null) {
                    throw Exceptions.newIOException("The custom game has no map.");
                }

                MeleeGameSetup setup = request.getKind() == GlueGameRequest.Kind.USE_MAP_SETTINGS
                                       ? MeleeGameSetup.loadUseMapSettings(map,
                                                                           request.getPlayerName(), request.getRace(), 0,
                                                                           this.options.getGameSpeed(),
                                                                           this.options.isMapCompatibility())
                                       : MeleeGameSetup.load(map,
                                                             request.getPlayerName(), request.getRace(),
                                                             request.getComputerRaces(),
                                                             0,
                                                             this.options.getGameSpeed(),
                                                             this.options.isMapCompatibility());

                GameTemplate template = request.getTemplate();

                if (request.getKind() == GlueGameRequest.Kind.MELEE && template != null) {
                    setup.setTemplate(template);
                } else if (request.getKind() == GlueGameRequest.Kind.USE_MAP_SETTINGS) {
                    setup.setHumanSlotComputers(request.getComputerRaces());
                }

                setup.setClassicLimits(!this.options.isExtendedUnitLimits());
                this.scoreScreens.setClassicLimits(setup.isClassicLimits());

                return ClientSession.startMelee(this.contexts.require().getWork(),
                                                this.options.requireGameDirectory(), this.contexts.require().getInstallation(),
                                                map, setup, null,
                                                this.options.getLocale());
            }
            case NETWORK -> {
                LocalFolder gameDirectory = this.options.requireGameDirectory();
                ClientContext context = this.contexts.require();

                return startNetworkGame(context, request, gameDirectory, this.options.getLocale(), this.build);
            }
            case SAVED_GAME -> {
                if (map == null) {
                    throw Exceptions.newIOException("The saved game has no file.");
                }

                return ClientSession.startSavedGame(this.contexts.require().getWork(),
                                                    this.options.requireGameDirectory(), this.contexts.require().getInstallation(),
                                                    map, this.options.getInstallLayout().getFiles(),
                                                    this.options.getLocale());
            }
            default -> {
                return ClientSession.startCampaign(this.contexts.require().getWork(),
                                                   this.options.requireGameDirectory(), this.contexts.require().getInstallation(),
                                                   Integer.toString(request.getCampaignMission()),
                                                   request.getPlayerName(),
                                                   this.options.getGameSpeed(), null,
                                                   this.options.getLocale());
            }
        }
    }

    /**
     * Starts the live camera at the native scale on the game start's screen of the local player
     * ({@link ClientSession#placeStartScreen}), which keeps the whole-tile snap.
     */
    private void centerOnStartLocation() {
        ClientCamera camera = this.games.requireSession().getCamera();

        camera.setNativeZoom();

        GameViewport viewport = this.geometry.getViewport();
        int[] start = this.games.requireSession().placeStartScreen(viewport.getViewTileWidth(camera.getZoom()),
                                                                   viewport.getViewTileHeight(camera.getZoom()));

        if (start == null) {
            return;
        }

        this.setCameraTopLeft(start[START_SCREEN_X_INDEX], start[START_SCREEN_Y_INDEX]);
        LOGGER.info("LIVE START: player " + this.games.requireSession().getLocalPlayer() + ", start screen " + start[START_SCREEN_X_INDEX] + "," +
                    start[START_SCREEN_Y_INDEX] + ", camera " + Math.round(camera.screenToWorldX(viewport.getGameLeft())) + "," +
                    Math.round(camera.getY()) + " viewport " + camera.getViewportWidth() + "x" + camera.getViewportHeight());
    }

    /**
     * Queues what the client's scenes have to load: a game that waits for its load ({@link GameLoadTask}). Without one, and while the window's
     * framebuffer has a size, makes sure the image set of the selected graphics loads (at startup and after a graphics change) and creates the HD
     * scene of a new game (its map terrain loads with it). While a task runs, the loading scene shows the loading frame ({@link LoadingScene})
     * instead of the glue or the game, whose input and simulation wait.
     *
     * @param loading the loading service of the loading scene
     */
    void prepareLoading(@NotNull LoadingService loading) {
        PendingGame game = this.requests.findPending();

        if (game != null) {
            loading.enqueue(new GameLoadTask(this, game));

            return;
        }

        if (this.geometry.hasFramebuffer()) {
            this.graphics.prepareLoading(loading);
        }
    }

    /**
     * Asks the user for the files that the load of a waiting game reads ({@link PendingGame#findFiles}) as far as they lie outside the folders of
     * the mod.
     *
     * @param game the waiting game
     * @return the future of the answer, complete if there was nothing to ask
     */
    @NotNull CompletableFuture<@NotNull PermissionStatus> requestFiles(@NotNull PendingGame game) {
        List<LocalFile> files = game.findFiles(this.options.getInstallLayout().getFiles());
        Permissions permissions = this.sceneClient.getRun().getContext().getPermissions();

        return permissions.request(files.stream().map(file -> Permission.ofReadFile(file.getLocation())).toArray(Permission[]::new));
    }

    /**
     * Pans a restored session to its saved screen position.
     *
     * @param restored the restored session
     */
    private void showSavedScreen(@NotNull ClientSession restored) {
        LocalView view = restored.getPresentation().getInterfaceLink().getLocalView();

        GameScreenCamera.ofPlayView(restored.getCamera(), this.geometry.getViewport()).moveTo(view.getScreenX(), view.getScreenY());
    }

}
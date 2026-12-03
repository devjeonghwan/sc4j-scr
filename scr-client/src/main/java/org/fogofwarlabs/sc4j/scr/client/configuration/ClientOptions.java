package org.fogofwarlabs.sc4j.scr.client.configuration;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.manifest.settings.BooleanSetting;
import org.fogofwarlabs.sc4j.manifest.settings.DecimalPair;
import org.fogofwarlabs.sc4j.manifest.settings.DecimalSetting;
import org.fogofwarlabs.sc4j.manifest.settings.IntegerPair;
import org.fogofwarlabs.sc4j.manifest.settings.IntegerSetting;
import org.fogofwarlabs.sc4j.manifest.settings.SettingDefinition;
import org.fogofwarlabs.sc4j.manifest.settings.StringSetting;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.scr.client.ReplayPlayback;
import org.fogofwarlabs.sc4j.scr.client.audio.SoundSettings;
import org.fogofwarlabs.sc4j.scr.client.ui.input.HotkeyProfile;
import org.fogofwarlabs.sc4j.scr.data.format.casc.SoundPathResolver;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.fogofwarlabs.sc4j.scr.render.hd.HdRenderAssets;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

/**
 * Holds the client's launch options ({@link ScrLaunchOptions}) over the run's options and engine display settings, and checks the rules between
 * launch options.
 */
public final class ClientOptions {
    /**
     * The defaults of the values that the run's options set as well ({@link ScrOptions}): the HD graphics with HD lighting, the remastered audio,
     * the game speed of the menus, the menu settings of the unit limits and the custom hotkeys, the cursor confined to the window, the strict map
     * rules, the log threshold and the rolling log file of a visible run.
     */
    static final @NotNull GraphicsChoice DEFAULT_RENDERER = GraphicsChoice.HD;
    static final boolean DEFAULT_HD_LIGHTING = true;
    static final @NotNull SoundPathResolver.AudioSet DEFAULT_AUDIO_SET = SoundPathResolver.AudioSet.REMASTERED;
    static final int DEFAULT_GAME_SPEED = 4;
    static final boolean DEFAULT_EXTENDED_UNIT_LIMITS = true;
    static final boolean DEFAULT_CUSTOM_HOTKEYS = true;
    static final boolean DEFAULT_MOUSE_CONFINE = true;
    static final boolean DEFAULT_MAP_COMPATIBILITY = false;
    static final @NotNull LogLevel DEFAULT_LOG_LEVEL = LogLevel.INFO;
    static final boolean DEFAULT_LOG_FILE = true;

    private static final @NotNull Logger LOGGER = Logger.of(ClientOptions.class);

    private static final int DEFAULT_WINDOW_WIDTH = 1280;
    private static final int DEFAULT_WINDOW_HEIGHT = 800;

    private static final int SMOKE_FRAME_LIMIT = 120;

    private static final @NotNull String CONSOLE_REPLAY_SUFFIX = ":replay";
    private static final @NotNull String HD_CONSOLE_CENTERED = "centered";

    /**
     * The launch command option, the prefix and the complete pattern of the launch-only {@code /wait N} command that holds the next launch
     * commands for game frames, and the frame count reported for any other command.
     */
    private static final @NotNull String COMMAND_OPTION = "--command";
    private static final @NotNull String LAUNCH_WAIT_PREFIX = "/wait ";
    private static final @NotNull String LAUNCH_WAIT_PATTERN = "/wait [0-9]+";
    private static final long NO_LAUNCH_WAIT = -1;

    private static final @NotNull String DEFAULT_MELEE_RACE = "terran";
    private static final @NotNull String DEFAULT_MELEE_COMPUTERS = "";
    private static final @NotNull String DEFAULT_PLAYER_NAME = "Player";

    /**
     * A single-player game against computer players ({@code --melee}), with the map's own settings ({@code --ums}),
     * or a built-in campaign mission ({@code --campaign}).
     */
    public static final class Melee {
        private final @NotNull Path map;
        private final @Nullable String campaign;
        private final boolean usingMapSettings;

        private final @NotNull String name;
        private final @NotNull String race;
        private final int slot;
        private final @NotNull String computers;

        private final int speed;
        private final @Nullable Path save;

        /**
         * Creates a {@link Melee} instance.
         * <p>
         * With a campaign mission the map is the {@code --campaign} argument, used only as the session and replay file name. With the map's own
         * settings the slot is the index among the map's human slots.
         *
         * @param map              the map archive or raw {@code .chk}
         * @param campaign         the built-in campaign mission ({@code --campaign}: index, launch name such as {@code bw-terran-1}, or {@code list})
         * @param usingMapSettings whether the map's own settings fix players, races and forces ({@code --ums})
         * @param name             the human player's name ({@code --name})
         * @param race             the human race: {@code terran}, {@code zerg}, {@code protoss} or {@code random} ({@code --race})
         * @param slot             the human player's slot ({@code --slot})
         * @param computers        the comma-separated computer races ({@code --computer})
         * @param speed            the game speed {@code 0..6}, {@code 6 = Fastest} ({@code --game-speed})
         * @param save             where the replay is saved at the end, or {@code null} for the default path ({@code --save})
         */
        Melee(@NotNull Path map, @Nullable String campaign, boolean usingMapSettings,
              @NotNull String name, @NotNull String race, int slot,
              @NotNull String computers,
              int speed,
              @Nullable Path save) {
            this.map              = map;
            this.campaign         = campaign;
            this.usingMapSettings = usingMapSettings;

            this.name      = name;
            this.race      = race;
            this.slot      = slot;
            this.computers = computers;

            this.speed = speed;
            this.save  = save;
        }

        /**
         * @return the map path
         */
        public @NotNull Path getMap() {
            return this.map;
        }

        /**
         * @return the campaign identifier, or {@code null} when absent
         */
        public @Nullable String getCampaign() {
            return this.campaign;
        }

        /**
         * @return {@code true} if the map supplies game rules, {@code false} otherwise
         */
        public boolean isUsingMapSettings() {
            return this.usingMapSettings;
        }

        /**
         * @return the local player name
         */
        public @NotNull String getName() {
            return this.name;
        }

        /**
         * @return the local player race
         */
        public @NotNull String getRace() {
            return this.race;
        }

        /**
         * @return the local player slot
         */
        public int getSlot() {
            return this.slot;
        }

        /**
         * @return the computer-player specification
         */
        public @NotNull String getComputers() {
            return this.computers;
        }

        /**
         * @return the initial game speed
         */
        public int getSpeed() {
            return this.speed;
        }

        /**
         * @return the replay destination, or {@code null} to use the default path
         */
        public @Nullable Path getSave() {
            return this.save;
        }
    }

    /**
     * Creates a {@link ClientOptions} instance from the values of the launch options ({@link ScrLaunchOptions#SCHEMA}) and the replay of the
     * launch request: the run's options and engine display settings first, then the launch options given, with relative paths and the client
     * folders below a given root. A hidden run and {@code --help} read nothing of the run and keep nothing the menus choose.
     *
     * @param launchOptions the values of the launch options, of {@link ScrLaunchOptions#SCHEMA}
     * @param replay        the replay of the launch request, or {@code null} for none
     * @param layout        the client root and its folders
     * @param run           the store of the run's options ({@link ScrOptions}) and engine settings (vertical sync, window mode) the client starts
     *                      from and keeps the menus' choices in, or {@code null} for a client without a run
     * @return the created {@link ClientOptions} instance
     * @throws IllegalArgumentException if a launch option needs or excludes another one, or a value of a composite form is out of its range
     */
    public static @NotNull ClientOptions create(@NotNull SettingValues launchOptions, @Nullable Path replay, @NotNull InstallLayout layout,
                                                @Nullable OptionStore run) {
        boolean hidden = isSet(launchOptions, ScrLaunchOptions.HIDDEN);
        boolean help = isSet(launchOptions, ScrLaunchOptions.HELP);
        Integer frames = launchOptions.find(ScrLaunchOptions.FRAMES.getKey());
        int frameLimit = frames != null ? frames : isSet(launchOptions, ScrLaunchOptions.SMOKE) ? SMOKE_FRAME_LIMIT : 0;
        float contentScale = readScale(launchOptions, ScrLaunchOptions.CONTENT_SCALE, "--content-scale", 1);

        String data = launchOptions.find(ScrLaunchOptions.DATA.getKey());
        InstallLayout.DataDirectory dataDirectory = data == null ? null : new InstallLayout.DataDirectory(layout.resolveUserPath(Path.of(data)), "--data");
        String dataDirectorySetting = null;
        Path replayPath = replay == null ? null : layout.resolveUserPath(replay);
        String screenshot = launchOptions.find(ScrLaunchOptions.SCREENSHOT.getKey());
        Path screenshotPath = screenshot == null ? null : layout.resolveUserPath(Path.of(screenshot));

        int previewSteps = readInteger(launchOptions, ScrLaunchOptions.PREVIEW_STEPS, 0);
        int focusUnit = readInteger(launchOptions, ScrLaunchOptions.FOCUS_UNIT, -1);
        int unitFrame = readInteger(launchOptions, ScrLaunchOptions.UNIT_FRAME, 0);
        boolean mirrorUnit = isSet(launchOptions, ScrLaunchOptions.MIRROR_UNIT);
        int imageAnimation = readInteger(launchOptions, ScrLaunchOptions.IMAGE_ANIMATION, -1);
        int imageSteps = readInteger(launchOptions, ScrLaunchOptions.IMAGE_STEPS, 0);
        boolean inspectMap = isSet(launchOptions, ScrLaunchOptions.INSPECT_MAP);
        boolean noGrab = readFlag(launchOptions, ScrLaunchOptions.NO_GRAB, !DEFAULT_MOUSE_CONFINE);
        boolean mapCompatibility = readFlag(launchOptions, ScrLaunchOptions.MAP_COMPATIBILITY, DEFAULT_MAP_COMPATIBILITY);

        boolean playRequested = isSet(launchOptions, ScrLaunchOptions.PLAY);
        String speed = launchOptions.find(ScrLaunchOptions.SPEED.getKey());
        int speedIndex = speed == null ? ReplayPlayback.getNormalSpeedIndex() : ReplayPlayback.parseSpeed(speed);
        List<Integer> seekTargets = launchOptions.find(ScrLaunchOptions.SEEK.getKey());
        long[] seekFrames = seekTargets == null ? new long[0] : seekTargets.stream().mapToLong(Integer::longValue).toArray();
        long seekFrame = seekFrames.length == 0 ? -1 : seekFrames[0];

        DecimalPair camera = launchOptions.find(ScrLaunchOptions.CAMERA.getKey());
        float cameraX = camera == null ? Float.NaN : (float) camera.getFirst();
        float cameraY = camera == null ? Float.NaN : (float) camera.getSecond();
        float zoom = readScale(launchOptions, ScrLaunchOptions.ZOOM, "--zoom", Float.NaN);

        if (camera != null && (!Float.isFinite(cameraX) || !Float.isFinite(cameraY))) {
            throw Exceptions.newIllegalArgumentException("--camera coordinates must be finite.");
        }

        String console = launchOptions.find(ScrLaunchOptions.CONSOLE.getKey());
        boolean consoleReplayControls = console != null && console.endsWith(CONSOLE_REPLAY_SUFFIX);
        String consoleSlot = consoleReplayControls ? console.substring(0, console.length() - CONSOLE_REPLAY_SUFFIX.length()) : console;
        int consolePlayer = consoleSlot == null ? -1 : ClientValuesUtils.parseInteger("--console", consoleSlot);

        GraphicsChoice renderer = launchOptions.find(ScrLaunchOptions.RENDERER.getKey());
        HdRenderAssets.Quality sceneQuality = (renderer == null ? DEFAULT_RENDERER : renderer).getQuality();
        boolean hdLighting = readFlag(launchOptions, ScrLaunchOptions.HD_LIGHTING, DEFAULT_HD_LIGHTING);
        String hdSkinChoice = launchOptions.find(ScrLaunchOptions.HD_SKIN.getKey());
        String hdSkin = hdSkinChoice == null ? null : ClientValuesUtils.parseHdSkin("--hd-skin", hdSkinChoice);
        SoundPathResolver.AudioSet requestedAudioSet = launchOptions.find(ScrLaunchOptions.AUDIO.getKey());
        SoundPathResolver.AudioSet audioSet = requestedAudioSet == null ? DEFAULT_AUDIO_SET : requestedAudioSet;
        LogLevel requestedLogLevel = launchOptions.find(ScrLaunchOptions.LOG_LEVEL.getKey());
        LogLevel logLevel = requestedLogLevel == null ? DEFAULT_LOG_LEVEL : requestedLogLevel;
        String locale = launchOptions.find(ScrLaunchOptions.LOCALE.getKey());

        DecimalPair pointer = launchOptions.find(ScrLaunchOptions.POINTER.getKey());
        float pointerX = pointer == null ? Float.NaN : (float) pointer.getFirst();
        float pointerY = pointer == null ? Float.NaN : (float) pointer.getSecond();
        String debugLayers = launchOptions.find(ScrLaunchOptions.DEBUG.getKey());
        IntegerPair window = launchOptions.find(ScrLaunchOptions.WINDOW.getKey());
        int windowWidth = window == null ? DEFAULT_WINDOW_WIDTH : window.getFirst();
        int windowHeight = window == null ? DEFAULT_WINDOW_HEIGHT : window.getSecond();
        List<String> requestedCommands = launchOptions.find(ScrLaunchOptions.COMMAND.getKey());
        List<String> commands = requestedCommands == null ? List.of() : requestedCommands;

        if (pointer != null && (!Float.isFinite(pointerX) || !Float.isFinite(pointerY))) {
            throw Exceptions.newIllegalArgumentException("--pointer coordinates must be finite.");
        }

        // The count of a launch wait is checked here, so the frame loop reads a valid count.
        for (String command : commands) {
            getLaunchWaitFrames(command);
        }

        String melee = launchOptions.find(ScrLaunchOptions.MELEE.getKey());
        String ums = launchOptions.find(ScrLaunchOptions.UMS.getKey());
        String campaign = launchOptions.find(ScrLaunchOptions.CAMPAIGN.getKey());
        String save = launchOptions.find(ScrLaunchOptions.SAVE.getKey());
        Path meleeMap = null;

        if ((melee != null ? 1 : 0) + (ums != null ? 1 : 0) + (campaign != null ? 1 : 0) > 1) {
            throw Exceptions.newIllegalArgumentException("--melee, --ums and --campaign exclude each other.");
        }

        if (melee != null) {
            meleeMap = layout.resolveUserPath(Path.of(melee));
        }

        if (ums != null) {
            meleeMap = layout.resolveUserPath(Path.of(ums));
        }

        if (campaign != null) {
            meleeMap = Path.of(campaign);
        }

        if (hidden && frameLimit == 0 && !help) {
            throw Exceptions.newIllegalArgumentException("--hidden requires --smoke or --frames to ensure the client exits.");
        }

        if (isGiven(launchOptions, ScrLaunchOptions.CONTENT_SCALE) && !hidden && !help) {
            throw Exceptions.newIllegalArgumentException("--content-scale requires --hidden.");
        }

        if (focusUnit >= 0 && replayPath == null && !help) {
            throw Exceptions.newIllegalArgumentException("--focus-unit requires --replay.");
        }

        if (seekFrame >= 0 && (replayPath == null || inspectMap || focusUnit >= 0) && !help) {
            throw Exceptions.newIllegalArgumentException("--seek requires --replay without map or unit inspection.");
        }

        if (playRequested && (replayPath == null || inspectMap || focusUnit >= 0) && !help) {
            throw Exceptions.newIllegalArgumentException("--play requires --replay without map or unit inspection.");
        }

        if (isGiven(launchOptions, ScrLaunchOptions.PREVIEW_STEPS) && replayPath == null && !help) {
            throw Exceptions.newIllegalArgumentException("--preview-steps requires --replay.");
        }

        if ((isGiven(launchOptions, ScrLaunchOptions.UNIT_FRAME) || mirrorUnit) && focusUnit < 0 && !help) {
            throw Exceptions.newIllegalArgumentException("--unit-frame and --mirror-unit require --focus-unit.");
        }

        if (imageAnimation >= 0 && (focusUnit < 0 || isGiven(launchOptions, ScrLaunchOptions.UNIT_FRAME) || mirrorUnit) && !help) {
            throw Exceptions.newIllegalArgumentException("--image-animation requires --focus-unit and cannot combine with manual frame or " +
                                                         "mirror options.");
        }

        if (isGiven(launchOptions, ScrLaunchOptions.IMAGE_STEPS) && imageAnimation < 0 && !help) {
            throw Exceptions.newIllegalArgumentException("--image-steps requires --image-animation.");
        }

        if ((!Float.isNaN(cameraX) || !Float.isNaN(zoom)) && replayPath == null && !help) {
            throw Exceptions.newIllegalArgumentException("--camera and --zoom require --replay.");
        }

        if (consolePlayer >= 0 && (replayPath == null || inspectMap || focusUnit >= 0) && !help) {
            throw Exceptions.newIllegalArgumentException("--console requires --replay without map or unit inspection.");
        }

        if (!Float.isNaN(pointerX) && replayPath == null && meleeMap == null && !help) {
            throw Exceptions.newIllegalArgumentException("--pointer requires --replay, --melee, --ums or --campaign.");
        }

        String hotkeyProfile = HotkeyProfile.DEVICE;
        Map<Integer, Integer> hotkeys = new HashMap<>();
        boolean extendedUnitLimits = DEFAULT_EXTENDED_UNIT_LIMITS;
        boolean customHotkeys = DEFAULT_CUSTOM_HOTKEYS;
        int gameSpeed = DEFAULT_GAME_SPEED;
        Map<String, Object> createGame = Map.of();
        Boolean logFile = null;

        GraphicsSettings graphics = new GraphicsSettings();
        SoundSettings sound = new SoundSettings();
        InterfaceSettings interfaceSettings = new InterfaceSettings();

        // A hidden run opens no tips at a mission start unless its options ask for them, as it writes no log file unless asked.
        if (hidden) {
            interfaceSettings.setTipsShown(false);
        }

        // The run's options and engine display settings first (visible windows only), then only the launch options actually given.
        OptionStore store = hidden || help ? null : run;

        if (store != null) {
            graphics.setVsync(OptionStore.readVsync(store.getEngineSettings()));
            graphics.setWindowMode(OptionStore.readWindowMode(store.getEngineSettings()));

            try {
                ClientSettings settings = ClientSettings.load(store.getOptions());

                settings.applyTo(graphics);
                settings.applyTo(sound);
                settings.applyTo(interfaceSettings);

                if (settings.hasRenderer() && !isGiven(launchOptions, ScrLaunchOptions.RENDERER)) {
                    sceneQuality = settings.getRendererQuality();
                }

                if (settings.hasHdSkin() && !isGiven(launchOptions, ScrLaunchOptions.HD_SKIN)) {
                    hdSkin = settings.getHdSkin();
                }

                if (settings.getHdLighting() != null && !isGiven(launchOptions, ScrLaunchOptions.HD_LIGHTING)) {
                    hdLighting = settings.getHdLighting();
                }

                if (settings.getAudioSet() != null && !isGiven(launchOptions, ScrLaunchOptions.AUDIO)) {
                    audioSet = settings.getAudioSet();
                }

                if (settings.getExtendedUnitLimits() != null) {
                    extendedUnitLimits = settings.getExtendedUnitLimits();
                }

                if (settings.getCustomHotkeys() != null) {
                    customHotkeys = settings.getCustomHotkeys();
                }

                if (settings.getGameSpeed() != null) {
                    gameSpeed = settings.getGameSpeed();
                }

                createGame = settings.getCreateGame();

                if (settings.getMouseConfine() != null && !isGiven(launchOptions, ScrLaunchOptions.NO_GRAB)) {
                    noGrab = !settings.getMouseConfine();
                }

                if (settings.getMapCompatibility() != null && !isGiven(launchOptions, ScrLaunchOptions.MAP_COMPATIBILITY)) {
                    mapCompatibility = settings.getMapCompatibility();
                }

                if (settings.getHotkeyProfile() != null) {
                    hotkeyProfile = settings.getHotkeyProfile();
                }

                hotkeys.putAll(settings.getHotkeys());

                if (settings.getSpeedIndex() != null && !isGiven(launchOptions, ScrLaunchOptions.SPEED)) {
                    speedIndex = settings.getSpeedIndex();
                }

                if (settings.getLocale() != null && !isGiven(launchOptions, ScrLaunchOptions.LOCALE)) {
                    locale = settings.getLocale();
                }

                if (settings.getLogLevel() != null && !isGiven(launchOptions, ScrLaunchOptions.LOG_LEVEL)) {
                    logLevel = settings.getLogLevel();
                }

                if (settings.getLogFile() != null) {
                    logFile = settings.getLogFile();
                }

                dataDirectorySetting = settings.getDataDirectory();

            } catch (RuntimeException exception) {
                LOGGER.warning("OPTIONS IGNORED: {0}", exception.getMessage());
            }
        }

        // A window size on the command line and the hidden runs keep a window.
        if (hidden || window != null) {
            graphics.setWindowMode(GraphicsSettings.WINDOWED);
        }

        GraphicsSettings.Vsync requestedVsync = launchOptions.find(ScrLaunchOptions.VSYNC.getKey());
        Boolean requestedSmoothTurning = launchOptions.find(ScrLaunchOptions.SMOOTH_TURNING.getKey());
        Boolean requestedShadowStacking = launchOptions.find(ScrLaunchOptions.SHADOW_STACKING.getKey());
        Boolean requestedEnvironmentEffects = launchOptions.find(ScrLaunchOptions.ENVIRONMENT_EFFECTS.getKey());
        Integer requestedSdFilterMode = launchOptions.find(ScrLaunchOptions.SD_FILTER.getKey());
        Boolean requestedOriginalAspectRatio = launchOptions.find(ScrLaunchOptions.ORIGINAL_ASPECT_RATIO.getKey());
        Integer requestedGamma = launchOptions.find(ScrLaunchOptions.GAMMA.getKey());
        Integer requestedFrameRateLimit = launchOptions.find(ScrLaunchOptions.MAXIMUM_FPS.getKey());

        if (requestedSmoothTurning != null) {
            graphics.setSmoothTurning(requestedSmoothTurning);
        }

        if (requestedShadowStacking != null) {
            graphics.setShadowStacking(requestedShadowStacking);
        }

        if (requestedEnvironmentEffects != null) {
            graphics.setEnvironmentEffects(requestedEnvironmentEffects);
        }

        if (requestedSdFilterMode != null) {
            graphics.setSdFilterMode(requestedSdFilterMode);
        }

        if (requestedOriginalAspectRatio != null) {
            graphics.setOriginalAspectRatio(requestedOriginalAspectRatio);
        }

        if (requestedGamma != null) {
            graphics.setGamma(requestedGamma);
        }

        if (dataDirectory == null) {
            dataDirectory = layout.resolveDataDirectory(dataDirectorySetting);
        }

        String hdConsole = launchOptions.find(ScrLaunchOptions.HD_CONSOLE.getKey());

        // --hd-console overrides the options' Mini-Map Position (consoleSplit: the wide layout is the split one).
        if (hdConsole != null) {
            interfaceSettings.setConsoleSplit(!HD_CONSOLE_CENTERED.equals(hdConsole));
        }

        Melee meleeGame = meleeMap == null ? null : new Melee(meleeMap, campaign, ums != null,
                                                              readText(launchOptions, ScrLaunchOptions.NAME, DEFAULT_PLAYER_NAME),
                                                              readText(launchOptions, ScrLaunchOptions.RACE, DEFAULT_MELEE_RACE),
                                                              readInteger(launchOptions, ScrLaunchOptions.SLOT, 0),
                                                              readText(launchOptions, ScrLaunchOptions.COMPUTER, DEFAULT_MELEE_COMPUTERS),
                                                              readInteger(launchOptions, ScrLaunchOptions.GAME_SPEED, GameSpeed.FASTEST),
                                                              save == null ? null : layout.resolveUserPath(Path.of(save)));
        ClientOptions created = new ClientOptions(layout,
                                                  dataDirectory,
                                                  replayPath,
                                                  screenshotPath,
                                                  frameLimit,
                                                  previewSteps,
                                                  focusUnit, unitFrame, mirrorUnit,
                                                  imageAnimation, imageSteps,
                                                  hidden,
                                                  inspectMap || focusUnit >= 0,
                                                  playRequested,
                                                  speedIndex,
                                                  seekFrames,
                                                  help,
                                                  cameraX, cameraY, zoom,
                                                  sceneQuality,
                                                  hdLighting,
                                                  hdSkin,
                                                  consolePlayer, consoleReplayControls,
                                                  pointerX, pointerY,
                                                  debugLayers,
                                                  windowWidth, windowHeight,
                                                  locale,
                                                  commands,
                                                  meleeGame);

        created.contentScale       = contentScale;
        created.noGrab             = noGrab;
        created.mapCompatibility   = mapCompatibility;
        created.hotkeyProfile      = hotkeyProfile;
        created.hotkeys            = Map.copyOf(hotkeys);
        created.audioSet           = audioSet;
        created.extendedUnitLimits = extendedUnitLimits;
        created.customHotkeys      = customHotkeys;
        created.gameSpeed          = gameSpeed;
        created.createGame         = Map.copyOf(createGame);
        // The menus' choices are kept in the run; not in hidden runs and for --help.
        created.optionStore = store;

        created.graphics               = graphics;
        created.vsyncOverride          = requestedVsync;
        created.frameRateLimitOverride = requestedFrameRateLimit;
        created.sound                  = sound;
        created.interfaceSettings      = interfaceSettings;

        created.logLevel = logLevel;
        created.logFile  = logFile != null ? logFile : !hidden && DEFAULT_LOG_FILE;

        return created;
    }


    private static boolean isSet(@NotNull SettingValues launchOptions, @NotNull BooleanSetting option) {
        return Boolean.TRUE.equals(launchOptions.find(option.getKey()));
    }

    private static boolean isGiven(@NotNull SettingValues launchOptions, @NotNull SettingDefinition<?> option) {
        return launchOptions.hasValue(option.getKey());
    }

    private static boolean readFlag(@NotNull SettingValues launchOptions, @NotNull BooleanSetting option, boolean absent) {
        Boolean value = launchOptions.find(option.getKey());

        return value == null ? absent : value;
    }

    private static int readInteger(@NotNull SettingValues launchOptions, @NotNull IntegerSetting option, int absent) {
        Integer value = launchOptions.find(option.getKey());

        return value == null ? absent : value;
    }

    private static @NotNull String readText(@NotNull SettingValues launchOptions, @NotNull StringSetting option, @NotNull String absent) {
        String value = launchOptions.find(option.getKey());

        return value == null ? absent : value;
    }

    /**
     * Reads a positive finite scale of a launch option, as a {@code float}.
     */
    private static float readScale(@NotNull SettingValues launchOptions, @NotNull DecimalSetting option, @NotNull String name, float absent) {
        Double value = launchOptions.find(option.getKey());

        if (value == null) {
            return absent;
        }

        float scale = value.floatValue();

        if (!Float.isFinite(scale) || scale <= 0) {
            throw Exceptions.newIllegalArgumentException("{0} must be a positive finite scale.", name);
        }

        return scale;
    }

    /**
     * Returns the game frames a launch {@code /wait N} command ({@code --command}) holds the remaining launch commands for.
     *
     * @param command the launch command
     * @return the frame count, or {@code -1} if the command is not a launch wait
     * @throws IllegalArgumentException if the frame count is not a long integer
     */
    public static long getLaunchWaitFrames(@NotNull String command) {
        if (!command.matches(LAUNCH_WAIT_PATTERN)) {
            return NO_LAUNCH_WAIT;
        }

        return ClientValuesUtils.parseLong(COMMAND_OPTION, command.substring(LAUNCH_WAIT_PREFIX.length()));
    }

    private final @NotNull InstallLayout installLayout;

    private @NotNull String hotkeyProfile;
    private @NotNull Map<Integer, Integer> hotkeys;

    private @NotNull SoundPathResolver.AudioSet audioSet;
    private boolean extendedUnitLimits;
    private boolean customHotkeys;
    private int gameSpeed;
    private @NotNull Map<String, Object> createGame;
    private @Nullable OptionStore optionStore;

    private @NotNull GraphicsSettings graphics;
    private GraphicsSettings.@Nullable Vsync vsyncOverride;
    private @Nullable Integer frameRateLimitOverride;
    private @NotNull SoundSettings sound;
    private @NotNull InterfaceSettings interfaceSettings;

    private @NotNull LogLevel logLevel;
    private boolean logFile;

    private final @NotNull InstallLayout.DataDirectory dataDirectory;

    private final @Nullable Path replayPath;
    private final @Nullable Path screenshotPath;

    private final int frameLimit;
    private final int previewSteps;

    private final int focusUnit;
    private final int unitFrame;
    private final boolean mirrorUnit;
    private final int imageAnimation;
    private final int imageSteps;

    private final boolean hidden;
    private float contentScale;
    private boolean noGrab;
    private boolean mapCompatibility;
    private final boolean inspectMap;
    private final boolean playRequested;
    private final int speedIndex;
    private final long @NotNull [] seekFrames;
    private final boolean help;

    private final float cameraX;
    private final float cameraY;
    private final float zoom;

    private final @Nullable HdRenderAssets.Quality sceneQuality;
    private boolean hdLighting;
    private final @Nullable String hdSkin;

    private final int consolePlayer;
    private final boolean consoleReplayControls;

    private final float pointerX;
    private final float pointerY;
    private final @Nullable String debugLayers;

    private final int windowWidth;
    private final int windowHeight;

    private final @Nullable String locale;
    private final @NotNull List<String> commands;

    private final @Nullable Melee melee;

    /**
     * Creates a {@link ClientOptions} instance. The seek frames and commands are copied.
     *
     * @param installLayout         the selected install layout
     * @param dataDirectory         the data directory and its configuration source
     * @param replayPath            the replay path, or {@code null} when absent
     * @param screenshotPath        the screenshot path, or {@code null} when absent
     * @param frameLimit            the simulation frame limit
     * @param previewSteps          the preview step count
     * @param focusUnit             the focused unit identifier
     * @param unitFrame             the unit preview frame
     * @param mirrorUnit            whether the unit preview is mirrored
     * @param imageAnimation        the image animation identifier
     * @param imageSteps            the image animation step count
     * @param hidden                whether the client runs without a visible window
     * @param inspectMap            whether map inspection is enabled
     * @param playRequested         whether replay playback starts immediately
     * @param speedIndex            the replay playback speed index
     * @param seekFrames            the seek frames, copied on construction
     * @param help                  whether usage help was requested
     * @param cameraX               the initial camera x-coordinate
     * @param cameraY               the initial camera y-coordinate
     * @param zoom                  the initial camera zoom
     * @param sceneQuality          the scene asset quality, or {@code null} for classic graphics
     * @param hdLighting            whether HD lighting is enabled
     * @param hdSkin                the HD skin, or {@code null} for the default animations
     * @param consolePlayer         the console player index
     * @param consoleReplayControls whether the console shows replay controls
     * @param pointerX              the initial pointer x-coordinate
     * @param pointerY              the initial pointer y-coordinate
     * @param debugLayers           the requested debug layers, or {@code null} when absent
     * @param windowWidth           the initial window width
     * @param windowHeight          the initial window height
     * @param locale                the requested locale, or {@code null} when absent
     * @param commands              the startup commands, copied on construction
     * @param melee                 the game creation options, or {@code null} when absent
     */
    private ClientOptions(@NotNull InstallLayout installLayout,
                          @NotNull InstallLayout.DataDirectory dataDirectory,
                          @Nullable Path replayPath,
                          @Nullable Path screenshotPath,
                          int frameLimit,
                          int previewSteps,
                          int focusUnit, int unitFrame, boolean mirrorUnit,
                          int imageAnimation, int imageSteps,
                          boolean hidden,
                          boolean inspectMap,
                          boolean playRequested,
                          int speedIndex,
                          long @NotNull [] seekFrames,
                          boolean help,
                          float cameraX, float cameraY, float zoom,
                          @Nullable HdRenderAssets.Quality sceneQuality,
                          boolean hdLighting,
                          @Nullable String hdSkin,
                          int consolePlayer, boolean consoleReplayControls,
                          float pointerX, float pointerY,
                          @Nullable String debugLayers,
                          int windowWidth, int windowHeight,
                          @Nullable String locale,
                          @NotNull List<String> commands,
                          @Nullable Melee melee) {
        this.installLayout = installLayout;

        this.hotkeyProfile = HotkeyProfile.DEVICE;
        this.hotkeys       = Map.of();

        this.audioSet           = DEFAULT_AUDIO_SET;
        this.extendedUnitLimits = DEFAULT_EXTENDED_UNIT_LIMITS;
        this.customHotkeys      = DEFAULT_CUSTOM_HOTKEYS;
        this.gameSpeed          = DEFAULT_GAME_SPEED;
        this.createGame         = Map.of();
        this.optionStore        = null;

        this.graphics               = new GraphicsSettings();
        this.vsyncOverride          = null;
        this.frameRateLimitOverride = null;
        this.sound                  = new SoundSettings();
        this.interfaceSettings      = new InterfaceSettings();

        this.logLevel = DEFAULT_LOG_LEVEL;
        this.logFile  = false;

        this.dataDirectory = dataDirectory;

        this.replayPath     = replayPath;
        this.screenshotPath = screenshotPath;

        this.frameLimit   = frameLimit;
        this.previewSteps = previewSteps;

        this.focusUnit      = focusUnit;
        this.unitFrame      = unitFrame;
        this.mirrorUnit     = mirrorUnit;
        this.imageAnimation = imageAnimation;
        this.imageSteps     = imageSteps;

        this.hidden           = hidden;
        this.contentScale     = 1;
        this.noGrab           = !DEFAULT_MOUSE_CONFINE;
        this.mapCompatibility = DEFAULT_MAP_COMPATIBILITY;
        this.inspectMap       = inspectMap;
        this.playRequested    = playRequested;
        this.speedIndex       = speedIndex;
        this.seekFrames       = seekFrames.clone();
        this.help             = help;

        this.cameraX = cameraX;
        this.cameraY = cameraY;
        this.zoom    = zoom;

        this.sceneQuality = sceneQuality;
        this.hdLighting   = hdLighting;
        this.hdSkin       = hdSkin;

        this.consolePlayer         = consolePlayer;
        this.consoleReplayControls = consoleReplayControls;

        this.pointerX    = pointerX;
        this.pointerY    = pointerY;
        this.debugLayers = debugLayers;

        this.windowWidth  = windowWidth;
        this.windowHeight = windowHeight;

        this.locale   = locale;
        this.commands = List.copyOf(commands);

        this.melee = melee;
    }

    /**
     * @return the game data directory selected by launch arguments, settings, the data property or the install default
     */
    public @NotNull Path getGameDirectory() {
        return this.dataDirectory.getPath();
    }

    /**
     * @return the data directory with the setting it came from
     */
    @NotNull InstallLayout.DataDirectory getDataDirectory() {
        return this.dataDirectory;
    }

    /**
     * @return the selected shared root and its settings, maps, replays, logs and native cache paths
     */
    public @NotNull InstallLayout getInstallLayout() {
        return this.installLayout;
    }

    /**
     * @return the requested replay path, or {@code null}
     */
    public @Nullable Path getReplayPath() {
        return this.replayPath;
    }

    /**
     * @return the screenshot output path, or {@code null}
     */
    public @Nullable Path getScreenshotPath() {
        return this.screenshotPath;
    }

    /**
     * @return the configured frame limit
     */
    public int getFrameLimit() {
        return this.frameLimit;
    }

    /**
     * @return the configured preview step count
     */
    public int getPreviewSteps() {
        return this.previewSteps;
    }

    /**
     * @return the CHK placement index of the unit selected for preview, or {@code -1} for none
     */
    public int getFocusUnit() {
        return this.focusUnit;
    }

    /**
     * @return the configured unit preview frame
     */
    public int getUnitFrame() {
        return this.unitFrame;
    }

    /**
     * @return the image animation selected for preview, or {@code -1} for none
     */
    public int getImageAnimation() {
        return this.imageAnimation;
    }

    /**
     * @return the configured image preview step count
     */
    public int getImageSteps() {
        return this.imageSteps;
    }

    /**
     * @return {@code true} if the unit preview is mirrored, {@code false} otherwise
     */
    public boolean isMirrorUnit() {
        return this.mirrorUnit;
    }

    /**
     * @return {@code true} if the client window is hidden, {@code false} otherwise
     */
    public boolean isHidden() {
        return this.hidden;
    }

    /**
     * Returns the display scale of the hidden window's monitor. The hidden window is its size times this scale in pixels, as a visible window is
     * on a monitor of that scale.
     *
     * @return the display scale of the hidden window's monitor ({@code --content-scale}, default {@code 1})
     */
    public float getContentScale() {
        return this.contentScale;
    }

    /**
     * @return {@code true} if replay playback starts at game speed after loading and the client exits when it stops, {@code false} otherwise
     */
    public boolean isPlayRequested() {
        return this.playRequested;
    }

    /**
     * @return the initial playback speed index
     */
    public int getSpeedIndex() {
        return this.speedIndex;
    }

    /**
     * @return the completed frame to reach after loading, or {@code -1} for none
     */
    public long getSeekFrame() {
        return this.seekFrames.length == 0 ? -1 : this.seekFrames[0];
    }

    /**
     * Returns the timeline targets from {@code --seek}, reached one after another in either direction.
     *
     * @return the targets in command-line order, empty for none
     */
    public long @NotNull [] getSeekFrames() {
        return this.seekFrames.clone();
    }

    /**
     * @return {@code true} if map inspection is requested, {@code false} otherwise
     */
    public boolean isInspectMap() {
        return this.inspectMap;
    }

    /**
     * @return {@code true} if command-line help is requested, {@code false} otherwise
     */
    public boolean isHelp() {
        return this.help;
    }

    /**
     * @return the requested initial world center x-coordinate, or {@link Float#NaN} when the map is fitted
     */
    public float getCameraX() {
        return this.cameraX;
    }

    /**
     * @return the requested initial world center y-coordinate, or {@link Float#NaN} when the map is fitted
     */
    public float getCameraY() {
        return this.cameraY;
    }

    /**
     * @return the requested initial screen pixels per world pixel, or {@link Float#NaN} for the default
     */
    public float getZoom() {
        return this.zoom;
    }

    /**
     * @return the HD scene asset quality selected by {@code --renderer} ({@code hd} by default), or {@code null} for the classic renderer
     */
    public @Nullable HdRenderAssets.Quality getSceneQuality() {
        return this.sceneQuality;
    }

    /**
     * @return {@code true} if the HD renderer uses deferred lighting, {@code false} otherwise ({@code --hd-lighting on} by default)
     */
    public boolean isHdLighting() {
        return this.hdLighting;
    }

    /**
     * Sets the HD lighting path (the options popup's Real-Time Lighting); the client applies it at once.
     *
     * @param hdLighting {@code true} for the deferred lighting path
     */
    public void setHdLighting(boolean hdLighting) {
        this.hdLighting = hdLighting;
    }

    /**
     * @return the HD unit skin folder selected by {@code --hd-skin} ({@code PreSale} or {@code Carbot}), or {@code null} for the default animations
     */
    public @Nullable String getHdSkin() {
        return this.hdSkin;
    }

    /**
     * @return the player whose in-game console is shown from startup, or {@code -1} for none
     */
    public int getConsolePlayer() {
        return this.consolePlayer;
    }

    /**
     * @return {@code true} if the console shows replay controls instead of the player's command card, {@code false} otherwise
     */
    public boolean isConsoleReplayControls() {
        return this.consoleReplayControls;
    }

    /**
     * @return the fixed pointer column in framebuffer pixels that stands in for the mouse (screenshots of the game cursor), or {@link Float#NaN} to follow the mouse
     */
    public float getPointerX() {
        return this.pointerX;
    }

    /**
     * @return the fixed pointer row in framebuffer pixels, or {@link Float#NaN} to follow the mouse
     */
    public float getPointerY() {
        return this.pointerY;
    }

    /**
     * @return the debug layers to show from startup as a comma-separated list of {@code /debug} arguments (for example {@code info} or {@code path,collision,regions}), or {@code null} to start without the debug view
     */
    public @Nullable String getDebugLayers() {
        return this.debugLayers;
    }

    /**
     * @return the window width in pixels
     */
    public int getWindowWidth() {
        return this.windowWidth;
    }

    /**
     * @return the window height in pixels
     */
    public int getWindowHeight() {
        return this.windowHeight;
    }

    /**
     * @return the game locale such as {@code koKR} for interface text and speech ({@code --locale}), or {@code null} for the installed locale
     */
    public @Nullable String getLocale() {
        return this.locale;
    }

    /**
     * @return the prompt commands ({@code --command}, repeatable) run after each command-line seek, for example {@code /shot file.png} for a screenshot
     */
    public @NotNull List<String> getCommands() {
        return this.commands;
    }

    /**
     * @return the melee game to start instead of a replay, or {@code null}
     */
    public @Nullable Melee getMelee() {
        return this.melee;
    }

    /**
     * @return the active hotkey profile ({@code input.hotkeyProfile}, default {@code $device})
     */
    public @NotNull String getHotkeyProfile() {
        return this.hotkeyProfile;
    }

    /**
     * @return the hotkey overrides of the options by {@code stat_txt} identifier ({@code input.hotkeys})
     */
    public @NotNull Map<Integer, Integer> getHotkeys() {
        return this.hotkeys;
    }

    /**
     * Sets the active hotkey profile and its key mapping for the next game.
     *
     * @param hotkeyProfile the active profile name
     * @param hotkeys       the profile keys by {@code stat_txt} identifier
     */
    public void setHotkeys(@NotNull String hotkeyProfile, @NotNull Map<Integer, Integer> hotkeys) {
        this.hotkeyProfile = hotkeyProfile;
        this.hotkeys       = Map.copyOf(hotkeys);
    }

    /**
     * @return {@code true} if maps load with the relaxed {@code 1.16}-era rules ({@code --map-compat}, settings {@code maps.compatibility}), {@code false} otherwise (the native rules)
     */
    public boolean isMapCompatibility() {
        return this.mapCompatibility;
    }

    /**
     * @return {@code true} if the cursor is left free ({@code --no-grab}, for debugging), {@code false} otherwise (confined to the window)
     */
    public boolean isNoGrab() {
        return this.noGrab;
    }

    /**
     * Sets whether the cursor is left free: the options' Use Mouse Confine and Alt+F1 ({@code input.mouseConfine}) change it while the client runs.
     *
     * @param noGrab whether the cursor is left free
     */
    public void setNoGrab(boolean noGrab) {
        this.noGrab = noGrab;
    }

    /**
     * @return the selected remastered or classic sound set, independent of the renderer
     */
    public @NotNull SoundPathResolver.AudioSet getAudioSet() {
        return this.audioSet;
    }

    /**
     * @return the configured game speed, or the default speed when no setting overrides it
     */
    public int getGameSpeed() {
        return this.gameSpeed;
    }

    /**
     * Sets the speed of the games started from the menus (the options popup's Game Speed).
     *
     * @param gameSpeed the speed {@code 0..6}
     */
    public void setGameSpeed(int gameSpeed) {
        this.gameSpeed = gameSpeed;
    }

    /**
     * @return {@code true} if created games use extended unit limits, {@code false} otherwise (classic limits)
     */
    public boolean isExtendedUnitLimits() {
        return this.extendedUnitLimits;
    }

    /**
     * @return {@code true} if created games allow player hotkey profiles, {@code false} otherwise (default hotkeys)
     */
    public boolean isCustomHotkeys() {
        return this.customHotkeys;
    }

    /**
     * @return the create screen values read from the options' {@code createGame} group ({@link ClientSettings#getCreateGame})
     */
    public @NotNull Map<String, Object> getCreateGame() {
        return this.createGame;
    }

    /**
     * @return the store of the run that keeps the menus' choices ({@link OptionStore#write}), or {@code null} when nothing is kept (no run, hidden runs, {@code --help})
     */
    public @Nullable OptionStore getOptionStore() {
        return this.optionStore;
    }

    /**
     * @return the log threshold: {@code --log-level}, else the options' {@code logging.level}, else {@link LogLevel#INFO}
     */
    public @NotNull LogLevel getLogLevel() {
        return this.logLevel;
    }

    /**
     * Returns whether the rolling log file is written. The options' {@code logging.file} selects it, defaulting to {@code true} for visible
     * windows and {@code false} for {@code --hidden} runs.
     *
     * @return {@code true} if the rolling log file under {@code logs/} is written, {@code false} otherwise
     */
    public boolean isLogFileEnabled() {
        return this.logFile;
    }

    /**
     * @return the current display pacing and graphics options
     */
    public @NotNull GraphicsSettings getGraphicsSettings() {
        return this.graphics;
    }

    /**
     * @return the VSync of the {@code --vsync} option for this run only, or {@code null} for the options' VSync
     */
    public GraphicsSettings.@Nullable Vsync getVsyncOverride() {
        return this.vsyncOverride;
    }

    /**
     * @return the frame rate limit of the {@code --max-fps} option for this run only ({@code 0} turns the options' limit off), or {@code null}
     *         for the options' limit
     */
    public @Nullable Integer getFrameRateLimitOverride() {
        return this.frameRateLimitOverride;
    }

    /**
     * Finds the frame limit of this run in a frame context: the limit of the {@code --max-fps} option, or the frame context's default limit for
     * {@code --max-fps 0}, which turns the options' limit off.
     *
     * @param defaultLimit the default frame limit of the frame context, {@code 0} for none
     * @return the frame limit of this run, or {@code null} for the options' limit
     */
    public @Nullable Integer findFrameLimitOverride(int defaultLimit) {
        Integer override = this.frameRateLimitOverride;

        return override == null || override > 0 ? override : Integer.valueOf(defaultLimit);
    }

    /**
     * @return the frame rate limit the run paces its frames with, {@code 0} for none: the {@code --max-fps} option's, otherwise the options'
     *         ({@link GraphicsSettings#getEffectiveFrameRateLimit})
     */
    public int getEffectiveFrameRateLimit() {
        return this.frameRateLimitOverride != null ? this.frameRateLimitOverride : this.graphics.getEffectiveFrameRateLimit();
    }

    /**
     * @return the current sound options
     */
    public @NotNull SoundSettings getSoundSettings() {
        return this.sound;
    }

    /**
     * @return the in-game interface settings (scroll speeds, frame rate and turn rate display), from the options or the native defaults
     */
    public @NotNull InterfaceSettings getInterfaceSettings() {
        return this.interfaceSettings;
    }

    /**
     * Checks that the configured data pack is present and returns its directory.
     *
     * @return the data directory
     * @throws IOException if the data directory holds no data pack; the message names the path tried and how to set it
     */
    public @NotNull Path requireGameDirectory() throws IOException {
        if (!this.dataDirectory.isPresent()) {
            throw Exceptions.newIOException(this.dataDirectory.describeMissing());
        }

        return this.dataDirectory.getPath();
    }
}

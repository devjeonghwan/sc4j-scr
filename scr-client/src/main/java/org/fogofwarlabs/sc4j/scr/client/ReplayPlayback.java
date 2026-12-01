package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.fogofwarlabs.sc4j.scr.game.frame.GameSpeed;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;
import java.util.function.BooleanSupplier;

/**
 * Paces replay playback against the host clock and tracks seek requests.
 * <p>
 * Speed only changes how many deterministic game frames run per host second. The game's frame duration paces the frames through the engine
 * pacer ({@link SimulationPacer}): a speed below normal lengthens the pacer's tick duration, a speed above normal is its speed multiplier, and
 * the unlimited speed runs as many frames as the per-render budget allows. Seeking replays frames from the current or restarted state because
 * the simulation has no saved snapshots.
 * <p>
 * A live game keeps the native frame schedule of its own ({@link #takeLiveDueFrames}): owed time is carried across passes up to the lag limit,
 * and the time of frames a missing turn held back is given back ({@link #refundLiveFrames}).
 */
public final class ReplayPlayback {
    /**
     * The tick duration factor of each speed, which lengthens the frame duration below normal speed.
     */
    private static final int @NotNull [] SLOWDOWNS = {4, 2, 1, 1, 1, 1, 1, 1};
    /**
     * The speed multiplier of each speed above normal; the unlimited speed runs frames without host-clock pacing.
     */
    private static final int @NotNull [] SPEEDS = {1, 1, 1, 2, 4, 8, 16, 0};
    private static final int UNLIMITED_SPEED = 0;
    private static final @NotNull String @NotNull [] LABELS = {"x1/4", "x1/2", "x1", "x2", "x4", "x8", "x16", "MAX"};
    private static final int NORMAL_SPEED_INDEX = 2;

    /**
     * The prefix of a speed label, optional in a parsed value.
     */
    private static final @NotNull String SPEED_PREFIX = "x";

    /**
     * A seek must move more than this many recorded-speed seconds.
     */
    private static final long MINIMUM_SEEK_SECONDS = 1;
    private static final long MILLISECONDS_PER_SECOND = 1000;

    private static final long NO_PENDING_SEEK_TARGET = -1;

    /**
     * The most live frames one pass runs: the due frame and the three owed frames that the lag limit lets a game without a speed override owe.
     */
    private static final int MAXIMUM_LIVE_FRAMES_PER_PASS = 4;

    /**
     * @return the normal speed index, one game frame per recorded frame duration
     */
    public static int getNormalSpeedIndex() {
        return NORMAL_SPEED_INDEX;
    }

    /**
     * Parses a speed label such as {@code x2}, {@code 2}, {@code 1/2} or {@code max}.
     *
     * @param value the command-line value
     * @return the speed index
     * @throws IllegalArgumentException if the value names no supported speed
     */
    public static int parseSpeed(@NotNull String value) {
        String normalized = value.trim().toLowerCase(Locale.ROOT);

        if (normalized.startsWith(SPEED_PREFIX)) {
            normalized = normalized.substring(SPEED_PREFIX.length());
        }

        for (int index = 0; index < LABELS.length; index++) {
            String label = LABELS[index].toLowerCase(Locale.ROOT);

            if (label.equals(normalized) || (label.startsWith(SPEED_PREFIX) && label.substring(SPEED_PREFIX.length()).equals(normalized))) {
                return index;
            }
        }

        throw Exceptions.newIllegalArgumentException("Unsupported playback speed: {0} (use x1/4, x1/2, x1, x2, x4, x8, x16 or max).", value);
    }

    private int speedIndex;

    /**
     * The engine pacer of replay playback and the host time below one millisecond it has not been given yet.
     */
    private @NotNull SimulationPacer pacer;
    private double pendingMilliseconds;
    /**
     * The owed time of the live frame schedule.
     */
    private double accumulatedSeconds;
    /**
     * The frame duration in seconds of the last live frames taken, which {@link #refundLiveFrames(int)} gives back.
     */
    private double liveFrameSeconds;

    private long seekTarget;
    private boolean seekRestartPending;

    /**
     * Creates a {@link ReplayPlayback} instance without a pending seek.
     *
     * @param speedIndex the initial speed index from {@link #parseSpeed(String)}
     */
    ReplayPlayback(int speedIndex) {
        this.speedIndex = Math.clamp(speedIndex, 0, SPEEDS.length - 1);

        this.pacer               = new SimulationPacer(TickRate.DEFAULT);
        this.pendingMilliseconds = 0;
        this.accumulatedSeconds  = 0;
        this.liveFrameSeconds    = 0;

        this.seekTarget         = NO_PENDING_SEEK_TARGET;
        this.seekRestartPending = false;
    }

    /**
     * @return the display label of the current speed
     */
    @NotNull String getSpeedLabel() {
        return LABELS[this.speedIndex];
    }

    /**
     * @return {@code true} if frames run without host-clock pacing, {@code false} otherwise
     */
    boolean isUnlimited() {
        return SPEEDS[this.speedIndex] == UNLIMITED_SPEED;
    }

    /**
     * @return the pending seek target frame, or {@code -1} if no seek is pending
     */
    long getSeekTarget() {
        return this.seekTarget;
    }


    /**
     * Selects the next faster speed, keeping the fastest speed at the end of the range.
     */
    void increaseSpeed() {
        this.speedIndex = Math.min(this.speedIndex + 1, SPEEDS.length - 1);
        this.resetClock();
    }

    /**
     * Selects the next slower speed, keeping the slowest speed at the start of the range.
     */
    void decreaseSpeed() {
        this.speedIndex = Math.max(this.speedIndex - 1, 0);
        this.resetClock();
    }

    /**
     * Runs the game frames due at the current speed after some host time through the engine pacer: its tick duration is the game's frame
     * duration times the speed's slowdown, its speed multiplier the speed's. The frame stops the pass when it cannot run (the budget is spent,
     * the game stopped), and the pacer drops the time a pass could not use down to one frame, so a slow host lags behind the requested speed
     * instead of building an unbounded backlog. The unlimited speed is not paced: its caller runs frames until its budget is spent.
     *
     * @param elapsedSeconds            the host time since the previous call
     * @param frameDurationMilliseconds the game's frame duration
     * @param frame                     runs one frame: {@code true} if it ran, {@code false} if the pass stops
     * @return the frames that ran
     * @throws IllegalStateException if the speed is unlimited
     */
    int runDueFrames(double elapsedSeconds, int frameDurationMilliseconds, @NotNull BooleanSupplier frame) {
        if (this.isUnlimited()) {
            throw Exceptions.newIllegalStateException("The unlimited speed runs its frames without pacing.");
        }

        int tickMilliseconds = Math.max(frameDurationMilliseconds, TickRate.MINIMUM_MILLISECONDS) * SLOWDOWNS[this.speedIndex];
        double pending = this.pendingMilliseconds + elapsedSeconds * MILLISECONDS_PER_SECOND;
        long elapsedMilliseconds = (long) pending;

        this.pendingMilliseconds = pending - elapsedMilliseconds;

        if (this.pacer.getTickRate().getMilliseconds() != tickMilliseconds) {
            this.pacer.setTickRate(TickRate.ofMilliseconds(tickMilliseconds));
        }

        this.pacer.setSpeed(SPEEDS[this.speedIndex]);

        return this.pacer.update(elapsedMilliseconds, frame);
    }

    /**
     * Converts elapsed wall time into the live frames due in this pass and takes their time from the owed time. The owed time is carried across
     * passes until the lag exceeds the lag limit; then the schedule restarts with one frame due. A pass takes at most
     * {@value #MAXIMUM_LIVE_FRAMES_PER_PASS} frames, and the time of further owed frames stays for the next passes. A frame without duration is
     * due once per pass.
     * <p>
     * Taken frames that do not run, for example because a player's turn is missing, give their time back through {@link #refundLiveFrames(int)},
     * so a turn wait delays the schedule without discarding the owed time.
     *
     * @param elapsedSeconds            the wall time since the previous pass
     * @param frameDurationMilliseconds the game frame duration
     * @param lagLimitMilliseconds      the lag above which the schedule restarts
     * @return the number of frames due, {@code 0} through {@value #MAXIMUM_LIVE_FRAMES_PER_PASS}
     */
    int takeLiveDueFrames(double elapsedSeconds, int frameDurationMilliseconds, int lagLimitMilliseconds) {
        double frameSeconds = frameDurationMilliseconds / (double) MILLISECONDS_PER_SECOND;

        this.accumulatedSeconds += elapsedSeconds;
        this.liveFrameSeconds = frameSeconds;

        if (this.accumulatedSeconds - frameSeconds > lagLimitMilliseconds / (double) MILLISECONDS_PER_SECOND) {
            this.accumulatedSeconds = frameSeconds;
        }

        if (frameSeconds <= 0) {
            return 1;
        }

        int dueFrames = (int) Math.min(Math.floor(this.accumulatedSeconds / frameSeconds), MAXIMUM_LIVE_FRAMES_PER_PASS);

        this.accumulatedSeconds -= dueFrames * frameSeconds;

        return dueFrames;
    }

    /**
     * Gives the time of live frames taken by the last {@link #takeLiveDueFrames} and not run back to the owed time, so that they are due again in
     * the next pass.
     *
     * @param frames the taken frames that did not run
     */
    void refundLiveFrames(int frames) {
        this.accumulatedSeconds += frames * this.liveFrameSeconds;
    }

    /**
     * Discards partially elapsed frame time, used when playback pauses or restarts: the engine pacer starts again without pending time.
     */
    void resetClock() {
        this.pacer               = new SimulationPacer(this.pacer.getTickRate());
        this.pendingMilliseconds = 0;
        this.accumulatedSeconds  = 0;
    }

    /**
     * Requests playback to reach a completed frame. Earlier frames restart the replay first.
     *
     * @param targetFrame    the completed frame to reach, clamped at {@code 0}
     * @param completedFrame the currently completed frame
     */
    void requestSeek(long targetFrame, long completedFrame) {
        this.seekTarget         = Math.max(0, targetFrame);
        this.seekRestartPending = this.seekTarget < completedFrame;
    }

    /**
     * Tests whether the seek bar sends its Replay Seek command: no seek is pending and the clamped replay target is more
     * than one recorded-speed second away. The command's run requests the seek ({@link #requestSeek}).
     *
     * @param targetFrame    the requested frame
     * @param completedFrame the currently completed frame
     * @param totalFrames    the replay frame count
     * @param recordedSpeed  the recorded game speed
     * @return {@code true} if the seek bar sends the command, {@code false} otherwise
     */
    boolean canSendReplaySeek(long targetFrame, long completedFrame, long totalFrames, int recordedSpeed) {
        if (this.seekTarget >= 0) {
            return false;
        }

        long target = Math.clamp(targetFrame, 0, totalFrames);
        long milliseconds = Math.abs(target - completedFrame) * GameSpeed.getBaseDuration(recordedSpeed);

        return milliseconds / MILLISECONDS_PER_SECOND > MINIMUM_SEEK_SECONDS;
    }

    /**
     * Consumes the pending restart request of a backward seek.
     *
     * @return {@code true} if the replay must restart before stepping toward the target, {@code false} otherwise
     */
    boolean takeSeekRestart() {
        boolean restart = this.seekRestartPending;

        this.seekRestartPending = false;

        return restart;
    }

    /**
     * Ends the pending seek.
     */
    void finishSeek() {
        this.seekTarget         = NO_PENDING_SEEK_TARGET;
        this.seekRestartPending = false;
        this.resetClock();
    }
}

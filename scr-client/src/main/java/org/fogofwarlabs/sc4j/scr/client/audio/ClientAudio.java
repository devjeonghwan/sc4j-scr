package org.fogofwarlabs.sc4j.scr.client.audio;

import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.audio.AudioBus;
import org.fogofwarlabs.sc4j.engine.client.audio.AudioMixer;
import org.fogofwarlabs.sc4j.engine.client.audio.SoundDecoder;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the SC:R mixer groups on the engine client's {@link AudioMixer}: the master bus (every sound; cinematic audio plays on it alone), the music
 * bus and the sound effects bus (game, interface, glue and trigger sounds). Percentage volumes become linear gains within a group. The mixer is the
 * engine client's ({@link SceneClient#getAudio()}), one device for the engine and the client, which the client shell closes; the engine client
 * sets the master gain from its sound volume and the audio fade the client sets ({@link SceneClient#setAudioFade}).
 * <p>
 * The group gains follow the client's {@link SoundSettings} from the start: the audio opens at the saved sound effect gain and the music
 * created on it at the saved music volume, before any sound plays.
 */
public final class ClientAudio {
    /**
     * The highest volume of a sound; it plays at gain {@code 1}.
     */
    public static final int MAXIMUM_VOLUME = 100;

    /**
     * Returns the gain a sound of a volume plays at within its group.
     *
     * @param volume the volume from {@code 0} to {@code 100}
     * @return the linear gain {@code volume / 100}
     */
    public static float getGain(int volume) {
        return Math.clamp(volume, 0, MAXIMUM_VOLUME) / (float) MAXIMUM_VOLUME;
    }


    private final @NotNull AudioMixer mixer;
    private final @NotNull SoundDecoder decoder;
    private final @NotNull SoundSettings sound;
    private final @NotNull AudioBus musicBus;
    private final @NotNull AudioBus effectsBus;

    /**
     * Creates a {@link ClientAudio} instance with the music and sound effect buses on a mixer, which stays its owner's, and applies the sound
     * settings to them.
     *
     * @param mixer   the mixer: the engine client's, or a test's own
     * @param decoder the decoder of the sound files (WAVE, Ogg Vorbis), the client platform's
     * @param sound   the client's sound settings, which the group gains follow
     */
    public ClientAudio(@NotNull AudioMixer mixer, @NotNull SoundDecoder decoder, @NotNull SoundSettings sound) {
        this.mixer      = mixer;
        this.decoder    = decoder;
        this.sound      = sound;
        this.musicBus   = mixer.createBus();
        this.effectsBus = mixer.createBus();

        this.applySettings();
    }

    /**
     * @return the mixer
     */
    public @NotNull AudioMixer getMixer() {
        return this.mixer;
    }

    /**
     * @return the decoder of the sound files (WAVE, Ogg Vorbis), the client platform's
     */
    public @NotNull SoundDecoder getSoundDecoder() {
        return this.decoder;
    }

    /**
     * @return the client's sound settings, which the group gains follow
     */
    public @NotNull SoundSettings getSoundSettings() {
        return this.sound;
    }

    /**
     * @return the master bus: every sound, and alone the cinematic audio; the engine client sets its gain (the sound volume times the audio
     *         fade)
     */
    public @NotNull AudioBus getMasterBus() {
        return this.mixer.getMasterBus();
    }

    /**
     * @return the music bus
     */
    public @NotNull AudioBus getMusicBus() {
        return this.musicBus;
    }

    /**
     * @return the sound effects bus: game, interface, glue and trigger sounds
     */
    public @NotNull AudioBus getEffectsBus() {
        return this.effectsBus;
    }


    /**
     * Applies the sound effect gain of the sound settings to the sound effects bus; the music applies the music volume itself
     * ({@link Music#applySettings}).
     */
    public void applySettings() {
        this.effectsBus.setGain(this.sound.getSoundEffectsGain());
    }
}

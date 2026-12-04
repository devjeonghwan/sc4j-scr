package org.fogofwarlabs.sc4j.scr.client.audio;

import org.fogofwarlabs.sc4j.engine.animation.effect.SoundEffect;
import org.fogofwarlabs.sc4j.engine.animation.effect.SoundPlayer;
import org.fogofwarlabs.sc4j.engine.content.type.SoundType;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.fogofwarlabs.sc4j.scr.client.world.ClientCamera;
import org.fogofwarlabs.sc4j.scr.client.world.ScrGameView;
import org.fogofwarlabs.sc4j.scr.client.world.ScrPresentation;
import org.fogofwarlabs.sc4j.scr.content.ScrNativeIds;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.game.presentation.SoundEvents;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * Plays the sounds of an SC:R game on the client through its {@link ClientSoundPlayback} ({@link ClientSoundPlayback#playEvent}): a sound of the
 * sound table by its sound type, which the game's content registered in {@code sfxdata.dat} order ({@link ScrNativeIds}), and a sound past the
 * table, which a game plugin gives, by its id ({@link #playSound}).
 * <p>
 * Each sound plays with a voice, which the speech channel rule compares: the type of the unit that raised it, or {@link ScrUnitIds#NONE} for a
 * sound without voice. The game's own sounds keep the voice they were raised with ({@link SoundEvents#getVoice}); a sound of an engine caller
 * takes the type its source unit has when the sound plays.
 */
public final class ScrSoundPlayer implements SoundPlayer {
    private final @NotNull TypeResolver content;
    private final @NotNull ClientSoundPlayback playback;

    private final @NotNull ScrGameView gameView;
    private final @NotNull ScrPresentation presentation;
    private final @NotNull ClientCamera camera;

    /**
     * Creates a {@link ScrSoundPlayer} instance.
     *
     * @param content      the content of the game, which registered its sound types
     * @param playback     the sound playback of the client
     * @param gameView     the game view, whose plugins give sound files
     * @param presentation the presentation state of the game
     * @param camera       the camera used to resolve sound positions
     */
    public ScrSoundPlayer(@NotNull TypeResolver content,
                          @NotNull ClientSoundPlayback playback,
                          @NotNull ScrGameView gameView, @NotNull ScrPresentation presentation, @NotNull ClientCamera camera) {
        this.content  = content;
        this.playback = playback;

        this.gameView     = gameView;
        this.presentation = presentation;
        this.camera       = camera;
    }


    /**
     * Plays a sound a tick raised.
     * <p>
     * The sound plays at its world position with the voice of its source: the type of a source unit as it is now, or {@link ScrUnitIds#NONE}
     * for any other source.
     *
     * @param effect the sound with its source entity, its sound type, its world position and the values the game took when it raised it
     * @throws IllegalArgumentException if the game's content did not register the sound type
     * @throws NullPointerException     if the game was built without game data
     */
    @Override
    public void play(@NotNull SoundEffect effect) {
        int voice = effect.getSource() instanceof Unit unit ? unit.getUnitId() : ScrUnitIds.NONE;

        this.play(effect.getSound(), voice, effect.getX(), effect.getY());
    }

    /**
     * Plays a sound of the sound table at a map position with a voice.
     *
     * @param sound the sound type
     * @param voice the unit type that speaks the sound, or {@link ScrUnitIds#NONE} for a sound without voice
     * @param x     the horizontal map position of the sound
     * @param y     the vertical map position of the sound
     * @throws IllegalArgumentException if the game's content did not register the sound type
     * @throws NullPointerException     if the game was built without game data
     */
    public void play(@NotNull SoundType sound, int voice, int x, int y) {
        this.playSound(ScrNativeIds.toNative(this.content, sound), voice, x, y);
    }

    /**
     * Plays a sound by its id at a map position with a voice: an entry of the sound table or a sound past it that a game plugin gives
     * ({@link ScrGameView#findSoundFile}).
     *
     * @param soundIdentifier the sound id
     * @param voice           the unit type that speaks the sound, or {@link ScrUnitIds#NONE} for a sound without voice
     * @param x               the horizontal map position of the sound
     * @param y               the vertical map position of the sound
     * @throws NullPointerException if the game was built without game data
     */
    public void playSound(int soundIdentifier, int voice, int x, int y) {
        this.playback.playEvent(this.gameView, this.presentation, this.camera, soundIdentifier, voice, x, y);
    }
}

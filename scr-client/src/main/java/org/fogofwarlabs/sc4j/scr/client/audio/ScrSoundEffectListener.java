package org.fogofwarlabs.sc4j.scr.client.audio;

import org.fogofwarlabs.sc4j.engine.content.type.SoundType;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickEffect;
import org.fogofwarlabs.sc4j.engine.simulation.TickEffects;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.fogofwarlabs.sc4j.scr.content.ScrNativeIds;
import org.fogofwarlabs.sc4j.scr.game.presentation.SoundEvents;
import org.jetbrains.annotations.NotNull;

/**
 * Plays the sounds of each audible game loop of an SC:R game ({@link SoundEvents}) through the tick effect journal of its simulation. After
 * the loop's tick each sound becomes an effect keyed by its tick, its source entity and its kind: its sound id and the number of equal sounds
 * its source raised before it in the loop. Two equal sounds of one source in one loop both play, as the game raised both, and a loop that runs
 * again names each sound by the same key whatever the other sources raise. The effect plays at the client's play step
 * ({@link TickEffects#play()}) through the {@link ScrSoundPlayer} with the position and the voice the sound was raised with: a sound of the
 * sound table by its sound type, a sound past the table, which a game plugin gives, by its id ({@link ScrSoundPlayer#playSound}).
 * <p>
 * A loop the client presents without sound, such as a loop of an unpaced fast forward, submits nothing ({@link #setAudible}); a loop the client
 * does not present, such as a loop of a seek, submits its sounds to a journal that neither queues nor plays them
 * ({@link TickEffects#setPresenting}). The game drops its sounds before the next loop's commands. After each setup tick, which the listener
 * hears when it was added before the game's start, the sounds the tick raised become effects of the tick {@link TickEffects#SETUP_TICK}, which
 * play at the next play step unless the journal drops them, and are dropped.
 */
public final class ScrSoundEffectListener implements TickListener {
    /**
     * Returns the kind of a sound's effect: the sound id in the high half and the number of equal sounds its source raised before it in the
     * loop in the low half.
     *
     * @param soundIdentifier the sound id
     * @param occurrence      the number of equal sounds of the same source before it in the loop
     * @return the kind
     */
    private static long createKind(int soundIdentifier, int occurrence) {
        return (long) soundIdentifier << Integer.SIZE | Integer.toUnsignedLong(occurrence);
    }


    private final @NotNull TickEffects journal;
    private final @NotNull SoundEvents events;
    private final @NotNull ScrSoundPlayer player;

    private boolean audible;

    /**
     * Creates a {@link ScrSoundEffectListener} instance for audible loops.
     *
     * @param journal the tick effect journal of the game's simulation
     * @param events  the sound events of the game
     * @param player  plays a sound on the client
     */
    public ScrSoundEffectListener(@NotNull TickEffects journal, @NotNull SoundEvents events, @NotNull ScrSoundPlayer player) {
        this.journal = journal;
        this.events  = events;
        this.player  = player;

        this.audible = true;
    }

    /**
     * Sets whether the next game loops play their sounds, for loops the client presents without sound; the journal's switch mutes the loops it
     * does not present ({@link TickEffects#setPresenting}).
     *
     * @param audible whether the sounds of the next loops play
     */
    public void setAudible(boolean audible) {
        this.audible = audible;
    }


    /**
     * Called after a setup tick ran, before the first tick ({@link Simulation#setupTick}). A setup tick runs once and never again: the effects
     * it raised are final, and a listener submits them with the tick {@link TickEffects#SETUP_TICK}.
     * <p>
     * Submits every sound the setup tick raised to the journal while the loops are audible, and drops the sounds, so the next setup tick submits
     * only its own.
     *
     * @param game the game in its state after the setup tick
     */
    @Override
    public void onSetupTick(@NotNull Game game) {
        if (this.audible) {
            this.submitSounds(TickEffects.SETUP_TICK);
        }

        this.events.clear();
    }

    /**
     * Called after a tick ran, for the first time or again after a restore.
     * <p>
     * Submits every sound of an audible loop to the journal.
     *
     * @param game the game in its state after the tick
     * @param tick the tick, {@code 0} for the first
     */
    @Override
    public void onTick(@NotNull Game game, int tick) {
        if (this.audible) {
            this.submitSounds(tick);
        }
    }

    /**
     * Submits every sound the game holds to the journal with a tick.
     *
     * @param tick the tick of the sounds, {@link TickEffects#SETUP_TICK} for the sounds of a setup tick
     */
    private void submitSounds(int tick) {
        for (int index = 0; index < this.events.getCount(); index++) {
            long kind = createKind(this.events.getSoundId(index), this.countEarlierEqualSounds(index));

            this.journal.submit(tick, this.events.getSource(index), kind, this.createEffect(index));
        }
    }

    /**
     * Counts the sounds before a sound in the loop that have its source and its sound id.
     *
     * @param index the position of the sound
     * @return the number of equal sounds of the same source before it
     */
    private int countEarlierEqualSounds(int index) {
        Entity source = this.events.getSource(index);
        int soundIdentifier = this.events.getSoundId(index);
        int count = 0;

        for (int earlier = 0; earlier < index; earlier++) {
            if (this.events.getSoundId(earlier) == soundIdentifier && this.events.getSource(earlier).equals(source)) {
                count++;
            }
        }

        return count;
    }

    private @NotNull TickEffect createEffect(int index) {
        int soundIdentifier = this.events.getSoundId(index);
        int voice = this.events.getVoice(index);
        int x = this.events.getPositionX(index);
        int y = this.events.getPositionY(index);
        SoundType sound = ScrNativeIds.soundOf(soundIdentifier);

        if (sound == null) {
            return () -> this.player.playSound(soundIdentifier, voice, x, y);
        }

        return () -> this.player.play(sound, voice, x, y);
    }
}

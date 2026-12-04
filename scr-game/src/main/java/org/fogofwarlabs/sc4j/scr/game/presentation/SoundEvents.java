package org.fogofwarlabs.sc4j.scr.game.presentation;

import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.data.format.dat.SfxdataDat;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrGamePlugin;
import org.fogofwarlabs.sc4j.scr.game.sprite.Sprite;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * Retains the sound events of a game loop, so the sounds of commands and of the frame both reach the client. A sound id names a sound of the
 * sound table; the ids from {@value SfxdataDat#SOUND_COUNT} up name sounds of the game plugins ({@link ScrGamePlugin#findSoundFile}). Each event
 * keeps the entity that raised it: the {@link Unit} of a unit sound or the {@link Sprite} of a sound at a position. The voice of a unit sound,
 * which the speech channel rule compares, is the unit's type when the sound is raised; a sound at a position has no voice.
 * <p>
 * Lifecycle: game code fills the queue while commands and frames run; the replay session clears it before each loop's commands, and the image
 * preview ({@link ImageScriptPreview}) after each of its steps. The client reads the sounds of each audible loop after the loop's tick, and the
 * sounds of each setup tick after the setup tick, which it drops then, and plays them at its play step.
 */
public final class SoundEvents {
    /**
     * The initial event capacity.
     */
    private static final int INITIAL_CAPACITY = 16;

    /**
     * One sound event.
     */
    private static final class Event {
        private final int soundId;
        private final @NotNull Entity source;
        private final int voice;
        private final int positionX;
        private final int positionY;

        /**
         * Creates an {@link Event} instance for a raised sound.
         *
         * @param soundId   the sound id
         * @param source    the entity that raised the sound
         * @param voice     the type of the source unit when the sound was raised, or {@link ScrUnitIds#NONE} for a source that is no unit
         * @param positionX the source horizontal coordinate
         * @param positionY the source vertical coordinate
         */
        private Event(int soundId, @NotNull Entity source, int voice, int positionX, int positionY) {
            this.soundId   = soundId;
            this.source    = source;
            this.voice     = voice;
            this.positionX = positionX;
            this.positionY = positionY;
        }
    }

    private final @NotNull FrameEventBuffer<Event> events;

    /**
     * Creates a {@link SoundEvents} instance with event storage.
     */
    public SoundEvents() {
        this.events = FrameEventBuffer.createAppending(INITIAL_CAPACITY);
    }

    /**
     * @return the retained event count
     */
    public int getCount() {
        return this.events.getCount();
    }

    /**
     * @param index the event position
     * @return the sound id
     */
    public int getSoundId(int index) {
        return this.events.get(index).soundId;
    }

    /**
     * @param index the event position
     * @return the entity that raised the sound: a unit for a unit sound, a sprite for a sound at a position
     */
    public @NotNull Entity getSource(int index) {
        return this.events.get(index).source;
    }

    /**
     * @param index the event position
     * @return the voice of the sound: the type of the source unit when the sound was raised, or {@link ScrUnitIds#NONE} for a source that is
     *         no unit
     */
    public int getVoice(int index) {
        return this.events.get(index).voice;
    }

    /**
     * @param index the event position
     * @return the source horizontal coordinate
     */
    public int getPositionX(int index) {
        return this.events.get(index).positionX;
    }

    /**
     * @param index the event position
     * @return the source vertical coordinate
     */
    public int getPositionY(int index) {
        return this.events.get(index).positionY;
    }


    /**
     * Records a sound for subsequent playback, with the type of a source unit as its voice.
     *
     * @param soundId   the sound id
     * @param source    the entity that raised the sound: a unit for a unit sound, a sprite for a sound at a position
     * @param positionX the source horizontal coordinate
     * @param positionY the source vertical coordinate
     */
    public void add(int soundId, @NotNull Entity source, int positionX, int positionY) {
        int voice = source instanceof Unit unit ? unit.getUnitId() : ScrUnitIds.NONE;

        this.events.add(new Event(soundId, source, voice, positionX, positionY));
    }

    /**
     * Clears the retained events.
     */
    public void clear() {
        this.events.clear();
    }
}

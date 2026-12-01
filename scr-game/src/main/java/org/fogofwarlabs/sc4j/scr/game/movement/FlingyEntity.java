package org.fogofwarlabs.sc4j.scr.game.movement;

import org.fogofwarlabs.sc4j.engine.content.type.MotionProfile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Represents an SC:R entity that the flingy motion moves, a unit or a bullet: its position is the engine position of the entity and its
 * motion state is its {@link FlingyMotion}. The accessors read and write the motion state; an entity whose native fields are narrower
 * overrides the setters and narrows the value.
 */
public interface FlingyEntity {
    /**
     * @return the horizontal map position
     */
    int getPositionX();

    /**
     * @return the vertical map position
     */
    int getPositionY();

    /**
     * Sets the map position.
     *
     * @param positionX the horizontal map position
     * @param positionY the vertical map position
     */
    void setPosition(int positionX, int positionY);

    /**
     * @return the motion state of the entity
     */
    @NotNull FlingyMotion getFlingyMotion();

    /**
     * @return the motion profile that drives the object's motion, or {@code null} for none
     */
    default @Nullable MotionProfile getMotionProfile() {
        return this.getFlingyMotion().getMotionProfile();
    }

    /**
     * Sets the motion profile that drives the object's motion.
     *
     * @param motionProfile the motion profile, or {@code null} for none
     */
    default void setMotionProfile(@Nullable MotionProfile motionProfile) {
        this.getFlingyMotion().setMotionProfile(motionProfile);
    }

    /**
     * @return the movement control of the motion
     */
    default int getMovementControl() {
        return this.getFlingyMotion().getMovementControl();
    }

    /**
     * Sets the movement control.
     *
     * @param movementControl the movement control
     */
    default void setMovementControl(int movementControl) {
        this.getFlingyMotion().setMovementControl(movementControl);
    }

    /**
     * @return the movement flags ({@link FlingyMovementFlags})
     */
    default int getMovementFlags() {
        return this.getFlingyMotion().getMovementFlags();
    }

    /**
     * Sets the movement flags.
     *
     * @param movementFlags the movement flags
     */
    default void setMovementFlags(int movementFlags) {
        this.getFlingyMotion().setMovementFlags(movementFlags);
    }

    /**
     * @return the direction the object faces, in direction steps clockwise from up
     */
    default int getHeading() {
        return this.getFlingyMotion().getHeading();
    }

    /**
     * Sets the direction the object faces.
     *
     * @param heading the direction
     */
    default void setHeading(int heading) {
        this.getFlingyMotion().setHeading(heading);
    }

    /**
     * @return the direction the object turns to
     */
    default int getTargetHeading() {
        return this.getFlingyMotion().getTargetHeading();
    }

    /**
     * Sets the direction the object turns to.
     *
     * @param targetHeading the direction
     */
    default void setTargetHeading(int targetHeading) {
        this.getFlingyMotion().setTargetHeading(targetHeading);
    }

    /**
     * @return the turn rate in direction steps per tick
     */
    default int getTurnRate() {
        return this.getFlingyMotion().getTurnRate();
    }

    /**
     * Sets the turn rate.
     *
     * @param turnRate the turn rate
     */
    default void setTurnRate(int turnRate) {
        this.getFlingyMotion().setTurnRate(turnRate);
    }

    /**
     * @return the direction the object moves in
     */
    default int getMovementDirection() {
        return this.getFlingyMotion().getMovementDirection();
    }

    /**
     * Sets the direction the object moves in.
     *
     * @param movementDirection the direction
     */
    default void setMovementDirection(int movementDirection) {
        this.getFlingyMotion().setMovementDirection(movementDirection);
    }

    /**
     * @return the direction toward the current waypoint
     */
    default int getDesiredMovementDirection() {
        return this.getFlingyMotion().getDesiredMovementDirection();
    }

    /**
     * Sets the direction toward the current waypoint.
     *
     * @param desiredMovementDirection the direction
     */
    default void setDesiredMovementDirection(int desiredMovementDirection) {
        this.getFlingyMotion().setDesiredMovementDirection(desiredMovementDirection);
    }

    /**
     * @return the top speed, fixed-point with eight fraction bits
     */
    default int getTopSpeed() {
        return this.getFlingyMotion().getTopSpeed();
    }

    /**
     * Sets the top speed.
     *
     * @param topSpeed the top speed, fixed-point with eight fraction bits
     */
    default void setTopSpeed(int topSpeed) {
        this.getFlingyMotion().setTopSpeed(topSpeed);
    }

    /**
     * @return the current speed, fixed-point with eight fraction bits
     */
    default int getCurrentSpeed() {
        return this.getFlingyMotion().getCurrentSpeed();
    }

    /**
     * Sets the current speed.
     *
     * @param currentSpeed the speed, fixed-point with eight fraction bits
     */
    default void setCurrentSpeed(int currentSpeed) {
        this.getFlingyMotion().setCurrentSpeed(currentSpeed);
    }

    /**
     * @return the speed the motion accelerates to, fixed-point with eight fraction bits
     */
    default int getNextSpeed() {
        return this.getFlingyMotion().getNextSpeed();
    }

    /**
     * Sets the speed the motion accelerates to.
     *
     * @param nextSpeed the speed, fixed-point with eight fraction bits
     */
    default void setNextSpeed(int nextSpeed) {
        this.getFlingyMotion().setNextSpeed(nextSpeed);
    }

    /**
     * @return the acceleration per tick, fixed-point with eight fraction bits
     */
    default int getAcceleration() {
        return this.getFlingyMotion().getAcceleration();
    }

    /**
     * Sets the acceleration per tick.
     *
     * @param acceleration the acceleration, fixed-point with eight fraction bits
     */
    default void setAcceleration(int acceleration) {
        this.getFlingyMotion().setAcceleration(acceleration);
    }

    /**
     * @return the horizontal velocity, fixed-point with eight fraction bits
     */
    default int getVelocityX() {
        return this.getFlingyMotion().getVelocityX();
    }

    /**
     * Sets the horizontal velocity.
     *
     * @param velocityX the velocity, fixed-point with eight fraction bits
     */
    default void setVelocityX(int velocityX) {
        this.getFlingyMotion().setVelocityX(velocityX);
    }

    /**
     * @return the vertical velocity, fixed-point with eight fraction bits
     */
    default int getVelocityY() {
        return this.getFlingyMotion().getVelocityY();
    }

    /**
     * Sets the vertical velocity.
     *
     * @param velocityY the velocity, fixed-point with eight fraction bits
     */
    default void setVelocityY(int velocityY) {
        this.getFlingyMotion().setVelocityY(velocityY);
    }

    /**
     * @return the horizontal position, fixed-point with eight fraction bits
     */
    default int getFixedPositionX() {
        return this.getFlingyMotion().getFixedPositionX();
    }

    /**
     * Sets the horizontal position with eight fraction bits.
     *
     * @param fixedPositionX the fixed-point position
     */
    default void setFixedPositionX(int fixedPositionX) {
        this.getFlingyMotion().setFixedPositionX(fixedPositionX);
    }

    /**
     * @return the vertical position, fixed-point with eight fraction bits
     */
    default int getFixedPositionY() {
        return this.getFlingyMotion().getFixedPositionY();
    }

    /**
     * Sets the vertical position with eight fraction bits.
     *
     * @param fixedPositionY the fixed-point position
     */
    default void setFixedPositionY(int fixedPositionY) {
        this.getFlingyMotion().setFixedPositionY(fixedPositionY);
    }

    /**
     * @return the horizontal map position of the movement destination
     */
    default int getMovementDestinationX() {
        return this.getFlingyMotion().getMovementDestinationX();
    }

    /**
     * Sets the horizontal map position of the movement destination.
     *
     * @param movementDestinationX the position
     */
    default void setMovementDestinationX(int movementDestinationX) {
        this.getFlingyMotion().setMovementDestinationX(movementDestinationX);
    }

    /**
     * @return the vertical map position of the movement destination
     */
    default int getMovementDestinationY() {
        return this.getFlingyMotion().getMovementDestinationY();
    }

    /**
     * Sets the vertical map position of the movement destination.
     *
     * @param movementDestinationY the position
     */
    default void setMovementDestinationY(int movementDestinationY) {
        this.getFlingyMotion().setMovementDestinationY(movementDestinationY);
    }

    /**
     * @return the horizontal map position of the current waypoint
     */
    default int getMovementWaypointX() {
        return this.getFlingyMotion().getMovementWaypointX();
    }

    /**
     * Sets the horizontal map position of the current waypoint.
     *
     * @param movementWaypointX the position
     */
    default void setMovementWaypointX(int movementWaypointX) {
        this.getFlingyMotion().setMovementWaypointX(movementWaypointX);
    }

    /**
     * @return the vertical map position of the current waypoint
     */
    default int getMovementWaypointY() {
        return this.getFlingyMotion().getMovementWaypointY();
    }

    /**
     * Sets the vertical map position of the current waypoint.
     *
     * @param movementWaypointY the position
     */
    default void setMovementWaypointY(int movementWaypointY) {
        this.getFlingyMotion().setMovementWaypointY(movementWaypointY);
    }

    /**
     * @return the horizontal map position the object turns to when it stands on its waypoint
     */
    default int getDirectionTargetX() {
        return this.getFlingyMotion().getDirectionTargetX();
    }

    /**
     * Sets the horizontal map position the object turns to when it stands on its waypoint.
     *
     * @param directionTargetX the position
     */
    default void setDirectionTargetX(int directionTargetX) {
        this.getFlingyMotion().setDirectionTargetX(directionTargetX);
    }

    /**
     * @return the vertical map position the object turns to when it stands on its waypoint
     */
    default int getDirectionTargetY() {
        return this.getFlingyMotion().getDirectionTargetY();
    }

    /**
     * Sets the vertical map position the object turns to when it stands on its waypoint.
     *
     * @param directionTargetY the position
     */
    default void setDirectionTargetY(int directionTargetY) {
        this.getFlingyMotion().setDirectionTargetY(directionTargetY);
    }

    /**
     * Resets every motion field to its initial value: no motion profile, every direction, speed, flag and coordinate {@code 0}.
     */
    default void resetMotion() {
        this.getFlingyMotion().reset();
    }
}

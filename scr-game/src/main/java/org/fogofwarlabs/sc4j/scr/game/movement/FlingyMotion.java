package org.fogofwarlabs.sc4j.scr.game.movement;

import org.fogofwarlabs.sc4j.engine.content.type.MotionProfile;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the flingy motion state of an SC:R unit or bullet ({@link FlingyEntity}): its motion profile, movement control and flags, heading,
 * directions, turn rate, speeds, acceleration, velocity, fixed-point position, destination, waypoint and direction target. The position
 * itself is the engine position of the entity.
 * <p>
 * The fields keep every value they are set to; an entity whose native fields are narrower narrows them in its setters.
 */
public final class FlingyMotion {
    private @Nullable MotionProfile motionProfile;
    private int movementControl;
    private int movementFlags;
    private int heading;
    private int targetHeading;
    private int turnRate;
    private int movementDirection;
    private int desiredMovementDirection;
    private int topSpeed;
    private int currentSpeed;
    private int nextSpeed;
    private int acceleration;
    private int velocityX;
    private int velocityY;
    private int fixedPositionX;
    private int fixedPositionY;

    private int movementDestinationX;
    private int movementDestinationY;
    private int movementWaypointX;
    private int movementWaypointY;
    private int directionTargetX;
    private int directionTargetY;

    /**
     * Creates a {@link FlingyMotion} instance with the motion fields at their initial values ({@link #reset()}).
     */
    public FlingyMotion() {
        this.motionProfile            = null;
        this.movementControl          = 0;
        this.movementFlags            = 0;
        this.heading                  = 0;
        this.targetHeading            = 0;
        this.turnRate                 = 0;
        this.movementDirection        = 0;
        this.desiredMovementDirection = 0;
        this.topSpeed                 = 0;
        this.currentSpeed             = 0;
        this.nextSpeed                = 0;
        this.acceleration             = 0;
        this.velocityX                = 0;
        this.velocityY                = 0;
        this.fixedPositionX           = 0;
        this.fixedPositionY           = 0;

        this.movementDestinationX = 0;
        this.movementDestinationY = 0;
        this.movementWaypointX    = 0;
        this.movementWaypointY    = 0;
        this.directionTargetX     = 0;
        this.directionTargetY     = 0;
    }

    /**
     * @return the motion profile that drives the object's motion, or {@code null} for none
     */
    public @Nullable MotionProfile getMotionProfile() {
        return this.motionProfile;
    }

    /**
     * Sets the motion profile that drives the object's motion.
     *
     * @param motionProfile the motion profile, or {@code null} for none
     */
    public void setMotionProfile(@Nullable MotionProfile motionProfile) {
        this.motionProfile = motionProfile;
    }

    /**
     * @return the movement control of the motion
     */
    public int getMovementControl() {
        return this.movementControl;
    }

    /**
     * Sets the movement control.
     *
     * @param movementControl the movement control
     */
    public void setMovementControl(int movementControl) {
        this.movementControl = movementControl;
    }

    /**
     * @return the movement flags ({@link FlingyMovementFlags})
     */
    public int getMovementFlags() {
        return this.movementFlags;
    }

    /**
     * Sets the movement flags.
     *
     * @param movementFlags the movement flags
     */
    public void setMovementFlags(int movementFlags) {
        this.movementFlags = movementFlags;
    }

    /**
     * @return the direction the object faces, in direction steps clockwise from up
     */
    public int getHeading() {
        return this.heading;
    }

    /**
     * Sets the direction the object faces.
     *
     * @param heading the direction
     */
    public void setHeading(int heading) {
        this.heading = heading;
    }

    /**
     * @return the direction the object turns to
     */
    public int getTargetHeading() {
        return this.targetHeading;
    }

    /**
     * Sets the direction the object turns to.
     *
     * @param targetHeading the direction
     */
    public void setTargetHeading(int targetHeading) {
        this.targetHeading = targetHeading;
    }

    /**
     * @return the turn rate in direction steps per tick
     */
    public int getTurnRate() {
        return this.turnRate;
    }

    /**
     * Sets the turn rate.
     *
     * @param turnRate the turn rate
     */
    public void setTurnRate(int turnRate) {
        this.turnRate = turnRate;
    }

    /**
     * @return the direction the object moves in
     */
    public int getMovementDirection() {
        return this.movementDirection;
    }

    /**
     * Sets the direction the object moves in.
     *
     * @param movementDirection the direction
     */
    public void setMovementDirection(int movementDirection) {
        this.movementDirection = movementDirection;
    }

    /**
     * @return the direction toward the current waypoint
     */
    public int getDesiredMovementDirection() {
        return this.desiredMovementDirection;
    }

    /**
     * Sets the direction toward the current waypoint.
     *
     * @param desiredMovementDirection the direction
     */
    public void setDesiredMovementDirection(int desiredMovementDirection) {
        this.desiredMovementDirection = desiredMovementDirection;
    }

    /**
     * @return the top speed, fixed-point with eight fraction bits
     */
    public int getTopSpeed() {
        return this.topSpeed;
    }

    /**
     * Sets the top speed.
     *
     * @param topSpeed the top speed, fixed-point with eight fraction bits
     */
    public void setTopSpeed(int topSpeed) {
        this.topSpeed = topSpeed;
    }

    /**
     * @return the current speed, fixed-point with eight fraction bits
     */
    public int getCurrentSpeed() {
        return this.currentSpeed;
    }

    /**
     * Sets the current speed.
     *
     * @param currentSpeed the speed, fixed-point with eight fraction bits
     */
    public void setCurrentSpeed(int currentSpeed) {
        this.currentSpeed = currentSpeed;
    }

    /**
     * @return the speed the motion accelerates to, fixed-point with eight fraction bits
     */
    public int getNextSpeed() {
        return this.nextSpeed;
    }

    /**
     * Sets the speed the motion accelerates to.
     *
     * @param nextSpeed the speed, fixed-point with eight fraction bits
     */
    public void setNextSpeed(int nextSpeed) {
        this.nextSpeed = nextSpeed;
    }

    /**
     * @return the acceleration per tick, fixed-point with eight fraction bits
     */
    public int getAcceleration() {
        return this.acceleration;
    }

    /**
     * Sets the acceleration per tick.
     *
     * @param acceleration the acceleration, fixed-point with eight fraction bits
     */
    public void setAcceleration(int acceleration) {
        this.acceleration = acceleration;
    }

    /**
     * @return the horizontal velocity, fixed-point with eight fraction bits
     */
    public int getVelocityX() {
        return this.velocityX;
    }

    /**
     * Sets the horizontal velocity.
     *
     * @param velocityX the velocity, fixed-point with eight fraction bits
     */
    public void setVelocityX(int velocityX) {
        this.velocityX = velocityX;
    }

    /**
     * @return the vertical velocity, fixed-point with eight fraction bits
     */
    public int getVelocityY() {
        return this.velocityY;
    }

    /**
     * Sets the vertical velocity.
     *
     * @param velocityY the velocity, fixed-point with eight fraction bits
     */
    public void setVelocityY(int velocityY) {
        this.velocityY = velocityY;
    }

    /**
     * @return the horizontal position, fixed-point with eight fraction bits
     */
    public int getFixedPositionX() {
        return this.fixedPositionX;
    }

    /**
     * Sets the horizontal position with eight fraction bits.
     *
     * @param fixedPositionX the fixed-point position
     */
    public void setFixedPositionX(int fixedPositionX) {
        this.fixedPositionX = fixedPositionX;
    }

    /**
     * @return the vertical position, fixed-point with eight fraction bits
     */
    public int getFixedPositionY() {
        return this.fixedPositionY;
    }

    /**
     * Sets the vertical position with eight fraction bits.
     *
     * @param fixedPositionY the fixed-point position
     */
    public void setFixedPositionY(int fixedPositionY) {
        this.fixedPositionY = fixedPositionY;
    }

    /**
     * @return the horizontal map position of the movement destination
     */
    public int getMovementDestinationX() {
        return this.movementDestinationX;
    }

    /**
     * Sets the horizontal map position of the movement destination.
     *
     * @param movementDestinationX the position
     */
    public void setMovementDestinationX(int movementDestinationX) {
        this.movementDestinationX = movementDestinationX;
    }

    /**
     * @return the vertical map position of the movement destination
     */
    public int getMovementDestinationY() {
        return this.movementDestinationY;
    }

    /**
     * Sets the vertical map position of the movement destination.
     *
     * @param movementDestinationY the position
     */
    public void setMovementDestinationY(int movementDestinationY) {
        this.movementDestinationY = movementDestinationY;
    }

    /**
     * @return the horizontal map position of the current waypoint
     */
    public int getMovementWaypointX() {
        return this.movementWaypointX;
    }

    /**
     * Sets the horizontal map position of the current waypoint.
     *
     * @param movementWaypointX the position
     */
    public void setMovementWaypointX(int movementWaypointX) {
        this.movementWaypointX = movementWaypointX;
    }

    /**
     * @return the vertical map position of the current waypoint
     */
    public int getMovementWaypointY() {
        return this.movementWaypointY;
    }

    /**
     * Sets the vertical map position of the current waypoint.
     *
     * @param movementWaypointY the position
     */
    public void setMovementWaypointY(int movementWaypointY) {
        this.movementWaypointY = movementWaypointY;
    }

    /**
     * @return the horizontal map position the object turns to when it stands on its waypoint
     */
    public int getDirectionTargetX() {
        return this.directionTargetX;
    }

    /**
     * Sets the horizontal map position the object turns to when it stands on its waypoint.
     *
     * @param directionTargetX the position
     */
    public void setDirectionTargetX(int directionTargetX) {
        this.directionTargetX = directionTargetX;
    }

    /**
     * @return the vertical map position the object turns to when it stands on its waypoint
     */
    public int getDirectionTargetY() {
        return this.directionTargetY;
    }

    /**
     * Sets the vertical map position the object turns to when it stands on its waypoint.
     *
     * @param directionTargetY the position
     */
    public void setDirectionTargetY(int directionTargetY) {
        this.directionTargetY = directionTargetY;
    }

    /**
     * Resets every motion field to its initial value: no motion profile, every direction, speed, flag and coordinate {@code 0}.
     */
    public void reset() {
        this.motionProfile            = null;
        this.movementControl          = 0;
        this.movementFlags            = 0;
        this.heading                  = 0;
        this.targetHeading            = 0;
        this.turnRate                 = 0;
        this.movementDirection        = 0;
        this.desiredMovementDirection = 0;
        this.topSpeed                 = 0;
        this.currentSpeed             = 0;
        this.nextSpeed                = 0;
        this.acceleration             = 0;
        this.velocityX                = 0;
        this.velocityY                = 0;
        this.fixedPositionX           = 0;
        this.fixedPositionY           = 0;

        this.movementDestinationX = 0;
        this.movementDestinationY = 0;
        this.movementWaypointX    = 0;
        this.movementWaypointY    = 0;
        this.directionTargetX     = 0;
        this.directionTargetY     = 0;
    }
}

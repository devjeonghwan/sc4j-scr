package org.fogofwarlabs.sc4j.scr.game.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.type.TechType;
import org.fogofwarlabs.sc4j.engine.content.type.UpgradeType;
import org.fogofwarlabs.sc4j.engine.production.ResearchSystem;
import org.fogofwarlabs.sc4j.scr.content.ScrNativeIds;
import org.fogofwarlabs.sc4j.scr.content.ScrResources;
import org.fogofwarlabs.sc4j.scr.data.type.ScrTechTypeView;
import org.fogofwarlabs.sc4j.scr.data.type.ScrUpgradeTypeView;
import org.fogofwarlabs.sc4j.scr.game.player.Player;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.unit.Unit;
import org.fogofwarlabs.sc4j.scr.game.unit.UnitQueries;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Serves the SC:R research as the engine {@link ResearchSystem}: the tech and the upgrade a building researches ({@link Unit#getResearchType()},
 * {@link Unit#getUpgradeType()}), their shared remaining time ({@link Unit#getUpgradeResearchTime()}) and the native start and cancel routines
 * ({@link UnitResearch#startResearch}, {@link UnitResearch#startUpgrade}, {@link UnitResearch#cancelResearch(Unit, boolean, int)},
 * {@link UnitResearch#cancelUpgrade(Unit, boolean, int)}), which test and spend or refund the cost themselves. The view holds no state and is no
 * state hash contributor.
 * <p>
 * The checks are the native tests without their side effects: the research or upgrade requirements ({@link ScrRequirementSystem#checkResearch},
 * {@link ScrRequirementSystem#checkUpgrade}), a building that already produces, researches or upgrades, and the minerals and gas of the owner.
 * The level costs and times are the native ones: the base value plus the factor times the levels the owner already has. The operations without an
 * instruction limit run the native routines with the limit of the current frame. The research advances in the unit phase of the SC:R frame
 * sequence, so this system is not a tick phase of the game.
 */
public final class ScrResearchSystem implements ResearchSystem {
    private @Nullable Game game;

    /**
     * Creates a {@link ScrResearchSystem} instance; it serves the SC:R game it finds when it is attached.
     */
    public ScrResearchSystem() {
        this.game = null;
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Binds the SC:R game system of the game.
     *
     * @param game the game
     */
    @Override
    public void attach(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) {
        this.game = game.getSystem(Game.SYSTEM_KEY);
    }

    /**
     * Runs this phase of the current tick.
     *
     * @param game the game
     * @throws UnsupportedOperationException always: the SC:R research advances in the unit phase of the SC:R frame sequence, so this system is
     *                                       not registered as a tick phase
     */
    @Override
    public void run(org.fogofwarlabs.sc4j.engine.game.@NotNull Game game) {
        throw Exceptions.newUnsupportedOperationException("The SC:R research runs in the unit phase of the SC:R frame sequence.");
    }

    /**
     * Checks whether a producer researches a tech or an upgrade.
     *
     * @param producer the producing unit
     * @return {@code true} if the producer researches, {@code false} otherwise
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     */
    @Override
    public boolean isResearching(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        Unit unit = Unit.of(producer);

        return unit.getResearchType() != UnitResearch.NO_TECHNOLOGY || unit.getUpgradeType() != UnitResearch.NO_UPGRADE;
    }

    /**
     * Returns the tech a producer researches.
     *
     * @param producer the producing unit
     * @return the tech, or {@code null} if the producer researches no tech
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     */
    @Override
    public @Nullable TechType getResearchedTech(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        return ScrNativeIds.techOf(Unit.of(producer).getResearchType());
    }

    /**
     * Returns the upgrade a producer researches the next level of.
     *
     * @param producer the producing unit
     * @return the upgrade, or {@code null} if the producer researches no upgrade
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     */
    @Override
    public @Nullable UpgradeType getResearchedUpgrade(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        return ScrNativeIds.upgradeOf(Unit.of(producer).getUpgradeType());
    }

    /**
     * Returns the ticks a producer's research still needs.
     *
     * @param producer the producing unit
     * @return the remaining ticks, {@code 0} without research
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     */
    @Override
    public int getResearchRemainingTime(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        return this.isResearching(producer) ? Unit.of(producer).getUpgradeResearchTime() : 0;
    }

    /**
     * Returns the ticks a producer's research takes in all, so that its progress is the share of this time that has passed.
     *
     * @param producer the producing unit
     * @return the ticks of the research, {@code 0} without research
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public int getResearchTotalTime(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        Unit unit = Unit.of(producer);
        Game game = this.requireGame();

        if (unit.getResearchType() != UnitResearch.NO_TECHNOLOGY) {
            return game.requireGameData().getTechTypes().getResearchTime(unit.getResearchType());
        }

        if (unit.getUpgradeType() != UnitResearch.NO_UPGRADE) {
            ScrUpgradeTypeView upgrades = game.requireGameData().getUpgradeTypes();
            int upgrade = unit.getUpgradeType();

            return upgrades.getResearchTime(upgrade) + upgrades.getResearchTimeFactor(upgrade) * (unit.getUpgradeLevel() - 1);
        }

        return 0;
    }

    /**
     * Returns what researching a tech costs.
     *
     * @param tech the tech
     * @return the cost: the {@code techdata.dat} minerals and gas
     * @throws IllegalStateException if the system is not attached
     * @throws NullPointerException  if the world was built without game data
     */
    @Override
    public @NotNull ResourceCost getCost(@NotNull TechType tech) {
        ScrTechTypeView techs = this.requireGame().requireGameData().getTechTypes();
        int technology = this.toNative(tech);

        return createCost(techs.getMineralCost(technology), techs.getGasCost(technology));
    }

    /**
     * Returns what researching one level of an upgrade costs.
     *
     * @param upgrade the upgrade
     * @param level   the level, at least {@code 1}
     * @return the cost: the {@code upgrades.dat} base minerals and gas plus the factors times the levels before it
     * @throws IllegalStateException if the system is not attached
     * @throws NullPointerException  if the world was built without game data
     */
    @Override
    public @NotNull ResourceCost getCost(@NotNull UpgradeType upgrade, int level) {
        ScrUpgradeTypeView upgrades = this.requireGame().requireGameData().getUpgradeTypes();
        int identifier = this.toNative(upgrade);
        int previousLevels = level - 1;

        return createCost(upgrades.getMineralCost(identifier) + upgrades.getMineralCostFactor(identifier) * previousLevels,
                          upgrades.getGasCost(identifier) + upgrades.getGasCostFactor(identifier) * previousLevels);
    }

    /**
     * Checks whether a producer may start researching a tech now, by the rules {@link #startResearch} applies. The owner of the producer is the
     * player the check is for.
     *
     * @param producer the producing unit
     * @param tech     the tech
     * @return {@link ActionVerdict#ALLOWED} if the research would start, else why not
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public @NotNull ActionVerdict checkResearch(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer, @NotNull TechType tech) {
        Unit unit = Unit.of(producer);
        int technology = this.toNative(tech);
        int requirement = this.requireGame().getRequirements().checkResearch(unit, technology, unit.getOwnerIndex());

        if (requirement != 0) {
            return ActionVerdict.ofRequirement(ScrRequirementResult.of(requirement));
        }

        if (isBusy(unit)) {
            return ActionVerdict.BUSY;
        }

        return this.checkResources(unit, this.getCost(tech));
    }

    /**
     * Checks whether a producer may start the next level of an upgrade now, by the rules {@link #startUpgrade} applies. The owner of the producer
     * is the player the check is for.
     *
     * @param producer the producing unit
     * @param upgrade  the upgrade
     * @return {@link ActionVerdict#ALLOWED} if the upgrade would start, else why not
     * @throws IllegalArgumentException if the producer is not an SC:R unit
     * @throws IllegalStateException    if the system is not attached
     * @throws NullPointerException     if the world was built without game data
     */
    @Override
    public @NotNull ActionVerdict checkUpgrade(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer, @NotNull UpgradeType upgrade) {
        Unit unit = Unit.of(producer);
        Game game = this.requireGame();
        int identifier = this.toNative(upgrade);
        int owner = unit.getOwnerIndex();
        int requirement = game.getRequirements().checkUpgrade(unit, identifier, owner);

        if (requirement != 0) {
            return ActionVerdict.ofRequirement(ScrRequirementResult.of(requirement));
        }

        if (isBusy(unit)) {
            return ActionVerdict.BUSY;
        }

        int level = game.getPlayerTable().requirePlayerUpgrades().getLevel(owner, identifier);

        return this.checkResources(unit, this.getCost(upgrade, level + 1));
    }

    /**
     * Starts researching a tech at a producer after checking it ({@link #checkResearch}) and spending its cost.
     * <p>
     * The native start ({@link UnitResearch#startResearch}) with the instruction limit of the current frame.
     *
     * @param producer the producing unit
     * @param tech     the tech
     * @return {@link ActionVerdict#ALLOWED} if the research started, else why not, and nothing changed
     * @throws IllegalArgumentException      if the producer is not an SC:R unit
     * @throws IllegalStateException         if the system is not attached
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if no frame runs
     */
    @Override
    public @NotNull ActionVerdict startResearch(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer, @NotNull TechType tech) {
        ActionVerdict verdict = this.checkResearch(producer, tech);

        if (verdict != ActionVerdict.ALLOWED) {
            return verdict;
        }

        Game game = this.requireGame();
        boolean started = game.getUnitResearch().startResearch(Unit.of(producer), this.toNative(tech), game.requireFrame().getInstructionLimit());

        return started ? ActionVerdict.ALLOWED : ActionVerdict.UNSUPPORTED;
    }

    /**
     * Starts the next level of an upgrade at a producer after checking it ({@link #checkUpgrade}) and spending its cost.
     * <p>
     * The native start ({@link UnitResearch#startUpgrade}) with the instruction limit of the current frame.
     *
     * @param producer the producing unit
     * @param upgrade  the upgrade
     * @return {@link ActionVerdict#ALLOWED} if the upgrade started, else why not, and nothing changed
     * @throws IllegalArgumentException      if the producer is not an SC:R unit
     * @throws IllegalStateException         if the system is not attached
     * @throws NullPointerException          if the world was built without game data
     * @throws UnsupportedOperationException if no frame runs
     */
    @Override
    public @NotNull ActionVerdict startUpgrade(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer, @NotNull UpgradeType upgrade) {
        ActionVerdict verdict = this.checkUpgrade(producer, upgrade);

        if (verdict != ActionVerdict.ALLOWED) {
            return verdict;
        }

        Game game = this.requireGame();
        boolean started = game.getUnitResearch().startUpgrade(Unit.of(producer), this.toNative(upgrade), game.requireFrame().getInstructionLimit());

        return started ? ActionVerdict.ALLOWED : ActionVerdict.UNSUPPORTED;
    }

    /**
     * Cancels the research of a producer.
     * <p>
     * The native cancellation with a full refund ({@link UnitResearch#cancelResearch(Unit, boolean, int)} or
     * {@link UnitResearch#cancelUpgrade(Unit, boolean, int)}) with the instruction limit of the current frame.
     *
     * @param producer the producing unit
     * @return {@code true} if a research was cancelled, {@code false} if the producer researches nothing
     * @throws IllegalArgumentException      if the producer is not an SC:R unit
     * @throws IllegalStateException         if the system is not attached
     * @throws UnsupportedOperationException if no frame runs
     */
    @Override
    public boolean cancelResearch(org.fogofwarlabs.sc4j.engine.entity.@NotNull Unit producer) {
        Unit unit = Unit.of(producer);
        Game game = this.requireGame();
        int instructionLimit = game.requireFrame().getInstructionLimit();

        if (unit.getResearchType() != UnitResearch.NO_TECHNOLOGY) {
            game.getUnitResearch().cancelResearch(unit, false, instructionLimit);

            return true;
        }

        if (unit.getUpgradeType() != UnitResearch.NO_UPGRADE) {
            game.getUnitResearch().cancelUpgrade(unit, false, instructionLimit);

            return true;
        }

        return false;
    }

    private static @NotNull ResourceCost createCost(int minerals, int gas) {
        return new ResourceCost.Builder().add(ScrResources.MINERALS, minerals).add(ScrResources.GAS, gas).build();
    }

    private static boolean isBusy(@NotNull Unit unit) {
        return UnitQueries.isProducing(unit) || unit.getResearchType() != UnitResearch.NO_TECHNOLOGY ||
               unit.getUpgradeType() != UnitResearch.NO_UPGRADE;
    }

    /**
     * Checks whether the owner of a producer holds the minerals and gas of a cost.
     *
     * @param unit the producing unit
     * @param cost the cost of minerals and gas
     * @return {@link ActionVerdict#ALLOWED}, or the verdict of the first missing resource
     */
    private @NotNull ActionVerdict checkResources(@NotNull Unit unit, @NotNull ResourceCost cost) {
        Player player = this.requireGame().getPlayerTable().getPlayer(unit.getOwnerIndex());

        if (player == null) {
            return ActionVerdict.ALLOWED;
        }

        if (player.getMinerals() < cost.getAmount(ScrResources.MINERALS)) {
            return ActionVerdict.ofMissingResource(ScrResources.MINERALS);
        }

        if (player.getGas() < cost.getAmount(ScrResources.GAS)) {
            return ActionVerdict.ofMissingResource(ScrResources.GAS);
        }

        return ActionVerdict.ALLOWED;
    }

    private int toNative(@NotNull org.fogofwarlabs.sc4j.engine.content.type.ContentType type) {
        return ScrNativeIds.toNative(this.requireGame().getEngineGame().getContent().getDefinition(), type);
    }

    private @NotNull Game requireGame() {
        Game attached = this.game;

        if (attached == null) {
            throw Exceptions.newIllegalStateException("The SC:R research system is not attached.");
        }

        return attached;
    }
}

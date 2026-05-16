/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package dev.levusach.macediveonly.modules;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.entity.player.PlayerMoveEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.mixininterface.IVec3d;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.friends.Friends;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.entity.EntityUtils;
import meteordevelopment.meteorclient.utils.entity.SortPriority;
import meteordevelopment.meteorclient.utils.entity.fakeplayer.FakePlayerEntity;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.player.Rotations;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;
import net.minecraft.network.packet.c2s.play.CloseHandledScreenC2SPacket;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.world.GameMode;

import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

public class MaceDive extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgTargeting = settings.createGroup("Targeting");
    private final SettingGroup sgMovement = settings.createGroup("Movement");
    private final SettingGroup sgLegit = settings.createGroup("Legit");
    private final SettingGroup sgInventory = settings.createGroup("Inventory");
    private final SettingGroup sgDebug = settings.createGroup("Debug");

    private final Setting<Mode> mode = sgGeneral.add(new EnumSetting.Builder<Mode>()
        .name("mode")
        .description("Rage uses the fast firework dive loop. Legit flies smoothly and only hits when aimed.")
        .defaultValue(Mode.Rage)
        .build()
    );

    private final Setting<Double> targetRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("target-range")
        .description("Player search range.")
        .defaultValue(16)
        .min(1)
        .sliderRange(1, 32)
        .build()
    );

    private final Setting<Double> attackRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("attack-range")
        .description("Distance to swap chestplate and attack.")
        .defaultValue(3.35)
        .min(1)
        .sliderRange(1, 8)
        .build()
    );

    private final Setting<Double> rageExtraAttackRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("rage-extra-attack-range")
        .description("Extra predictive attack range in rage mode.")
        .defaultValue(1.0)
        .min(0)
        .sliderRange(0, 3)
        .visible(() -> mode.get() == Mode.Rage)
        .build()
    );

    private final Setting<Boolean> rageSilent = sgGeneral.add(new BoolSetting.Builder()
        .name("rage-silent")
        .description("Uses silent server-side rotations for rage movement, rockets and attacks.")
        .defaultValue(true)
        .visible(() -> mode.get() == Mode.Rage)
        .build()
    );

    private final Setting<Integer> ragePredictTicks = sgGeneral.add(new IntSetting.Builder()
        .name("rage-predict-ticks")
        .description("Ticks ahead to lead the target in rage mode.")
        .defaultValue(2)
        .min(0)
        .sliderRange(0, 5)
        .visible(() -> mode.get() == Mode.Rage)
        .build()
    );

    private final Setting<Boolean> ragePingCompensation = sgGeneral.add(new BoolSetting.Builder()
        .name("rage-ping-compensation")
        .description("Starts rage recovery, prep and hits earlier based on latency.")
        .defaultValue(true)
        .visible(() -> mode.get() == Mode.Rage)
        .build()
    );

    private final Setting<Double> ragePingFactor = sgGeneral.add(new DoubleSetting.Builder()
        .name("rage-ping-factor")
        .description("Multiplier for latency based rage lead.")
        .defaultValue(1.0)
        .min(0)
        .sliderRange(0, 2)
        .visible(() -> mode.get() == Mode.Rage && ragePingCompensation.get())
        .build()
    );

    private final Setting<Integer> rageMaxPingLeadTicks = sgGeneral.add(new IntSetting.Builder()
        .name("rage-max-ping-lead-ticks")
        .description("Maximum latency lead used by rage recovery.")
        .defaultValue(6)
        .min(0)
        .sliderRange(0, 10)
        .visible(() -> mode.get() == Mode.Rage && ragePingCompensation.get())
        .build()
    );

    private final Setting<Double> rageMaxGroundLead = sgGeneral.add(new DoubleSetting.Builder()
        .name("rage-max-ground-lead")
        .description("Maximum extra ground distance reserved for ping recovery.")
        .defaultValue(12)
        .min(0)
        .sliderRange(0, 24)
        .visible(() -> mode.get() == Mode.Rage && ragePingCompensation.get())
        .build()
    );

    private final Setting<Double> prepRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("prep-range")
        .description("Distance to pre-equip chestplate and mace before the hit.")
        .defaultValue(6.4)
        .min(1)
        .sliderRange(1, 10)
        .build()
    );

    private final Setting<Double> height = sgGeneral.add(new DoubleSetting.Builder()
        .name("height")
        .description("How high above the target to climb before diving.")
        .defaultValue(24)
        .min(4)
        .sliderRange(4, 80)
        .build()
    );

    private final Setting<TargetMode> targetMode = sgTargeting.add(new EnumSetting.Builder<TargetMode>()
        .name("target-mode")
        .description("How to select a target.")
        .defaultValue(TargetMode.Nearest)
        .build()
    );

    private final Setting<Set<EntityType<?>>> entities = sgTargeting.add(new EntityTypeListSetting.Builder()
        .name("entities")
        .description("Entity types to target.")
        .onlyAttackable()
        .defaultValue(EntityType.PLAYER)
        .build()
    );

    private final Setting<SortPriority> priority = sgTargeting.add(new EnumSetting.Builder<SortPriority>()
        .name("priority")
        .description("Which target to prefer.")
        .defaultValue(SortPriority.LowestDistance)
        .visible(() -> targetMode.get() == TargetMode.Nearest)
        .build()
    );

    private final Setting<Integer> targetScanInterval = sgTargeting.add(new IntSetting.Builder()
        .name("target-scan-interval")
        .description("Ticks between target scans when no target is locked.")
        .defaultValue(3)
        .min(1)
        .sliderRange(1, 20)
        .visible(() -> targetMode.get() == TargetMode.Nearest)
        .build()
    );

    private final Setting<Boolean> ignoreFriends = sgTargeting.add(new BoolSetting.Builder()
        .name("ignore-friends")
        .description("Does not target Meteor friends.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> ignoreCreative = sgTargeting.add(new BoolSetting.Builder()
        .name("ignore-creative")
        .description("Does not target creative players.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> ignoreNamed = sgTargeting.add(new BoolSetting.Builder()
        .name("ignore-named")
        .description("Does not target named entities.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Double> ascendSpeed = sgMovement.add(new DoubleSetting.Builder()
        .name("ascend-speed")
        .description("Upward speed while climbing.")
        .defaultValue(0.45)
        .min(0.1)
        .sliderRange(0.1, 1.5)
        .build()
    );

    private final Setting<Double> ascendHorizontalSpeed = sgMovement.add(new DoubleSetting.Builder()
        .name("ascend-horizontal-speed")
        .description("Small horizontal speed toward the target while climbing.")
        .defaultValue(0.35)
        .min(0)
        .sliderRange(0, 1.5)
        .build()
    );

    private final Setting<Double> diveSpeed = sgMovement.add(new DoubleSetting.Builder()
        .name("dive-speed")
        .description("Downward speed while diving.")
        .defaultValue(1.35)
        .min(0.1)
        .sliderRange(0.1, 3)
        .build()
    );

    private final Setting<Double> horizontalSpeed = sgMovement.add(new DoubleSetting.Builder()
        .name("horizontal-speed")
        .description("Horizontal speed toward the target.")
        .defaultValue(1.1)
        .min(0.1)
        .sliderRange(0.1, 3)
        .build()
    );

    private final Setting<Integer> retargetDelay = sgMovement.add(new IntSetting.Builder()
        .name("retarget-delay")
        .description("Ticks to wait after each attack before climbing again.")
        .defaultValue(0)
        .min(0)
        .sliderRange(0, 20)
        .build()
    );

    private final Setting<Boolean> useRockets = sgMovement.add(new BoolSetting.Builder()
        .name("use-rockets")
        .description("Uses one firework when starting a climb/recover cycle.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> rocketDelay = sgMovement.add(new IntSetting.Builder()
        .name("rocket-delay")
        .description("Minimum ticks between firework uses.")
        .defaultValue(24)
        .min(1)
        .sliderRange(1, 60)
        .visible(useRockets::get)
        .build()
    );

    private final Setting<Boolean> rocketAfterHit = sgMovement.add(new BoolSetting.Builder()
        .name("rocket-after-hit")
        .description("Allows another firework immediately after a mace hit.")
        .defaultValue(true)
        .visible(useRockets::get)
        .build()
    );

    private final Setting<Integer> rageRocketDelay = sgMovement.add(new IntSetting.Builder()
        .name("rage-rocket-delay")
        .description("Minimum ticks between fireworks in rage mode.")
        .defaultValue(4)
        .min(1)
        .sliderRange(1, 20)
        .visible(() -> useRockets.get() && mode.get() == Mode.Rage)
        .build()
    );

    private final Setting<Integer> elytraSwapDelay = sgMovement.add(new IntSetting.Builder()
        .name("elytra-swap-delay")
        .description("Ticks to keep the chestplate on after attacking.")
        .defaultValue(0)
        .min(0)
        .sliderRange(0, 10)
        .build()
    );

    private final Setting<Integer> chestplateLeadTicks = sgMovement.add(new IntSetting.Builder()
        .name("chestplate-lead-ticks")
        .description("Ticks to wait between chestplate swap and attack. 0 keeps the elytra until the hit tick.")
        .defaultValue(0)
        .min(0)
        .sliderRange(0, 5)
        .build()
    );

    private final Setting<Integer> attackSpamTicks = sgMovement.add(new IntSetting.Builder()
        .name("attack-spam-ticks")
        .description("Ticks to keep attacking after entering hit range.")
        .defaultValue(5)
        .min(1)
        .sliderRange(1, 12)
        .build()
    );

    private final Setting<Double> climbPitch = sgMovement.add(new DoubleSetting.Builder()
        .name("climb-pitch")
        .description("Pitch used while flying upward.")
        .defaultValue(-28)
        .range(-90, 90)
        .sliderRange(-60, 20)
        .build()
    );

    private final Setting<Boolean> rotateWhileFlying = sgMovement.add(new BoolSetting.Builder()
        .name("rotate-while-flying")
        .description("Faces the target while climbing and diving.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Double> rotationSpeed = sgMovement.add(new DoubleSetting.Builder()
        .name("rotation-speed")
        .description("Maximum visible camera turn speed in degrees per tick.")
        .defaultValue(90)
        .min(1)
        .sliderRange(1, 180)
        .visible(rotateWhileFlying::get)
        .build()
    );

    private final Setting<Double> safetyGroundDistance = sgMovement.add(new DoubleSetting.Builder()
        .name("safety-ground-distance")
        .description("Re-equips elytra if a dive or failed hit gets too close to the ground.")
        .defaultValue(7)
        .min(0)
        .sliderRange(0, 16)
        .build()
    );

    private final Setting<Boolean> legitSlowRotate = sgLegit.add(new BoolSetting.Builder()
        .name("legit-slow-rotate")
        .description("Rotates smoothly in legit mode.")
        .defaultValue(true)
        .visible(() -> mode.get() == Mode.Legit)
        .build()
    );

    private final Setting<Integer> legitReactionMin = sgLegit.add(new IntSetting.Builder()
        .name("legit-reaction-min")
        .description("Minimum reaction time in ticks.")
        .defaultValue(0)
        .min(0)
        .sliderRange(0, 10)
        .visible(() -> mode.get() == Mode.Legit)
        .build()
    );

    private final Setting<Integer> legitReactionMax = sgLegit.add(new IntSetting.Builder()
        .name("legit-reaction-max")
        .description("Maximum reaction time in ticks.")
        .defaultValue(2)
        .min(0)
        .sliderRange(0, 15)
        .visible(() -> mode.get() == Mode.Legit)
        .build()
    );

    private final Setting<Integer> legitAttackInterval = sgLegit.add(new IntSetting.Builder()
        .name("legit-attack-interval")
        .description("Ticks between attack attempts in legit mode.")
        .defaultValue(5)
        .min(1)
        .sliderRange(1, 20)
        .visible(() -> mode.get() == Mode.Legit)
        .build()
    );

    private final Setting<Double> legitRotateSpeed = sgLegit.add(new DoubleSetting.Builder()
        .name("legit-rotate-speed")
        .description("Maximum camera speed in degrees per tick in legit mode.")
        .defaultValue(22)
        .min(1)
        .sliderRange(1, 36)
        .visible(() -> mode.get() == Mode.Legit && legitSlowRotate.get())
        .build()
    );

    private final Setting<Double> legitRotateAcceleration = sgLegit.add(new DoubleSetting.Builder()
        .name("legit-rotate-acceleration")
        .description("Maximum camera acceleration in degrees per tick in legit mode.")
        .defaultValue(6.0)
        .min(0.2)
        .sliderRange(0.2, 12)
        .visible(() -> mode.get() == Mode.Legit && legitSlowRotate.get())
        .build()
    );

    private final Setting<Integer> legitMissChance = sgLegit.add(new IntSetting.Builder()
        .name("legit-miss-chance")
        .description("Chance to intentionally miss an attack in legit mode.")
        .defaultValue(0)
        .range(0, 100)
        .sliderRange(0, 30)
        .visible(() -> mode.get() == Mode.Legit)
        .build()
    );

    private final Setting<Double> legitJitter = sgLegit.add(new DoubleSetting.Builder()
        .name("legit-jitter")
        .description("Maximum camera jitter in degrees in legit mode.")
        .defaultValue(0.02)
        .min(0)
        .sliderRange(0, 3)
        .visible(() -> mode.get() == Mode.Legit)
        .build()
    );

    private final Setting<Chestplate> chestplate = sgInventory.add(new EnumSetting.Builder<Chestplate>()
        .name("chestplate")
        .description("Which chestplate to use before hitting.")
        .defaultValue(Chestplate.Any)
        .build()
    );

    private final Setting<Integer> armorSyncExtraTicks = sgInventory.add(new IntSetting.Builder()
        .name("armor-sync-extra-ticks")
        .description("Extra ticks to wait for the server to confirm armor swaps.")
        .defaultValue(3)
        .min(0)
        .sliderRange(0, 12)
        .build()
    );

    private final Setting<Boolean> closeInventory = sgInventory.add(new BoolSetting.Builder()
        .name("close-inventory")
        .description("Sends an inventory close packet after armor swaps.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> debug = sgDebug.add(new BoolSetting.Builder()
        .name("debug")
        .description("Writes Mace Dive diagnostics to latest.log.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Integer> debugInterval = sgDebug.add(new IntSetting.Builder()
        .name("debug-interval")
        .description("Ticks between repeated debug status lines.")
        .defaultValue(10)
        .min(1)
        .sliderRange(1, 40)
        .visible(debug::get)
        .build()
    );

    private LivingEntity target;
    private State state;
    private int jumpTimer;
    private int waitTimer;
    private int rocketTimer;
    private int attackPrepTimer;
    private int elytraSwapTimer;
    private int attackSpamTimer;
    private int aimSettleTimer;
    private int debugTimer;
    private int armorSyncTimer;
    private int missingElytraTimer;
    private int legitReactionTimer;
    private int legitAttackTimer;
    private int targetSearchTimer;
    private int distanceCacheTick;
    private int groundCacheTick;
    private double cachedDistanceSq;
    private double cachedGroundDistance;
    private double cachedGroundMaxDistance;
    private double legitYawVelocity;
    private double legitPitchVelocity;
    private float targetHealthBeforeAttack;
    private boolean incrementJumpTimer;
    private boolean usedRocket;
    private PendingArmor pendingArmor;
    private final BlockPos.Mutable groundCheckPos = new BlockPos.Mutable();

    public MaceDive() {
        super(Categories.Combat, "mace-dive", "Climbs with elytra, dives into a target, swaps to chestplate and hits with a mace.");
    }

    @Override
    public void onActivate() {
        target = null;
        state = State.Acquire;
        jumpTimer = 0;
        waitTimer = 0;
        rocketTimer = 0;
        attackPrepTimer = 0;
        elytraSwapTimer = 0;
        attackSpamTimer = 0;
        aimSettleTimer = 0;
        debugTimer = 0;
        armorSyncTimer = 0;
        missingElytraTimer = 0;
        legitReactionTimer = 0;
        legitAttackTimer = 0;
        targetSearchTimer = 0;
        distanceCacheTick = -1;
        groundCacheTick = -1;
        cachedDistanceSq = Double.POSITIVE_INFINITY;
        cachedGroundDistance = Double.POSITIVE_INFINITY;
        cachedGroundMaxDistance = 0;
        legitYawVelocity = 0;
        legitPitchVelocity = 0;
        targetHealthBeforeAttack = 0;
        incrementJumpTimer = false;
        usedRocket = false;
        pendingArmor = PendingArmor.None;
        debugLog("activated");
    }

    @Override
    public void onDeactivate() {
        debugLog("deactivated state={} target={}", state, targetName());
        target = null;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.world == null) return;
        if (rocketTimer > 0) rocketTimer--;
        if (missingElytraTimer > 0) missingElytraTimer--;
        if (legitAttackTimer > 0) legitAttackTimer--;
        tickArmorSync();

        if (handleEmergencyGroundRecovery()) return;

        if (shouldSaveWithElytra()) {
            if (debug.get()) debugLog("safety: re-equipping elytra; groundDistance={} effectiveSafety={} pingLead={} state={} chest={}", format(distanceToGroundCached(effectiveSafetyGroundDistance())), format(effectiveSafetyGroundDistance()), ragePingLeadTicks(), state, chestItemName());
            equipElytraOrStop();
            state = State.Ascend;
            return;
        }

        if (waitTimer > 0) {
            debugEvery("waiting retarget/swap timer={}", waitTimer);
            waitTimer--;
            return;
        }

        if (isBadTarget(target)) {
            if (target != null) debugLog("target lost: {}", targetName());
            if (target == null && targetMode.get() == TargetMode.Nearest && targetSearchTimer > 0) {
                targetSearchTimer--;
                return;
            }

            target = getTarget();
            targetSearchTimer = target == null ? targetScanInterval.get() : 0;
            resetLegitReaction();
            distanceCacheTick = -1;
            if (target != null && debug.get()) debugLog("target acquired: {} dist={} hp={}", targetName(), format(Math.sqrt(distanceToTargetBoxSq())), format(target.getHealth()));
            else if (target == null && debug.get()) debugEvery("no valid target; mode={} selectedTypes={} range={}", targetMode.get(), entities.get().size(), format(targetRange.get()));
            state = target == null ? State.Acquire : State.Ascend;
        }

        if (target == null) {
            if (!hasElytraEquipped()) equipElytraOrStop();
            attackSpamTimer = 0;
            return;
        }
        tickDebugStatus();

        switch (state) {
            case Acquire -> state = State.Ascend;
            case Ascend -> tickAscend();
            case Dive -> tickDive();
            case AttackPrep -> tickAttackPrep();
            case AttackSpam -> tickAttackSpam();
            case ReEquipElytra -> tickReEquipElytra();
        }
    }

    @EventHandler
    private void onMove(PlayerMoveEvent event) {
        if (!shouldControlFlightMovement()) return;
        if (!hasElytraEquipped() || !mc.player.isGliding()) return;

        Vec3d targetPos = getMovementTargetPos();
        double x = targetPos.x - mc.player.getX();
        double z = targetPos.z - mc.player.getZ();
        double horizontal = Math.sqrt(x * x + z * z);

        double xVel = 0;
        double zVel = 0;
        if (horizontal > 1.0E-5) {
            double speed = Math.min(state == State.Ascend ? effectiveAscendHorizontalSpeed() : effectiveHorizontalSpeed(), horizontal);
            xVel = x / horizontal * speed;
            zVel = z / horizontal * speed;
        }

        double yVel = switch (state) {
            case Ascend -> effectiveAscendSpeed();
            case Dive -> shouldAbortDiveForGround() ? effectiveEmergencyAscendSpeed() : -effectiveDiveSpeed();
            case AttackPrep -> -effectiveDiveSpeed();
            case ReEquipElytra -> effectiveEmergencyAscendSpeed();
            default -> 0;
        };

        if (usesSmoothedMovement()) {
            double horizontalDelta = movementHorizontalDelta();
            double verticalDelta = movementVerticalDelta();
            Vec3d velocity = mc.player.getVelocity();
            xVel = approach(velocity.x, xVel, horizontalDelta);
            yVel = approach(velocity.y, yVel, verticalDelta);
            zVel = approach(velocity.z, zVel, horizontalDelta);
        }

        ((IVec3d) event.movement).meteor$set(xVel, yVel, zVel);
    }

    private boolean shouldControlFlightMovement() {
        if (target == null || state == State.Acquire || state == State.AttackSpam) return false;
        if (state == State.Ascend || state == State.Dive) return true;
        if (state == State.AttackPrep) return isWaitingForArmor(PendingArmor.Chestplate);
        if (state == State.ReEquipElytra) return isWaitingForArmor(PendingArmor.Elytra);
        return false;
    }

    private void tickAscend() {
        if (!equipElytraOrStop()) {
            if (!isWaitingForArmor(PendingArmor.Elytra)) debugLog("ascend failed: no elytra");
            return;
        }
        startGliding();
        rotateForFlight();
        useRocketOnce();

        if (hasReachedDiveHeight()) {
            if (debug.get()) debugLog("height reached: playerY={} targetY={} aboveTarget={} requiredHeight={} aboveGround={} requiredGround={} pingLead={} -> dive", format(mc.player.getY()), format(target.getY()), format(mc.player.getY() - target.getY()), format(effectiveDiveHeight()), format(heightAboveGround(effectiveDiveHeight() + effectiveDiveGroundClearance() + 8)), format(effectiveDiveGroundClearance()), ragePingLeadTicks());
            usedRocket = false;
            state = State.Dive;
        }
    }

    private void tickDive() {
        if (!hasElytraEquipped()) {
            debugLog("dive interrupted: elytra not equipped");
            state = State.Ascend;
            return;
        }

        startGliding();
        rotateForFlight();

        if (shouldAbortDiveForGround()) {
            if (debug.get()) debugLog("ground avoid: dist={} groundDistance={} emergency={} pingLead={} -> ascend", format(Math.sqrt(distanceToTargetBoxSq())), format(distanceToGroundCached(emergencyGroundDistance())), format(emergencyGroundDistance()), ragePingLeadTicks());
            state = State.Ascend;
            return;
        }

        if (canPrepTarget()) {
            if (!equipChestplate()) {
                if (isWaitingForArmor(PendingArmor.Chestplate)) {
                    state = State.AttackPrep;
                    return;
                }
                debugLog("prep failed: no chestplate found; setting={}", chestplate.get());
                error("No chestplate.");
                toggle();
                return;
            }

            FindItemResult mace = InvUtils.findInHotbar(stack -> stack.getItem() == Items.MACE);
            if (!mace.found()) {
                debugLog("prep failed: no mace in hotbar");
                error("No mace in hotbar.");
                toggle();
                return;
            }

            InvUtils.swap(mace.slot(), false);
            attackPrepTimer = shouldHitNow() ? 0 : chestplateLeadTicks.get();
            if (debug.get()) debugLog("prep entered: dist={} attackRange={} effectiveAttackRange={} prepRange={} effectivePrepRange={} chest={} pending={} armorWait={} maceSlot={} leadTicks={} pingLead={}", format(Math.sqrt(distanceToTargetBoxSq())), format(attackRange.get()), format(effectiveAttackRange()), format(prepRange.get()), format(effectivePrepRange()), chestItemName(), pendingArmor, armorSyncTimer, mace.slot(), attackPrepTimer, ragePingLeadTicks());
            if (attackPrepTimer <= 0) {
                if (shouldHitNow()) {
                    startAttackSpam();
                } else {
                    state = State.AttackPrep;
                }
            } else {
                state = State.AttackPrep;
            }
        }
    }

    private void tickAttackPrep() {
        if (target == null) {
            equipElytraOrStop();
            state = State.Ascend;
            return;
        }

        rotateForFlight();
        if (!tickLegitReaction()) return;

        if (shouldHitNow()) {
            attackPrepTimer = 0;
            startAttackSpam();
            return;
        }

        if (attackPrepTimer > 0) {
            if (debug.get()) debugEvery("attack prep waiting leadTicks={} dist={}", attackPrepTimer, format(Math.sqrt(distanceToTargetBoxSq())));
            attackPrepTimer--;
            return;
        }

        if (!shouldHitNow()) {
            rotateForFlight();
            if (!canPrepTarget() || shouldSaveWithElytra()) {
                if (debug.get()) debugLog("prep cancelled: dist={} canPrep={} safety={}", format(Math.sqrt(distanceToTargetBoxSq())), canPrepTarget(), shouldSaveWithElytra());
                equipElytraOrStop();
                state = State.Ascend;
            }
            return;
        }

        startAttackSpam();
    }

    private void tickAttackSpam() {
        if (target == null) {
            equipElytraOrStop();
            state = State.Ascend;
            return;
        }

        rotateForFlight();
        if (!tickLegitReaction()) return;

        if (target.getHealth() < targetHealthBeforeAttack || target.isDead() || !target.isAlive()) {
            if (debug.get()) debugLog("attack window finished: health changed before={} now={} alive={}", format(targetHealthBeforeAttack), format(target.getHealth()), target.isAlive());
            finishAttackWindow();
            return;
        }

        if (attackSpamTimer <= 0 || !canKeepRageAttackWindow()) {
            if (debug.get()) debugLog("attack window expired/cancelled: spamTimer={} dist={} canPrep={} safety={}", attackSpamTimer, format(Math.sqrt(distanceToTargetBoxSq())), canPrepTarget(), shouldSaveWithElytra());
            finishAttackWindow();
            return;
        }

        if (aimSettleTimer > 0) {
            if (debug.get()) debugEvery("aim settling: timer={} crosshair={}", aimSettleTimer, crosshairName());
            aimSettleTimer--;
            return;
        }

        if (canReachTarget() || willReachTargetNextTick()) {
            attackTarget();
        }
        else if (debug.get()) debugEvery("cannot reach: dist={} attackRange={} nextTick={}", format(Math.sqrt(distanceToTargetBoxSq())), format(effectiveAttackRange()), willReachTargetNextTick());
        attackSpamTimer--;
    }

    private void tickReEquipElytra() {
        if (elytraSwapTimer > 0) {
            elytraSwapTimer--;
            return;
        }

        if (!equipElytraOrStop()) return;
        waitTimer = retargetDelay.get();
        usedRocket = !rocketAfterHit.get();
        debugLog("re-equipped elytra: waitTimer={} usedRocket={} chest={}", waitTimer, usedRocket, chestItemName());
        state = State.Ascend;
    }

    private void startAttackSpam() {
        if (!equipChestplate()) {
            if (isWaitingForArmor(PendingArmor.Chestplate)) return;
            debugLog("attack failed: no chestplate found; setting={}", chestplate.get());
            error("No chestplate.");
            toggle();
            return;
        }

        targetHealthBeforeAttack = target.getHealth();
        attackSpamTimer = effectiveAttackSpamTicks();
        aimSettleTimer = 0;
        state = State.AttackSpam;
        if (debug.get()) debugLog("attack spam started: target={} hp={} dist={} ticks={} pingLead={} closing={}", targetName(), format(targetHealthBeforeAttack), format(Math.sqrt(distanceToTargetBoxSq())), attackSpamTimer, ragePingLeadTicks(), format(estimateClosingSpeed()));
        if (mode.get() == Mode.Rage && (canReachTarget() || willReachTargetNextTick())) attackTarget();
    }

    private void finishAttackWindow() {
        attackSpamTimer = 0;
        elytraSwapTimer = elytraSwapDelay.get();
        state = State.ReEquipElytra;
    }

    private Vec3d getMovementTargetPos() {
        if (target == null) return mc.player.getEntityPos();
        if (mode.get() == Mode.Rage) {
            if (state == State.Ascend || state == State.ReEquipElytra) return target.getEntityPos();
            return predictedTargetPos(1, 1.5);
        }

        if (mode.get() == Mode.Legit) {
            if (state == State.Ascend || state == State.ReEquipElytra) return legitClimbTargetPos();
            return predictedTargetPos(1, 0.9);
        }

        return predictedTargetPos();
    }

    private Vec3d legitClimbTargetPos() {
        if (target == null) return mc.player.getEntityPos();

        double horizontal = horizontalDistanceToTarget();
        if (horizontal <= 5.5) return new Vec3d(mc.player.getX(), target.getY(), mc.player.getZ());

        double pull = MathHelper.clamp((horizontal - 5.5) / 10.0, 0.0, 1.0);
        Vec3d toTarget = target.getEntityPos().subtract(mc.player.getEntityPos());
        return mc.player.getEntityPos().add(toTarget.x * pull, 0, toTarget.z * pull);
    }

    private void startGliding() {
        if (!hasElytraEquipped() || mc.player.isGliding()) {
            incrementJumpTimer = false;
            jumpTimer = 0;
            return;
        }

        if (!incrementJumpTimer) {
            incrementJumpTimer = true;
            jumpTimer = 0;
        }

        if (mc.player.isOnGround()) {
            mc.player.jump();
            return;
        }

        jumpTimer++;
        if (jumpTimer >= 4) {
            jumpTimer = 0;
            incrementJumpTimer = false;
            mc.player.setJumping(false);
            mc.player.setSprinting(true);
            mc.getNetworkHandler().sendPacket(new ClientCommandC2SPacket(mc.player, ClientCommandC2SPacket.Mode.START_FALL_FLYING));
        }
    }

    private void rotateForFlight() {
        if (!rotateWhileFlying.get() || target == null) return;

        Vec3d aimPoint = getFlightAimPoint();
        double yaw = yawTo(aimPoint);
        double pitch = state == State.Ascend ? effectiveClimbPitch() : pitchTo(aimPoint);
        rotateCamera(yaw, pitch);
    }

    private AttackResult attackTarget() {
        FindItemResult mace = InvUtils.findInHotbar(stack -> stack.getItem() == Items.MACE);
        if (!mace.found()) {
            debugLog("attack failed: no mace in hotbar");
            error("No mace in hotbar.");
            toggle();
            return AttackResult.Fail;
        }

        InvUtils.swap(mace.slot(), false);
        Vec3d aimPoint = getAimPoint();
        double yaw = yawTo(aimPoint);
        double pitch = pitchTo(aimPoint);

        if (mode.get() == Mode.Legit) {
            if (legitAttackTimer > 0) return AttackResult.Fail;
            if (shouldLegitMiss()) {
                legitAttackTimer = legitAttackInterval.get();
                if (debug.get()) debugLog("legit: intentional miss");
                return AttackResult.Fail;
            }

            double jitter = Math.min(legitJitter.get(), distanceToTargetBoxSq() <= effectiveAttackRange() * effectiveAttackRange() ? 0.02 : 0.05);
            if (jitter > 0) {
                yaw += ThreadLocalRandom.current().nextDouble(-jitter, jitter);
                pitch += ThreadLocalRandom.current().nextDouble(-jitter * 0.5, jitter * 0.5);
            }
        }

        if (usesRageSilent()) {
            Rotations.rotate(yaw, pitch, 100, () -> sendAttack(mace.slot()));
            return AttackResult.Attacked;
        }

        rotateCamera(yaw, pitch);

        if (mode.get() != Mode.Rage && !isCrosshairOnTarget()) {
            if (debug.get()) debugEvery("attack skipped: crosshair={} expected={} yaw={} pitch={} dist={}", crosshairName(), targetName(), format(mc.player.getYaw()), format(mc.player.getPitch()), format(Math.sqrt(distanceToTargetBoxSq())));
            return AttackResult.Fail;
        }

        return sendAttack(mace.slot());
    }

    private AttackResult sendAttack(int maceSlot) {
        if (mc.interactionManager == null || target == null || !target.isAlive()) return AttackResult.Fail;

        mc.interactionManager.attackEntity(mc.player, target);
        mc.player.swingHand(Hand.MAIN_HAND);
        if (mode.get() == Mode.Legit) legitAttackTimer = legitAttackInterval.get();
        if (debug.get()) debugLog("attack sent: target={} dist={} maceSlot={} chest={} cooldown={}", targetName(), format(Math.sqrt(distanceToTargetBoxSq())), maceSlot, chestItemName(), format(mc.player.getAttackCooldownProgress(0)));

        return AttackResult.Attacked;
    }

    private boolean isCrosshairOnTarget() {
        if (mc.crosshairTarget instanceof EntityHitResult result && result.getEntity() == target) return true;
        if (target == null) return false;

        Vec3d eye = mc.player.getEyePos();
        Vec3d look = mc.player.getRotationVector();
        Vec3d end = eye.add(look.multiply(effectiveAttackRange() + 0.25));
        return target.getBoundingBox().expand(0.10).raycast(eye, end).isPresent();
    }

    private void rotateCamera(double yaw, double pitch) {
        if (usesRageSilent()) {
            Rotations.rotate(yaw, pitch, 90);
            return;
        }

        if (usesHumanRotation()) {
            smoothRotateCamera(yaw, pitch);
            return;
        }

        float currentYaw = mc.player.getYaw();
        float currentPitch = mc.player.getPitch();
        float nextYaw = currentYaw + MathHelper.clamp(MathHelper.wrapDegrees((float) yaw - currentYaw), (float) -rotationSpeed.get().doubleValue(), (float) rotationSpeed.get().doubleValue());
        float nextPitch = currentPitch + MathHelper.clamp((float) pitch - currentPitch, (float) -rotationSpeed.get().doubleValue(), (float) rotationSpeed.get().doubleValue());

        mc.player.setYaw(nextYaw);
        mc.player.setPitch(MathHelper.clamp(nextPitch, -90, 90));
    }

    private void smoothRotateCamera(double yaw, double pitch) {
        float currentYaw = mc.player.getYaw();
        float currentPitch = mc.player.getPitch();
        double yawDelta = MathHelper.wrapDegrees((float) yaw - currentYaw);
        double pitchDelta = (float) pitch - currentPitch;
        double maxSpeed = Math.max(18.0, legitRotateSpeed.get());
        double acceleration = Math.max(4.5, legitRotateAcceleration.get());
        double pitchSpeed = Math.max(12.0, maxSpeed * 0.78);

        double yawStep = humanRotationStep(yawDelta, maxSpeed, acceleration, legitYawVelocity);
        double pitchStep = humanRotationStep(pitchDelta, pitchSpeed, acceleration * 0.82, legitPitchVelocity);

        legitYawVelocity = yawStep;
        legitPitchVelocity = pitchStep;

        float nextYaw = (float) (currentYaw + yawStep);
        float nextPitch = (float) (currentPitch + pitchStep);

        mc.player.setYaw(nextYaw);
        mc.player.setPitch(MathHelper.clamp(nextPitch, -90, 90));
    }

    private double humanRotationStep(double delta, double maxSpeed, double acceleration, double velocity) {
        double abs = Math.abs(delta);
        if (abs < 0.035) return 0;

        double stopLimited = Math.sqrt(Math.max(0.04, 2.0 * acceleration * abs));
        double response = abs > 45 ? 0.92 : abs > 16 ? 0.70 : 0.48;
        double desiredSpeed = Math.min(maxSpeed, Math.min(stopLimited, Math.max(0.18, abs * response)));
        double desired = Math.copySign(desiredSpeed, delta);
        double dampedVelocity = velocity * (abs < 2.0 ? 0.42 : 0.84);
        double step = approach(dampedVelocity, desired, acceleration);

        if (Math.signum(step) != Math.signum(delta)) step = Math.copySign(Math.min(abs, acceleration), delta);
        return Math.copySign(Math.min(abs, Math.abs(step)), delta);
    }

    private double sigmoid(double t) {
        return 1.0 / (1.0 + Math.exp(-0.5 * (t - 0.3)));
    }

    private double bezier(double start, double end, double t) {
        double inv = 1.0 - t;
        return inv * inv * start + 2.0 * inv * t + t * t * end;
    }

    private double approach(double current, double target, double maxDelta) {
        return current + MathHelper.clamp(target - current, -maxDelta, maxDelta);
    }

    private boolean usesSmoothedMovement() {
        return mode.get() == Mode.Legit;
    }

    private double movementHorizontalDelta() {
        return state == State.Ascend ? 0.32 : 0.58;
    }

    private double movementVerticalDelta() {
        return state == State.Ascend ? 0.28 : 0.48;
    }

    private boolean usesHumanRotation() {
        return mode.get() == Mode.Legit && legitSlowRotate.get();
    }

    private boolean usesRageSilent() {
        return mode.get() == Mode.Rage && rageSilent.get();
    }

    private boolean canPrepTarget() {
        double range = effectivePrepRange();
        return distanceToTargetBoxSq() <= range * range;
    }

    private double effectivePrepRange() {
        if (mode.get() == Mode.Rage) {
            double closing = estimateClosingSpeed();
            double leadTicks = Math.max(1, ragePingLeadTicks() + 1);
            double leadDistance = closing * leadTicks;
            return prepRange.get() + Math.max(0.5, closing * 0.75) + Math.min(14.0, leadDistance);
        }
        if (mode.get() == Mode.Legit) {
            double closing = estimateClosingSpeed();
            return prepRange.get() + Math.max(1.25, closing * 1.35);
        }
        return prepRange.get();
    }

    private boolean canReachTarget() {
        double range = effectiveAttackRange();
        return distanceToTargetBoxSq() <= range * range;
    }

    private boolean canKeepRageAttackWindow() {
        if (mode.get() != Mode.Rage) return canPrepTarget();
        return canPrepTarget() || canReachTarget() || willReachTargetSoon(Math.max(2, ragePingLeadTicks() + 2));
    }

    private boolean shouldHitNow() {
        if (target == null) return false;
        return canReachTarget() || willReachTargetNextTick();
    }

    private double effectiveAttackRange() {
        if (mode.get() == Mode.Rage) {
            double pingLead = Math.min(2.5, estimateClosingSpeed() * ragePingLeadTicks() * 0.25);
            return attackRange.get() + rageExtraAttackRange.get() + pingLead;
        }
        if (mode.get() == Mode.Legit) return attackRange.get() + 0.35;
        return attackRange.get();
    }

    private int effectiveAttackSpamTicks() {
        if (mode.get() == Mode.Legit) return Math.max(attackSpamTicks.get(), legitReactionMax.get() + legitAttackInterval.get() + 4);
        if (mode.get() != Mode.Rage || target == null) return attackSpamTicks.get();

        double closing = Math.max(0.75, estimateClosingSpeed());
        double distance = Math.sqrt(distanceToTargetBoxSq());
        int predictedContactTicks = (int) Math.ceil(Math.max(0, distance - effectiveAttackRange()) / closing);
        int pingReserve = ragePingLeadTicks() + 2;

        return MathHelper.clamp(Math.max(attackSpamTicks.get(), predictedContactTicks + pingReserve), attackSpamTicks.get(), 24);
    }

    private Vec3d getAimPoint() {
        Vec3d pos = switch (mode.get()) {
            case Rage -> predictedTargetPos(ragePredictionTicks(), 2.0);
            case Legit -> predictedTargetPos(1, 0.18);
        };
        return pos.add(0, target.getHeight() * 0.5, 0);
    }

    private Vec3d getFlightAimPoint() {
        if (target == null) return mc.player.getEyePos().add(mc.player.getRotationVector());
        if (mode.get() == Mode.Legit && (state == State.Ascend || state == State.ReEquipElytra)) {
            if (horizontalDistanceToTarget() <= 6.0) return forwardPoint(mc.player.getYaw(), 12);
            return legitClimbTargetPos().add(0, target.getHeight() * 0.5, 0);
        }

        Vec3d pos = mode.get() == Mode.Rage ? getMovementTargetPos() : predictedTargetPos();
        return pos.add(0, target.getHeight() * 0.5, 0);
    }

    private Vec3d forwardPoint(double yaw, double distance) {
        double radians = Math.toRadians(yaw);
        double x = mc.player.getX() - Math.sin(radians) * distance;
        double z = mc.player.getZ() + Math.cos(radians) * distance;
        return new Vec3d(x, mc.player.getEyeY(), z);
    }

    private Vec3d predictedTargetPos() {
        return predictedTargetPos(mode.get() == Mode.Rage ? ragePredictionTicks() : 0, mode.get() == Mode.Rage ? 2.0 : Double.POSITIVE_INFINITY);
    }

    private Vec3d predictedTargetPos(int ticks, double maxHorizontalLead) {
        if (target == null) return mc.player.getEntityPos();

        Vec3d lead = target.getVelocity().multiply(Math.max(0, ticks));
        double horizontal = Math.sqrt(lead.x * lead.x + lead.z * lead.z);
        if (horizontal > maxHorizontalLead) {
            double scale = maxHorizontalLead / horizontal;
            lead = new Vec3d(lead.x * scale, MathHelper.clamp(lead.y, -1.0, 1.0), lead.z * scale);
        }

        return target.getEntityPos().add(lead);
    }

    private int ragePredictionTicks() {
        return MathHelper.clamp(ragePredictTicks.get(), 0, 3);
    }

    private double yawTo(Vec3d point) {
        Vec3d diff = point.subtract(mc.player.getEyePos());
        return MathHelper.wrapDegrees(Math.toDegrees(Math.atan2(diff.z, diff.x)) - 90);
    }

    private double pitchTo(Vec3d point) {
        Vec3d diff = point.subtract(mc.player.getEyePos());
        double horizontal = Math.sqrt(diff.x * diff.x + diff.z * diff.z);
        return MathHelper.clamp(-Math.toDegrees(Math.atan2(diff.y, horizontal)), -90, 90);
    }

    private boolean willReachTargetNextTick() {
        if (mode.get() != Mode.Rage && mode.get() != Mode.Legit || target == null) return false;

        double distance = Math.sqrt(distanceToTargetBoxSq());
        double closingSpeed = estimateClosingSpeed();
        return distance - closingSpeed <= effectiveAttackRange();
    }

    private boolean willReachTargetSoon(int extraTicks) {
        if (mode.get() != Mode.Rage || target == null) return false;

        double distance = Math.sqrt(distanceToTargetBoxSq());
        double closingSpeed = estimateClosingSpeed();
        return distance - closingSpeed * Math.max(1, extraTicks + 1) <= effectivePrepRange();
    }

    private double estimateClosingSpeed() {
        Vec3d toTarget = target.getEntityPos().subtract(mc.player.getEntityPos());
        double length = toTarget.length();
        if (length <= 1.0E-5) return 0;

        Vec3d direction = toTarget.multiply(1.0 / length);
        Vec3d relativeVelocity = mc.player.getVelocity().subtract(target.getVelocity());
        double velocityClosing = relativeVelocity.dotProduct(direction);
        double controlledClosing = state == State.Dive ? effectiveHorizontalSpeed() + effectiveDiveSpeed() * 0.35 : 0;

        return Math.max(0, Math.max(velocityClosing, controlledClosing));
    }

    private boolean willHitBeforeGroundRecovery() {
        if (mode.get() != Mode.Rage || target == null) return true;

        double groundDistance = distanceToGroundCached(emergencyGroundDistance());
        if (Double.isInfinite(groundDistance)) return true;

        double fallPerTick = effectiveFallPerTick();
        if (fallPerTick <= 1.0E-5) return true;

        double closingSpeed = Math.max(estimateClosingSpeed(), 0.05);
        double distance = Math.sqrt(distanceToTargetBoxSq());
        double ticksToHit = Math.max(0, (distance - effectiveAttackRange()) / closingSpeed);
        double ticksToRecoveryLine = Math.max(0, (groundDistance - safetyGroundDistance.get()) / fallPerTick);

        return ticksToHit <= Math.max(0, ticksToRecoveryLine - ragePingLeadTicks());
    }

    private double effectiveFallPerTick() {
        double velocity = Math.abs(mc.player.getVelocity().y);
        if (state == State.Dive) velocity = Math.max(velocity, effectiveDiveSpeed());
        return Math.max(0.05, velocity);
    }

    private boolean hasReachedDiveHeight() {
        if (target == null) return false;

        double aboveTarget = mc.player.getY() - target.getY();
        if (mode.get() == Mode.Rage) {
            double requiredHeight = effectiveDiveHeight();
            double requiredGround = effectiveDiveGroundClearance();
            double aboveGround = heightAboveGround(requiredHeight + requiredGround + 8);
            return aboveTarget >= requiredHeight && aboveGround >= requiredGround;
        }

        double aboveGround = heightAboveGround(height.get() + 8);
        return aboveTarget >= height.get() && aboveGround >= Math.min(height.get(), aboveTarget);
    }

    private double effectiveDiveHeight() {
        if (mode.get() != Mode.Rage) return height.get();
        double pingHeightLead = ragePingCompensation.get() ? ragePingLeadTicks() * Math.max(1.0, effectiveAscendSpeed() + effectiveDiveSpeed() * 0.35) : 0;
        return height.get() + MathHelper.clamp(pingHeightLead, 0, 10);
    }

    private double effectiveDiveGroundClearance() {
        if (mode.get() != Mode.Rage) return Math.min(height.get(), heightAboveGround(height.get() + 8));
        double pingClearance = ragePingCompensation.get() ? ragePingLeadTicks() * Math.max(1.0, effectiveDiveSpeed() * 0.75) : 0;
        return safetyGroundDistance.get() + 4 + MathHelper.clamp(pingClearance, 0, rageMaxGroundLead.get());
    }

    private double heightAboveGround(double maxDistance) {
        double groundDistance = distanceToGroundCached(maxDistance);
        return Double.isInfinite(groundDistance) ? maxDistance : groundDistance;
    }

    private double distanceToTargetBoxSq() {
        if (target == null) return Double.POSITIVE_INFINITY;
        if (distanceCacheTick == mc.player.age) return cachedDistanceSq;

        Vec3d eye = mc.player.getEyePos();
        net.minecraft.util.math.Box box = target.getBoundingBox().expand(0.1);
        double x = MathHelper.clamp(eye.x, box.minX, box.maxX);
        double y = MathHelper.clamp(eye.y, box.minY, box.maxY);
        double z = MathHelper.clamp(eye.z, box.minZ, box.maxZ);

        double dx = eye.x - x;
        double dy = eye.y - y;
        double dz = eye.z - z;
        cachedDistanceSq = dx * dx + dy * dy + dz * dz;
        distanceCacheTick = mc.player.age;
        return cachedDistanceSq;
    }

    private boolean shouldSaveWithElytra() {
        if (safetyGroundDistance.get() <= 0) return false;
        if (state == State.Ascend || state == State.Acquire) return false;
        if (mode.get() == Mode.Rage && (state == State.AttackPrep || state == State.AttackSpam) && canKeepRageAttackWindow() && willHitBeforeGroundRecovery()) return false;
        if (hasElytraEquipped()) return false;
        if (mc.player.isOnGround()) return true;

        return distanceToGroundCached(effectiveSafetyGroundDistance()) <= effectiveSafetyGroundDistance();
    }

    private boolean shouldAbortDiveForGround() {
        if (safetyGroundDistance.get() <= 0) return false;
        if (state != State.Dive || shouldHitNow()) return false;
        if (mode.get() == Mode.Rage && canPrepTarget() && willHitBeforeGroundRecovery()) return false;
        return distanceToGroundCached(emergencyGroundDistance()) <= emergencyGroundDistance();
    }

    private boolean shouldHoldChestplateForHit() {
        if (target == null) return false;
        if (state != State.AttackPrep && state != State.AttackSpam) return false;
        return canPrepTarget();
    }

    private boolean tickLegitReaction() {
        if (mode.get() != Mode.Legit) return true;
        if (state == State.AttackPrep || state == State.AttackSpam) {
            legitReactionTimer = 0;
            return true;
        }

        if (legitReactionTimer > 0) {
            legitReactionTimer--;
            if (debug.get()) debugEvery("legit reaction: {}", legitReactionTimer);
            return false;
        }

        return true;
    }

    private void resetLegitReaction() {
        if (mode.get() != Mode.Legit) {
            legitReactionTimer = 0;
            legitAttackTimer = 0;
            legitYawVelocity = 0;
            legitPitchVelocity = 0;
            return;
        }

        int min = Math.min(legitReactionMin.get(), legitReactionMax.get());
        int max = Math.max(legitReactionMin.get(), legitReactionMax.get());
        legitReactionTimer = max <= min ? min : ThreadLocalRandom.current().nextInt(min, max + 1);
        legitAttackTimer = 0;
        legitYawVelocity = 0;
        legitPitchVelocity = 0;
    }

    private boolean shouldLegitMiss() {
        return mode.get() == Mode.Legit && legitMissChance.get() > 0 && ThreadLocalRandom.current().nextInt(100) < Math.min(legitMissChance.get(), 2);
    }

    private boolean handleEmergencyGroundRecovery() {
        if (!isEmergencyGroundDanger()) return false;

        if (debug.get()) debugLog("emergency recovery: groundDistance={} velY={} state={} chest={}", format(distanceToGroundCached(emergencyGroundDistance())), format(mc.player.getVelocity().y), state, chestItemName());
        attackSpamTimer = 0;
        attackPrepTimer = 0;
        elytraSwapTimer = 0;
        state = State.Ascend;

        if (!equipElytraOrStop()) return true;

        startGliding();
        if (target != null) rotateCamera(Rotations.getYaw(target), climbPitch.get());
        usedRocket = false;
        rocketTimer = 0;
        useRocketOnce();
        return true;
    }

    private boolean isEmergencyGroundDanger() {
        if (safetyGroundDistance.get() <= 0 || mc.player.isOnGround()) return false;
        if (mode.get() == Mode.Rage && (state == State.AttackPrep || state == State.AttackSpam) && canKeepRageAttackWindow() && willHitBeforeGroundRecovery()) return false;
        double groundDistance = distanceToGroundCached(emergencyGroundDistance());
        if (groundDistance > emergencyGroundDistance()) return false;
        return !hasElytraEquipped() || !mc.player.isGliding() || mc.player.getVelocity().y < 0.25;
    }

    private double emergencyGroundDistance() {
        if (mode.get() == Mode.Rage) return safetyGroundDistance.get() + 4 + ragePingGroundLeadDistance();
        return safetyGroundDistance.get();
    }

    private double effectiveSafetyGroundDistance() {
        if (mode.get() == Mode.Rage) return safetyGroundDistance.get() + ragePingGroundLeadDistance();
        return safetyGroundDistance.get();
    }

    private double ragePingGroundLeadDistance() {
        if (!ragePingCompensation.get() || mode.get() != Mode.Rage) return 0;
        return MathHelper.clamp(effectiveFallPerTick() * Math.max(0, ragePingLeadTicks()), 0, rageMaxGroundLead.get());
    }

    private int ragePingLeadTicks() {
        if (!ragePingCompensation.get() || mode.get() != Mode.Rage) return 0;
        return MathHelper.clamp((int) Math.ceil(getPingTicks() * ragePingFactor.get()), 0, rageMaxPingLeadTicks.get());
    }

    private int getPingTicks() {
        int latency = 0;
        if (mc.getNetworkHandler() != null && mc.player != null) {
            var entry = mc.getNetworkHandler().getPlayerListEntry(mc.player.getUuid());
            if (entry != null) latency = entry.getLatency();
        }

        return Math.max(0, (int) Math.ceil(latency / 50.0));
    }

    private double distanceToGroundCached(double maxDistance) {
        if (groundCacheTick == mc.player.age && maxDistance <= cachedGroundMaxDistance) return cachedGroundDistance;

        cachedGroundDistance = distanceToGround(maxDistance);
        cachedGroundMaxDistance = maxDistance;
        groundCacheTick = mc.player.age;
        return cachedGroundDistance;
    }

    private double distanceToGround(double maxDistance) {
        int max = (int) Math.ceil(maxDistance);
        int x = MathHelper.floor(mc.player.getX());
        int z = MathHelper.floor(mc.player.getZ());

        for (int i = 0; i <= max; i++) {
            int y = MathHelper.floor(mc.player.getY() - i);
            groundCheckPos.set(x, y, z);
            if (!mc.world.getBlockState(groundCheckPos).getCollisionShape(mc.world, groundCheckPos).isEmpty()) {
                return mc.player.getY() - (groundCheckPos.getY() + 1);
            }
        }

        return Double.POSITIVE_INFINITY;
    }

    private void useRocketOnce() {
        if (!useRockets.get() || rocketTimer > 0 || !mc.player.isGliding()) return;
        if (usedRocket) return;

        FindItemResult rocket = InvUtils.findInHotbar(Items.FIREWORK_ROCKET);
        if (!rocket.found()) {
            debugEvery("rocket skipped: no firework in hotbar");
            return;
        }

        double yaw = target == null ? mc.player.getYaw() : Rotations.getYaw(target);
        double pitch = target == null ? mc.player.getPitch() : state == State.Ascend ? effectiveClimbPitch() : pitchTo(getAimPoint());
        usedRocket = true;
        rocketTimer = mode.get() == Mode.Rage ? rageRocketDelay.get() : rocketDelay.get();
        if (usesRageSilent()) Rotations.rotate(yaw, pitch, 95, () -> useRocket(rocket));
        else {
            rotateCamera(yaw, pitch);
            useRocket(rocket);
        }
        debugLog("rocket used: slot={} timer={}", rocket.slot(), rocketTimer);
    }

    private double effectiveAscendSpeed() {
        if (mode.get() == Mode.Rage) return Math.max(ascendSpeed.get(), 0.9);
        if (mode.get() == Mode.Legit) return MathHelper.clamp(ascendSpeed.get(), 0.65, 1.05);
        return ascendSpeed.get();
    }

    private double effectiveClimbPitch() {
        if (mode.get() == Mode.Legit) return MathHelper.clamp(climbPitch.get(), -36, -18);
        if (mode.get() != Mode.Rage || target == null) return climbPitch.get();

        double horizontal = horizontalDistanceToTarget();
        if (horizontal <= 6) return Math.min(climbPitch.get(), -70);
        if (horizontal <= 10) return Math.min(climbPitch.get(), -55);
        return climbPitch.get();
    }

    private double horizontalDistanceToTarget() {
        if (target == null) return 0;
        double x = target.getX() - mc.player.getX();
        double z = target.getZ() - mc.player.getZ();
        return Math.sqrt(x * x + z * z);
    }

    private double effectiveEmergencyAscendSpeed() {
        if (mode.get() == Mode.Rage) return Math.max(ascendSpeed.get(), 1.25);
        if (mode.get() == Mode.Legit) return Math.max(ascendSpeed.get(), 0.95);
        return ascendSpeed.get();
    }

    private double effectiveAscendHorizontalSpeed() {
        if (mode.get() == Mode.Rage) {
            double horizontal = horizontalDistanceToTarget();
            if (horizontal <= 4) return 0;
            if (horizontal <= 8) return Math.min(Math.max(ascendHorizontalSpeed.get(), 0.35), 0.55);
            return Math.max(ascendHorizontalSpeed.get(), 0.75);
        }
        if (mode.get() == Mode.Legit) {
            double horizontal = horizontalDistanceToTarget();
            if (horizontal <= 5.5) return 0;
            if (horizontal <= 10) return MathHelper.clamp(ascendHorizontalSpeed.get(), 0.34, 0.70);
            return MathHelper.clamp(ascendHorizontalSpeed.get(), 0.56, 0.95);
        }
        return ascendHorizontalSpeed.get();
    }

    private double effectiveHorizontalSpeed() {
        if (mode.get() == Mode.Rage) return Math.max(horizontalSpeed.get(), 1.65);
        if (mode.get() == Mode.Legit) return MathHelper.clamp(horizontalSpeed.get(), 1.05, 1.80);
        return horizontalSpeed.get();
    }

    private double effectiveDiveSpeed() {
        if (mode.get() == Mode.Rage) return Math.max(diveSpeed.get(), 2.25);
        if (mode.get() == Mode.Legit) return MathHelper.clamp(diveSpeed.get(), 1.30, 2.10);
        return diveSpeed.get();
    }

    private void useRocket(FindItemResult rocket) {
        if (rocket.isOffhand()) {
            mc.interactionManager.interactItem(mc.player, Hand.OFF_HAND);
            mc.player.swingHand(Hand.OFF_HAND);
        } else {
            InvUtils.swap(rocket.slot(), true);
            mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
            mc.player.swingHand(Hand.MAIN_HAND);
            InvUtils.swapBack();
        }
    }

    private boolean equipElytra() {
        if (hasElytraEquipped()) {
            clearArmorSync(PendingArmor.Elytra);
            missingElytraTimer = 0;
            return true;
        }

        if (isWaitingForArmor(PendingArmor.Elytra)) return false;

        int slot = findInventorySlot(this::isElytra);
        if (slot == -1) return false;

        missingElytraTimer = 0;
        equipArmor(slot, PendingArmor.Elytra);
        if (hasElytraEquipped()) {
            clearArmorSync(PendingArmor.Elytra);
            return true;
        }
        return false;
    }

    private boolean equipElytraOrStop() {
        if (equipElytra()) return true;
        if (isWaitingForArmor(PendingArmor.Elytra)) return false;

        if (missingElytraTimer <= 0) {
            missingElytraTimer = getArmorSyncTicks() + 6;
            if (debug.get()) debugLog("elytra missing after swap; waiting {} ticks before stop. chest={}", missingElytraTimer, chestItemName());
            return false;
        }

        if (missingElytraTimer > 1) return false;

        error("No elytra.");
        toggle();
        return false;
    }

    private boolean equipChestplate() {
        if (hasChestplateEquipped()) {
            clearArmorSync(PendingArmor.Chestplate);
            return true;
        }

        if (isWaitingForArmor(PendingArmor.Chestplate)) return false;

        int slot = findChestplateSlot();
        if (slot == -1) return false;

        equipArmor(slot, PendingArmor.Chestplate);
        if (hasChestplateEquipped()) {
            clearArmorSync(PendingArmor.Chestplate);
            return true;
        }
        return false;
    }

    private void equipArmor(int slot, PendingArmor pending) {
        InvUtils.move().from(slot).toArmor(2);
        if (closeInventory.get()) mc.getNetworkHandler().sendPacket(new CloseHandledScreenC2SPacket(0));
        pendingArmor = pending;
        armorSyncTimer = getArmorSyncTicks();
        if (debug.get()) debugLog("armor swap requested: fromSlot={} pending={} waitTicks={} clientChest={}", slot, pending, armorSyncTimer, chestItemName());
    }

    private void tickArmorSync() {
        if (pendingArmor == PendingArmor.None) return;

        if (armorSyncTimer > 0) {
            armorSyncTimer--;
            return;
        }

        boolean confirmed = switch (pendingArmor) {
            case Elytra -> hasElytraEquipped();
            case Chestplate -> hasChestplateEquipped();
            case None -> true;
        };

        if (debug.get()) debugLog("armor sync {}: pending={} chest={}", confirmed ? "confirmed" : "timed out", pendingArmor, chestItemName());
        pendingArmor = PendingArmor.None;
    }

    private boolean isWaitingForArmor(PendingArmor armor) {
        return pendingArmor == armor;
    }

    private void clearArmorSync(PendingArmor armor) {
        if (pendingArmor == armor) {
            pendingArmor = PendingArmor.None;
            armorSyncTimer = 0;
        }
    }

    private int getArmorSyncTicks() {
        if (mode.get() == Mode.Rage) return Math.max(2, Math.min(8, getPingTicks() + Math.min(2, armorSyncExtraTicks.get())));
        return Math.max(2, Math.min(20, getPingTicks() + armorSyncExtraTicks.get()));
    }

    private int findChestplateSlot() {
        int bestSlot = -1;
        int fallbackSlot = -1;

        for (int i = 0; i < mc.player.getInventory().getMainStacks().size(); i++) {
            Item item = mc.player.getInventory().getMainStacks().get(i).getItem();
            if (fallbackSlot == -1 && isChestplate(item)) fallbackSlot = i;

            switch (chestplate.get()) {
                case Any -> {
                    if (isChestplate(item)) return i;
                }
                case Diamond -> {
                    if (item == Items.DIAMOND_CHESTPLATE) return i;
                }
                case Netherite -> {
                    if (item == Items.NETHERITE_CHESTPLATE) return i;
                }
                case PreferDiamond -> {
                    if (item == Items.DIAMOND_CHESTPLATE) return i;
                    if (item == Items.NETHERITE_CHESTPLATE) bestSlot = i;
                }
                case PreferNetherite -> {
                    if (item == Items.NETHERITE_CHESTPLATE) return i;
                    if (item == Items.DIAMOND_CHESTPLATE) bestSlot = i;
                }
            }
        }

        return bestSlot != -1 ? bestSlot : fallbackSlot;
    }

    private int findInventorySlot(java.util.function.Predicate<ItemStack> predicate) {
        for (int i = 0; i < mc.player.getInventory().getMainStacks().size(); i++) {
            if (predicate.test(mc.player.getInventory().getMainStacks().get(i))) return i;
        }

        return -1;
    }

    private boolean hasElytraEquipped() {
        return isElytra(mc.player.getEquippedStack(EquipmentSlot.CHEST));
    }

    private boolean hasChestplateEquipped() {
        return isChestplate(mc.player.getEquippedStack(EquipmentSlot.CHEST).getItem());
    }

    private boolean isElytra(ItemStack stack) {
        return stack.getItem() == Items.ELYTRA || stack.contains(DataComponentTypes.GLIDER);
    }

    private boolean isChestplate(Item item) {
        return item == Items.LEATHER_CHESTPLATE
            || item == Items.CHAINMAIL_CHESTPLATE
            || item == Items.IRON_CHESTPLATE
            || item == Items.GOLDEN_CHESTPLATE
            || item == Items.DIAMOND_CHESTPLATE
            || item == Items.NETHERITE_CHESTPLATE;
    }

    private boolean isBadTarget(LivingEntity entity) {
        return !isValidTarget(entity);
    }

    private LivingEntity getTarget() {
        if (targetMode.get() == TargetMode.Crosshair) {
            if (mc.crosshairTarget instanceof EntityHitResult result && result.getEntity() instanceof LivingEntity living && isValidTarget(living)) return living;
            return null;
        }

        LivingEntity best = null;

        for (Entity entity : mc.world.getEntities()) {
            if (!(entity instanceof LivingEntity living) || !isValidTarget(living)) continue;
            if (best == null || priority.get().compare(living, best) < 0) best = living;
        }

        return best;
    }

    private boolean isValidTarget(Entity entity) {
        if (entity == null || entity == mc.player || entity == mc.getCameraEntity()) return false;
        if (!entity.isAlive() || !EntityUtils.isAttackable(entity.getType())) return false;
        if (!entities.get().contains(entity.getType())) return false;
        if (ignoreNamed.get() && entity.hasCustomName()) return false;
        if (!(entity instanceof LivingEntity living) || living.isDead() || living.getHealth() <= 0) return false;

        if (entity instanceof PlayerEntity player) {
            GameMode gameMode = EntityUtils.getGameMode(player);
            if (ignoreCreative.get() && (gameMode == GameMode.CREATIVE || gameMode == GameMode.SPECTATOR)) return false;
            if (ignoreFriends.get() && !Friends.get().shouldAttack(player)) return false;
            if (player instanceof FakePlayerEntity fakePlayer && fakePlayer.noHit) return false;
        }

        double x = entity.getX() - mc.player.getX();
        double z = entity.getZ() - mc.player.getZ();
        return x * x + z * z <= targetRange.get() * targetRange.get();
    }

    @Override
    public String getInfoString() {
        return target == null ? null : target.getName().getString();
    }

    private void tickDebugStatus() {
        if (!debug.get()) return;
        if (debugTimer > 0) {
            debugTimer--;
            return;
        }

        debugTimer = debugInterval.get();
        MeteorClient.LOG.info("[MaceDive] status state={} target={} dist={} crosshair={} chest={} pending={} armorWait={} main={} gliding={} onGround={} velY={} ground={} rocketTimer={} spamTimer={} aimSettle={} pingLead={}",
            state,
            targetName(),
            target == null ? "n/a" : format(Math.sqrt(distanceToTargetBoxSq())),
            crosshairName(),
            chestItemName(),
            pendingArmor,
            armorSyncTimer,
            mc.player.getMainHandStack().getItem().toString(),
            mc.player.isGliding(),
            mc.player.isOnGround(),
            format(mc.player.getVelocity().y),
            format(distanceToGroundCached(emergencyGroundDistance())),
            rocketTimer,
            attackSpamTimer,
            aimSettleTimer,
            ragePingLeadTicks()
        );
    }

    private void debugEvery(String message, Object... args) {
        if (!debug.get() || debugTimer > 0) return;
        debugTimer = debugInterval.get();
        debugLog(message, args);
    }

    private void debugLog(String message, Object... args) {
        if (!debug.get()) return;
        MeteorClient.LOG.info("[MaceDive] " + message, args);
    }

    private String targetName() {
        return target == null ? "null" : target.getName().getString();
    }

    private String crosshairName() {
        if (mc.crosshairTarget instanceof EntityHitResult result) {
            Entity entity = result.getEntity();
            return entity.getType().toString() + ":" + entity.getName().getString();
        }

        return mc.crosshairTarget == null ? "null" : mc.crosshairTarget.getType().toString();
    }

    private String chestItemName() {
        return mc.player == null ? "n/a" : mc.player.getEquippedStack(EquipmentSlot.CHEST).getItem().toString();
    }

    private String format(double value) {
        return String.format(java.util.Locale.ROOT, "%.2f", value);
    }

    private enum State {
        Acquire,
        Ascend,
        Dive,
        AttackPrep,
        AttackSpam,
        ReEquipElytra
    }

    private enum AttackResult {
        Attacked,
        Fail
    }

    private enum PendingArmor {
        None,
        Elytra,
        Chestplate
    }

    public enum Mode {
        Rage,
        Legit
    }

    public enum TargetMode {
        Nearest,
        Crosshair
    }

    public enum Chestplate {
        Any,
        Diamond,
        Netherite,
        PreferDiamond,
        PreferNetherite
    }

}

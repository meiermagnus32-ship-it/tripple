package com.crystalcombo;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

public class CrystalCombo implements ClientModInitializer {
    private enum Step { IDLE, HIT, OBBY1, CRYSTAL1, BREAK1, AIRHIT, OBBY2, CRYSTAL2, BREAK2 }

    private static Step step = Step.IDLE;
    private static PlayerEntity target;
    private static BlockPos obby;
    private static int ticks, crystalsLeft, startSlot;

    @Override
    public void onInitializeClient() {
        KeyBinding key = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.crystalcombo.combo", InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_O, KeyBinding.Category.MISC));

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (key.wasPressed()) start(mc);
            tick(mc);
        });
    }

    private static void start(MinecraftClient mc) {
        if (step != Step.IDLE || mc.player == null) return;
        if (!(mc.targetedEntity instanceof PlayerEntity p)) return;
        target = p;
        startSlot = mc.player.getInventory().getSelectedSlot();
        next(Step.HIT);
    }

    private static void tick(MinecraftClient mc) {
        if (step == Step.IDLE) return;
        if (mc.player == null || mc.world == null || mc.currentScreen != null
                || target.isRemoved() || !target.isAlive() || ++ticks > 30) {
            stop(mc);
            return;
        }

        switch (step) {
            case HIT -> {
                attack(mc, target);
                next(Step.OBBY1);
            }
            case OBBY1 -> {
                obby = findSpot(mc, target.getBlockPos());
                if (obby != null && placeObby(mc, obby)) next(Step.CRYSTAL1);
            }
            case CRYSTAL1 -> {
                if (placeCrystal(mc, obby)) next(Step.BREAK1);
            }
            case BREAK1 -> {
                if (breakCrystal(mc, obby)) next(Step.AIRHIT);
            }
            case AIRHIT -> {
                // warten, bis er in der Luft und in Reichweite ist
                if (!target.isOnGround() && ticks >= 8 && mc.player.distanceTo(target) <= 3.0f) {
                    attack(mc, target);
                    next(Step.OBBY2);
                }
            }
            case OBBY2 -> {
                BlockPos landing = findLanding(mc);
                if (landing == null) return;
                obby = findSpot(mc, landing);
                if (obby != null && placeObby(mc, obby)) {
                    crystalsLeft = 2;
                    next(Step.CRYSTAL2);
                }
            }
            case CRYSTAL2 -> {
                if (placeCrystal(mc, obby)) next(Step.BREAK2);
            }
            case BREAK2 -> {
                if (breakCrystal(mc, obby)) {
                    if (--crystalsLeft > 0) next(Step.CRYSTAL2);
                    else stop(mc);
                }
            }
            default -> stop(mc);
        }
    }

    private static void next(Step s) {
        step = s;
        ticks = 0;
    }

    private static void stop(MinecraftClient mc) {
        if (mc.player != null) mc.player.getInventory().setSelectedSlot(startSlot);
        step = Step.IDLE;
        target = null;
    }

    private static void attack(MinecraftClient mc, Entity e) {
        select(mc, Items.NETHERITE_SWORD); // ohne Netherite-Schwert: aktueller Slot
        mc.interactionManager.attackEntity(mc.player, e);
        mc.player.swingHand(Hand.MAIN_HAND);
    }

    private static boolean select(MinecraftClient mc, Item item) {
        for (int i = 0; i < 9; i++) {
            if (mc.player.getInventory().getStack(i).isOf(item)) {
                mc.player.getInventory().setSelectedSlot(i);
                return true;
            }
        }
        return false;
    }

    /** Freier Platz neben "center", am nächsten an dir. */
    private static BlockPos findSpot(MinecraftClient mc, BlockPos center) {
        BlockPos best = null;
        double bestDist = 4.5 * 4.5;
        for (Direction d : Direction.Type.HORIZONTAL) {
            BlockPos pos = center.offset(d);
            if (!mc.world.getBlockState(pos).isReplaceable()) continue;
            if (mc.world.getBlockState(pos.down()).isReplaceable()) continue;
            if (!mc.world.isAir(pos.up())) continue;
            if (!mc.world.getOtherEntities(null, new Box(pos)).isEmpty()) continue;
            double dist = mc.player.getEyePos().squaredDistanceTo(Vec3d.ofCenter(pos));
            if (dist < bestDist) {
                best = pos;
                bestDist = dist;
            }
        }
        return best;
    }

    /** Erster fester Block unter dem fallenden Gegner. */
    private static BlockPos findLanding(MinecraftClient mc) {
        if (target.getVelocity().y > 0) return null; // steigt noch
        BlockPos pos = target.getBlockPos();
        for (int i = 0; i < 6; i++) {
            if (!mc.world.getBlockState(pos.down()).isReplaceable()) return pos;
            pos = pos.down();
        }
        return null;
    }

    private static boolean placeObby(MinecraftClient mc, BlockPos pos) {
        if (!select(mc, Items.OBSIDIAN)) return false;
        use(mc, pos.down());
        return true;
    }

    private static boolean placeCrystal(MinecraftClient mc, BlockPos base) {
        if (!mc.world.getBlockState(base).isOf(Blocks.OBSIDIAN)) return false;
        if (!select(mc, Items.END_CRYSTAL)) return false;
        use(mc, base);
        return true;
    }

    /** Rechtsklick auf die Oberseite eines Blocks. */
    private static void use(MinecraftClient mc, BlockPos pos) {
        Vec3d hit = Vec3d.ofCenter(pos).add(0, 0.5, 0);
        mc.interactionManager.interactBlock(mc.player, Hand.MAIN_HAND,
                new BlockHitResult(hit, Direction.UP, pos, false));
        mc.player.swingHand(Hand.MAIN_HAND);
    }

    private static boolean breakCrystal(MinecraftClient mc, BlockPos base) {
        var crystals = mc.world.getEntitiesByClass(
                EndCrystalEntity.class, new Box(base.up()), c -> true);
        if (crystals.isEmpty()) return false; // Server hat ihn noch nicht gespawnt
        attack(mc, crystals.get(0));
        return true;
    }
}

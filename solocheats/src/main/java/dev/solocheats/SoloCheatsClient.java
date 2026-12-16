package dev.solocheats;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.GameOptions;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;

import java.util.UUID;
import java.util.function.Consumer;

/**
 * Singleplayer-only cheats. Every command refuses to run unless you are alone
 * in an integrated-server world, so it can never touch a multiplayer server.
 */
public class SoloCheatsClient implements ClientModInitializer {
    private static boolean fly = false;
    private static float flySpeed = 1.0f;
    private static boolean god = false;

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(SoloCheatsClient::tickFly);
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> register(dispatcher));
    }

    private static void register(CommandDispatcher<FabricClientCommandSource> d) {
        d.register(ClientCommandManager.literal("cc")
            .executes(ctx -> help(ctx.getSource()))
            .then(ClientCommandManager.literal("fly")
                .executes(ctx -> toggleFly(ctx.getSource(), flySpeed))
                .then(ClientCommandManager.argument("speed", FloatArgumentType.floatArg(0.1f, 10f))
                    .executes(ctx -> toggleFly(ctx.getSource(), FloatArgumentType.getFloat(ctx, "speed")))))
            .then(ClientCommandManager.literal("god")
                .executes(ctx -> toggleGod(ctx.getSource())))
            .then(ClientCommandManager.literal("heal")
                .executes(ctx -> heal(ctx.getSource())))
            .then(ClientCommandManager.literal("nightvision")
                .executes(ctx -> toggleEffect(ctx.getSource(), StatusEffects.NIGHT_VISION, 0, "Night vision")))
            .then(ClientCommandManager.literal("breathing")
                .executes(ctx -> toggleEffect(ctx.getSource(), StatusEffects.WATER_BREATHING, 0, "Water breathing")))
            .then(ClientCommandManager.literal("fireproof")
                .executes(ctx -> toggleEffect(ctx.getSource(), StatusEffects.FIRE_RESISTANCE, 0, "Fire resistance")))
            .then(ClientCommandManager.literal("speed")
                .then(ClientCommandManager.argument("level", IntegerArgumentType.integer(0, 10))
                    .executes(ctx -> levelEffect(ctx.getSource(), StatusEffects.SPEED,
                        IntegerArgumentType.getInteger(ctx, "level"), "Speed"))))
            .then(ClientCommandManager.literal("jump")
                .then(ClientCommandManager.argument("level", IntegerArgumentType.integer(0, 10))
                    .executes(ctx -> levelEffect(ctx.getSource(), StatusEffects.JUMP_BOOST,
                        IntegerArgumentType.getInteger(ctx, "level"), "Jump boost"))))
            .then(ClientCommandManager.literal("haste")
                .then(ClientCommandManager.argument("level", IntegerArgumentType.integer(0, 10))
                    .executes(ctx -> levelEffect(ctx.getSource(), StatusEffects.HASTE,
                        IntegerArgumentType.getInteger(ctx, "level"), "Haste")))));
    }

    private static int help(FabricClientCommandSource src) {
        src.sendFeedback(Text.literal(
            "/cc fly [speed] | god | heal | nightvision | breathing | fireproof | speed <0-10> | jump <0-10> | haste <0-10>"));
        return 1;
    }

    /** True only in a singleplayer world with nobody else connected (e.g. no LAN guests). */
    private static boolean isSolo(MinecraftClient mc) {
        IntegratedServer s = mc.getServer();
        return mc.player != null && mc.isInSingleplayer() && s != null && s.getCurrentPlayerCount() <= 1;
    }

    private static void runOnServer(FabricClientCommandSource src, Consumer<ServerPlayerEntity> action) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (!isSolo(mc)) {
            src.sendError(Text.literal("Singleplayer only."));
            return;
        }
        IntegratedServer server = mc.getServer();
        UUID id = mc.player.getUuid();
        server.execute(() -> {
            ServerPlayerEntity p = server.getPlayerManager().getPlayer(id);
            if (p != null) action.accept(p);
        });
    }

    private static int toggleFly(FabricClientCommandSource src, float speed) {
        if (!isSolo(MinecraftClient.getInstance())) {
            src.sendError(Text.literal("Singleplayer only."));
            return 0;
        }
        flySpeed = speed;
        fly = !fly;
        src.sendFeedback(Text.literal("Fly " + (fly ? "ON" : "OFF") + " (speed " + flySpeed + ")"));
        return 1;
    }

    private static int toggleGod(FabricClientCommandSource src) {
        boolean next = !god;
        runOnServer(src, p -> p.setInvulnerable(next));
        if (isSolo(MinecraftClient.getInstance())) {
            god = next;
            src.sendFeedback(Text.literal("God mode " + (god ? "ON" : "OFF")));
        }
        return 1;
    }

    private static int heal(FabricClientCommandSource src) {
        runOnServer(src, p -> {
            p.setHealth(p.getMaxHealth());
            p.getHungerManager().setFoodLevel(20);
            p.getHungerManager().setSaturationLevel(20f);
            p.extinguish();
        });
        src.sendFeedback(Text.literal("Healed and fed."));
        return 1;
    }

    private static int toggleEffect(FabricClientCommandSource src, RegistryEntry<StatusEffect> effect, int amp, String name) {
        MinecraftClient mc = MinecraftClient.getInstance();
        boolean on = mc.player != null && mc.player.hasStatusEffect(effect);
        runOnServer(src, p -> {
            if (on) {
                p.removeStatusEffect(effect);
            } else {
                p.addStatusEffect(new StatusEffectInstance(effect, StatusEffectInstance.INFINITE, amp, false, false, false));
            }
        });
        src.sendFeedback(Text.literal(name + (on ? " OFF" : " ON")));
        return 1;
    }

    private static int levelEffect(FabricClientCommandSource src, RegistryEntry<StatusEffect> effect, int level, String name) {
        runOnServer(src, p -> {
            p.removeStatusEffect(effect);
            if (level > 0) {
                p.addStatusEffect(new StatusEffectInstance(effect, StatusEffectInstance.INFINITE, level - 1, false, false, false));
            }
        });
        src.sendFeedback(Text.literal(name + (level > 0 ? " level " + level : " OFF")));
        return 1;
    }

    /** Velocity-based flight: WASD to move, Space up, Shift down, Ctrl to double speed. */
    private static void tickFly(MinecraftClient mc) {
        if (!fly) return;
        if (!isSolo(mc)) {
            fly = false;
            return;
        }
        if (mc.currentScreen != null) return;

        ClientPlayerEntity p = mc.player;
        GameOptions o = mc.options;

        double fwd = (o.forwardKey.isPressed() ? 1 : 0) - (o.backKey.isPressed() ? 1 : 0);
        double strafe = (o.leftKey.isPressed() ? 1 : 0) - (o.rightKey.isPressed() ? 1 : 0);
        double up = (o.jumpKey.isPressed() ? 1 : 0) - (o.sneakKey.isPressed() ? 1 : 0);

        double yaw = Math.toRadians(p.getYaw());
        double dx = strafe * Math.cos(yaw) - fwd * Math.sin(yaw);
        double dz = fwd * Math.cos(yaw) + strafe * Math.sin(yaw);
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len > 1e-6) {
            dx /= len;
            dz /= len;
        }

        double speed = flySpeed * (o.sprintKey.isPressed() ? 2.0 : 1.0);
        p.setVelocity(dx * speed, up * speed, dz * speed);
    }
}

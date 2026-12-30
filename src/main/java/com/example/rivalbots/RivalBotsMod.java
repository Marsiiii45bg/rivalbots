package com.example.rivalbots;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Identifier;
import net.minecraft.world.Heightmap;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class RivalBotsMod implements ModInitializer {
    public static final String MOD_ID = "rivalbots";

    public static final EntityType<RivalBotEntity> RIVAL_BOT = Registry.register(
        Registries.ENTITY_TYPE,
        new Identifier(MOD_ID, "rival_bot"),
        FabricEntityTypeBuilder.create(SpawnGroup.CREATURE, RivalBotEntity::new)
            .dimensions(EntityDimensions.fixed(0.6f, 1.8f))
            .build()
    );

    private static final List<String> NAME_POOL = List.of(
        "Danya_K", "Kira_Play", "Misha_99", "LeraSky", "Artem_GG",
        "Roma_X", "Nika_Moon", "Egor_Craft", "Sanya_Fox", "Vanya_17",
        "Denis_Run", "Timur_B"
    );

    private static final List<String> chosenNames = new ArrayList<>();
    private static final Set<Integer> offlineTiers = new HashSet<>();

    @Override
    public void onInitialize() {
        FabricDefaultAttributeRegistry.register(RIVAL_BOT, PathAwareEntity.createMobAttributes()
            .add(EntityAttributes.GENERIC_MAX_HEALTH, 20.0)
            .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.30)
            .add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 2.0)
            .add(EntityAttributes.GENERIC_FOLLOW_RANGE, 48.0)
        );

        AttackEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
            if (!world.isClient) {
                boolean isCrit = player.fallDistance > 0.0f && !player.isOnGround() && !player.isClimbing();
                PlayerPvpTracker.onPlayerAttack(player, isCrit);
            }
            return ActionResult.PASS;
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            PlayerAutopilot.tick(server);
            if (server.getTicks() % 300 != 60) return;

            ServerWorld overworld = server.getOverworld();
            if (overworld.getPlayers().isEmpty()) return;
            ensureNames();

            Set<Integer> aliveTiers = new HashSet<>();
            for (var entity : overworld.iterateEntities()) {
                if (entity instanceof RivalBotEntity bot && bot.isAlive()) {
                    aliveTiers.add(bot.getBotTier());
                }
            }

            for (int tier = 1; 6 >= tier; tier++) {
                if (!aliveTiers.contains(tier) && !offlineTiers.contains(tier)) {
                    spawnBotForTier(overworld, tier);
                }
            }
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
            dispatcher.register(CommandManager.literal("bot")
                .then(CommandManager.literal("info").executes(ctx -> {
                    ensureNames();
                    ServerWorld world = ctx.getSource().getServer().getOverworld();
                    ctx.getSource().sendFeedback(() -> Text.literal("§e=== Игроки и боты ==="), false);
                    for (ServerPlayerEntity p : ctx.getSource().getServer().getPlayerManager().getPlayerList()) {
                        String info = String.format("§b[ПК] %s §f| Режим: §e%s §f| Коорд: %d %d %d",
                            p.getName().getString(), PlayerAutopilot.getMode(p.getUuid()), (int) p.getX(), (int) p.getY(), (int) p.getZ());
                        ctx.getSource().sendFeedback(() -> Text.literal(info), false);
                    }
                    for (int tier = 1; 6 >= tier; tier++) {
                        String name = chosenNames.get(tier - 1);
                        RivalBotEntity found = findBotByName(world, name);
                        if (offlineTiers.contains(tier)) {
                            ctx.getSource().sendFeedback(() -> Text.literal("§7[Бот] " + name + " — ОФФЛАЙН"), false);
                        } else if (found != null) {
                            String info = String.format("§a[Бот] %s §f| Режим: §b%s §f| Этап: §e%d/6 §f| Коорд: %d %d %d",
                                name, found.getAiMode(), found.getGearStage(), (int) found.getX(), (int) found.getY(), (int) found.getZ());
                            ctx.getSource().sendFeedback(() -> Text.literal(info), false);
                        }
                    }
                    return 1;
                }))
                .then(CommandManager.literal("come")
                    .then(CommandManager.argument("name", StringArgumentType.word()).executes(ctx -> {
                        String name = StringArgumentType.getString(ctx, "name");
                        ServerPlayerEntity sender = ctx.getSource().getPlayer();
                        if (sender == null) return 0;

                        ServerPlayerEntity targetPlayer = ctx.getSource().getServer().getPlayerManager().getPlayer(name);
                        if (targetPlayer != null) {
                            targetPlayer.teleport((ServerWorld) sender.getWorld(), sender.getX(), sender.getY(), sender.getZ(), sender.getYaw(), 0f);
                            ctx.getSource().sendFeedback(() -> Text.literal("§aИгрок " + name + " телепортирован к тебе."), false);
                            return 1;
                        }
                        RivalBotEntity bot = findBotByName(ctx.getSource().getServer().getOverworld(), name);
                        if (bot != null) {
                            bot.refreshPositionAndAngles(sender.getX(), sender.getY(), sender.getZ(), sender.getYaw(), 0f);
                            ctx.getSource().sendFeedback(() -> Text.literal("§aБот " + name + " телепортирован к тебе."), false);
                            return 1;
                        }
                        ctx.getSource().sendFeedback(() -> Text.literal("§cНик не найден."), false);
                        return 0;
                    }))
                )                .then(CommandManager.literal("drop")
                    .then(CommandManager.argument("name", StringArgumentType.word()).executes(ctx -> {
                        String name = StringArgumentType.getString(ctx, "name");
                        ServerPlayerEntity targetPlayer = ctx.getSource().getServer().getPlayerManager().getPlayer(name);
                        if (targetPlayer != null) {
                            targetPlayer.getInventory().dropAll();
                            ctx.getSource().sendFeedback(() -> Text.literal("§aИгрок " + name + " выбросил вещи."), false);
                            return 1;
                        }
                        RivalBotEntity bot = findBotByName(ctx.getSource().getServer().getOverworld(), name);
                        if (bot != null) {
                            bot.dropAllItems();
                            ctx.getSource().sendFeedback(() -> Text.literal("§aБот " + name + " выбросил вещи."), false);
                            return 1;
                        }
                        ctx.getSource().sendFeedback(() -> Text.literal("§cНик не найден."), false);
                        return 0;
                    }))
                )
                .then(CommandManager.literal("offline")
                    .then(CommandManager.argument("name", StringArgumentType.word()).executes(ctx -> {
                        ensureNames();
                        String name = StringArgumentType.getString(ctx, "name");
                        ServerPlayerEntity targetPlayer = ctx.getSource().getServer().getPlayerManager().getPlayer(name);
                        if (targetPlayer != null) {
                            targetPlayer.networkHandler.disconnect(Text.literal("Отключён командой /bot offline"));
                            ctx.getSource().sendFeedback(() -> Text.literal("§eАккаунт " + name + " отключён."), false);
                            return 1;
                        }
                        int tier = getTierByName(name);
                        if (tier != -1) {
                            offlineTiers.add(tier);
                            RivalBotEntity bot = findBotByName(ctx.getSource().getServer().getOverworld(), name);
                            if (bot != null) bot.remove(Entity.RemovalReason.DISCARDED);
                            ctx.getSource().sendFeedback(() -> Text.literal("§eБот " + name + " отключён."), false);
                            return 1;
                        }
                        ctx.getSource().sendFeedback(() -> Text.literal("§cНик не найден."), false);
                        return 0;
                    }))
                )
                .then(CommandManager.literal("online")
                    .then(CommandManager.argument("name", StringArgumentType.word()).executes(ctx -> {
                        ensureNames();
                        String name = StringArgumentType.getString(ctx, "name");
                        int tier = getTierByName(name);
                        if (tier == -1) return 0;
                        offlineTiers.remove(tier);
                        ServerWorld world = ctx.getSource().getServer().getOverworld();
                        if (findBotByName(world, name) == null && !world.getPlayers().isEmpty()) {
                            spawnBotForTier(world, tier);
                        }
                        ctx.getSource().sendFeedback(() -> Text.literal("§aБот " + name + " снова в сети!"), false);
                        return 1;
                    }))
                )
                .then(CommandManager.literal("mode")
                    .then(CommandManager.argument("name", StringArgumentType.word())
                        .then(CommandManager.argument("mode", StringArgumentType.word()).executes(ctx -> {
                            String name = StringArgumentType.getString(ctx, "name");
                            String mode = StringArgumentType.getString(ctx, "mode").toLowerCase();
                            if (!mode.equals("auto") && !mode.equals("mine") && !mode.equals("pvp") && !mode.equals("stay") && !mode.equals("off")) {
                                ctx.getSource().sendFeedback(() -> Text.literal("§cРежимы: auto, mine, pvp, stay, off"), false);
                                return 0;
                            }
                            ServerPlayerEntity targetPlayer = ctx.getSource().getServer().getPlayerManager().getPlayer(name);
                            if (targetPlayer != null) {
                                PlayerAutopilot.setMode(targetPlayer.getUuid(), mode);
                                ctx.getSource().sendFeedback(() -> Text.literal("§aРежим для " + name + ": §b" + mode), false);
                                return 1;
                            }
                            RivalBotEntity bot = findBotByName(ctx.getSource().getServer().getOverworld(), name);
                            if (bot != null) {
                                bot.setAiMode(mode.equals("off") ? "auto" : mode);
                                ctx.getSource().sendFeedback(() -> Text.literal("§aРежим бота " + name + ": §b" + bot.getAiMode()), false);
                                return 1;
                            }
                            ctx.getSource().sendFeedback(() -> Text.literal("§cНик не найден."), false);
                            return 0;
                        }))
                    )
                )
            )
        );
    }

    private static void ensureNames() {
        if (chosenNames.isEmpty()) {
            var copy = new ArrayList<>(NAME_POOL);
            Collections.shuffle(copy);
            for (int i = 0; 6 > i; i++) chosenNames.add(copy.get(i));
        }
    }

    private static int getTierByName(String name) {
        for (int i = 0; 6 > i; i++) {
            if (chosenNames.get(i).equalsIgnoreCase(name)) return i + 1;
        }
        return -1;
    }

    private static RivalBotEntity findBotByName(ServerWorld world, String name) {
        for (var entity : world.iterateEntities()) {
            if (entity instanceof RivalBotEntity bot && bot.isAlive() && bot.getCustomName() != null) {
                if (bot.getCustomName().getString().equalsIgnoreCase(name)) return bot;
            }
        }
        return null;
    }

    private static void spawnBotForTier(ServerWorld overworld, int tier) {
        ServerPlayerEntity anchor = overworld.getPlayers().get(0);
        double rad = Math.toRadians(tier * 60);
        int dist = 35 + overworld.getRandom().nextInt(35);
        int x = (int) (anchor.getX() + Math.cos(rad) * dist);
        int z = (int) (anchor.getZ() + Math.sin(rad) * dist);
        int y = overworld.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);

        RivalBotEntity bot = RIVAL_BOT.create(overworld);
        if (bot != null) {
            bot.setupProfile(chosenNames.get(tier - 1), tier);
            bot.refreshPositionAndAngles(x + 0.5, Math.max(63, y), z + 0.5, overworld.getRandom().nextFloat() * 360f, 0f);
            overworld.spawnEntity(bot);
        }
    }
}
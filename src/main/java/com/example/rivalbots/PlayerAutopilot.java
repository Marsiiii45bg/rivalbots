package com.example.rivalbots;

import net.minecraft.block.BlockState;
import net.minecraft.command.argument.EntityAnchorArgumentType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class PlayerAutopilot {
    private static final Map<UUID, String> playerModes = new HashMap<>();

    public static void setMode(UUID uuid, String mode) {
        if (mode.equals("off")) {
            playerModes.remove(uuid);
        } else {
            playerModes.put(uuid, mode);
        }
    }

    public static String getMode(UUID uuid) {
        return playerModes.getOrDefault(uuid, "off");
    }

    public static void tick(MinecraftServer server) {
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            String mode = getMode(player.getUuid());
            if (mode.equals("off") || !player.isAlive()) continue;

            ServerWorld world = (ServerWorld) player.getWorld();

            if (mode.equals("stay")) {
                player.setVelocity(0.0, player.getVelocity().y, 0.0);
                player.velocityModified = true;
            } else if (mode.equals("mine")) {
                if (server.getTicks() % 12 == 0) {
                    BlockPos front = player.getBlockPos().offset(player.getHorizontalFacing());
                    tryBreak(world, player, front.up());
                    tryBreak(world, player, front);
                    Vec3d step = Vec3d.of(player.getHorizontalFacing().getVector()).multiply(0.24);
                    player.setVelocity(step.x, player.getVelocity().y, step.z);
                    player.velocityModified = true;
                }
            } else if (mode.equals("pvp")) {
                List<LivingEntity> targets = world.getEntitiesByClass(
                    LivingEntity.class,
                    player.getBoundingBox().expand(14.0),
                    e -> e != player && e.isAlive() && (e instanceof HostileEntity || e instanceof RivalBotEntity)
                );
                if (!targets.isEmpty()) {
                    LivingEntity target = targets.get(0);
                    player.lookAt(EntityAnchorArgumentType.EntityAnchor.EYES, target.getEyePos());
                    double dist = player.distanceTo(target);
                    if (dist > 2.6) {
                        Vec3d dir = target.getPos().subtract(player.getPos()).normalize().multiply(0.32);
                        player.setVelocity(dir.x, player.getVelocity().y, dir.z);
                        player.velocityModified = true;
                    } else if (server.getTicks() % 12 == 0) {
                        player.swingHand(Hand.MAIN_HAND, true);
                        player.attack(target);
                    }
                }
            } else if (mode.equals("auto")) {
                ServerPlayerEntity leader = server.getPlayerManager().getPlayerList().stream()
                    .filter(p -> p != player && getMode(p.getUuid()).equals("off"))
                    .findFirst().orElse(null);
                if (leader != null && player.distanceTo(leader) > 4.0) {
                    player.lookAt(EntityAnchorArgumentType.EntityAnchor.EYES, leader.getEyePos());
                    Vec3d dir = leader.getPos().subtract(player.getPos()).normalize().multiply(0.30);
                    player.setVelocity(dir.x, player.getVelocity().y, dir.z);
                    player.velocityModified = true;
                }
            }
        }
    }

    private static void tryBreak(ServerWorld world, ServerPlayerEntity player, BlockPos pos) {
        BlockState state = world.getBlockState(pos);
        if (!state.isAir() && state.getHardness(world, pos) >= 0 && !state.isLiquid()) {
            player.lookAt(EntityAnchorArgumentType.EntityAnchor.EYES, Vec3d.ofCenter(pos));
            player.swingHand(Hand.MAIN_HAND, true);
            world.breakBlock(pos, true, player);
        }
    }
}
package com.example.rivalbots;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.ActiveTargetGoal;
import net.minecraft.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.entity.ai.goal.RevengeGoal;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.potion.PotionUtil;
import net.minecraft.potion.Potions;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

public class RivalBotEntity extends PathAwareEntity {
    private int botTier = 3;
    private int gearStage = 0;
    private String aiMode = "auto";
    public String getAiMode() { return this.aiMode; }
    public void setAiMode(String mode) { this.aiMode = mode; if (mode.equals("mine") || mode.equals("stay")) this.setTarget(null); }
    public int getGearStage() { return this.gearStage; }
    public void dropAllItems() { for (EquipmentSlot s : EquipmentSlot.values()) { ItemStack st = this.getEquippedStack(s); if (!st.isEmpty()) { this.dropStack(st.copy()); this.equipStack(s, ItemStack.EMPTY); } } }
    private int logs = 0;
    private int cobble = 0;
    private int iron = 0;
    private int diamonds = 0;
    private int netherite = 0;
    private int healingPotions = 0;
    private int buffPotions = 0;
    private int actionCooldown = 20;
    private int attackCooldown = 0;
    private int potionCooldown = 0;
    private Direction tunnelDir = Direction.NORTH;
    private ChunkPos forcedChunk = null;

    public RivalBotEntity(EntityType<? extends PathAwareEntity> entityType, World world) {
        super(entityType, world);
        this.setPersistent();
        this.tunnelDir = Direction.fromHorizontal(this.random.nextInt(4));
    }

    public void setupProfile(String nickname, int tier) {
        this.botTier = tier;
        this.setCustomName(Text.literal(nickname));
        this.setCustomNameVisible(true);
        updateGear();
    }

    public int getBotTier() {
        return this.botTier;
    }

    @Override
    protected void initGoals() {
        this.goalSelector.add(0, new SwimGoal(this));
        this.goalSelector.add(1, new MeleeAttackGoal(this, 1.15, true));
        this.targetSelector.add(1, new RevengeGoal(this));
        this.targetSelector.add(2, new ActiveTargetGoal<>(this, HostileEntity.class, true));
        this.targetSelector.add(3, new ActiveTargetGoal<>(this, PlayerEntity.class, 10, true, false, this::shouldEngagePlayer));
    }

    private boolean shouldEngagePlayer(LivingEntity target) {
        if (!(target instanceof PlayerEntity player) || player.isCreative() || player.isSpectator()) return false;
        if (this.aiMode.equals("mine") || this.aiMode.equals("stay")) return false; if (this.aiMode.equals("pvp")) return 24.0f > this.distanceTo(player); return this.botTier >= 4 && this.gearStage >= 3 && 16.0f > this.distanceTo(player) && this.getHealth() > 14.0f;
    }

    @Override
    public void tickMovement() {
        super.tickMovement();
        if (this.getWorld().isClient || !(this.getWorld() instanceof ServerWorld serverWorld)) return;

        ChunkPos currentChunk = this.getChunkPos();
        if (this.forcedChunk == null || !this.forcedChunk.equals(currentChunk)) {
            if (this.forcedChunk != null) {
                serverWorld.setChunkForced(this.forcedChunk.x, this.forcedChunk.z, false);
            }
            serverWorld.setChunkForced(currentChunk.x, currentChunk.z, true);
            this.forcedChunk = currentChunk;
        }

        if (this.attackCooldown > 0) this.attackCooldown--;
        if (this.potionCooldown > 0) this.potionCooldown--;

        if (this.aiMode.equals("stay")) { this.getNavigation().stop(); return; } if (this.aiMode.equals("mine")) { this.setTarget(null); } if (this.aiMode.equals("pvp") && this.getTarget() == null) { PlayerEntity p = this.getWorld().getClosestPlayer(this, 24.0); if (p != null && !p.isCreative() && !p.isSpectator()) this.setTarget(p); } LivingEntity target = this.getTarget();
        if (target != null && target.isAlive()) {
            handleCombat(serverWorld, target);
            return;
        }

        if (this.actionCooldown > 0) {
            this.actionCooldown--;
            return;
        }

        int baseDelay = switch (this.botTier) {
            case 1 -> 52;
            case 2 -> 40;
            case 3 -> 30;
            case 4 -> 22;
            case 5 -> 16;
            default -> 12;
        };
        this.actionCooldown = baseDelay + this.random.nextInt(8);
        gatherAndProgress(serverWorld);
    }

    private void gatherAndProgress(ServerWorld world) {
        if (this.gearStage == 0) {
            BlockPos logPos = findExposedBlock(world, 10, true);
            if (logPos != null) moveOrBreak(world, logPos, () -> this.logs += 2);
            else wanderStep();
            if (this.logs >= 6) { this.gearStage = 1; updateGear(); }
        } else if (this.gearStage == 1) {
            if (this.getY() > 58) digDownStep(world);
            else mineTunnelStep(world);
            if (this.cobble >= 16) { this.gearStage = 2; updateGear(); }
        } else if (this.gearStage == 2) {
            BlockPos ore = findExposedBlock(world, 7, false);
            if (ore != null) moveOrBreak(world, ore, null);
            else if (this.getY() > 18) digDownStep(world);
            else mineTunnelStep(world);
            if (this.iron >= 24) { this.gearStage = 3; updateGear(); }
        } else if (this.gearStage == 3) {
            BlockPos ore = findExposedBlock(world, 7, false);
            if (ore != null) moveOrBreak(world, ore, null);
            else if (this.getY() > -50) digDownStep(world);
            else mineTunnelStep(world);
            if (this.diamonds >= 28) { this.gearStage = 4; updateGear(); }
        } else if (this.gearStage == 4) {
            mineTunnelStep(world);
            if (this.diamonds >= 36 && this.iron >= 36) {
                this.gearStage = 5;
                this.healingPotions = 3;
                this.buffPotions = 2;
                updateGear();
            }
        } else if (this.gearStage == 5) {
            mineTunnelStep(world);
            if (0.04f > this.random.nextFloat()) this.netherite++;
            if (this.netherite >= 5) {
                this.gearStage = 6;
                this.healingPotions = 4;
                this.buffPotions = 3;
                updateGear();
            }
        } else {
            if (3 > this.healingPotions && 0.03f > this.random.nextFloat()) this.healingPotions++;
            if (2 > this.buffPotions && 0.03f > this.random.nextFloat()) this.buffPotions++;
            wanderStep();
        }
    }
    private BlockPos findExposedBlock(ServerWorld world, int radius, boolean logsOnly) {
        BlockPos origin = this.getBlockPos();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (int dx = -radius; radius >= dx; dx++) {
            for (int dy = -3; 5 >= dy; dy++) {
                for (int dz = -radius; radius >= dz; dz++) {
                    BlockPos p = origin.add(dx, dy, dz);
                    BlockState st = world.getBlockState(p);
                    boolean match = logsOnly ? st.isIn(BlockTags.LOGS) : isValuableOre(st);
                    if (match && isTouchingAir(world, p)) {
                        double d = origin.getSquaredDistance(p);
                        if (bestDist > d) { bestDist = d; best = p; }
                    }
                }
            }
        }
        return best;
    }

    private boolean isTouchingAir(ServerWorld world, BlockPos pos) {
        for (Direction dir : Direction.values()) {
            if (world.getBlockState(pos.offset(dir)).isAir()) return true;
        }
        return false;
    }

    private boolean isValuableOre(BlockState state) {
        return state.isOf(Blocks.IRON_ORE) || state.isOf(Blocks.DEEPSLATE_IRON_ORE)
            || state.isOf(Blocks.DIAMOND_ORE) || state.isOf(Blocks.DEEPSLATE_DIAMOND_ORE)
            || state.isOf(Blocks.COAL_ORE) || state.isOf(Blocks.DEEPSLATE_COAL_ORE);
    }

    private void moveOrBreak(ServerWorld world, BlockPos targetPos, Runnable onBreak) {
        if (this.getBlockPos().getSquaredDistance(targetPos) > 12.0) {
            this.getNavigation().startMovingTo(targetPos.getX() + 0.5, targetPos.getY(), targetPos.getZ() + 0.5, 1.1);
        } else {
            breakBlockWithReward(world, targetPos);
            if (onBreak != null) onBreak.run();
        }
    }

    private void digDownStep(ServerWorld world) {
        BlockPos front = this.getBlockPos().offset(this.tunnelDir);
        breakBlockWithReward(world, front.up());
        breakBlockWithReward(world, front);
        breakBlockWithReward(world, front.down());
        this.getNavigation().startMovingTo(front.getX() + 0.5, front.getY() - 1, front.getZ() + 0.5, 1.0);
    }

    private void mineTunnelStep(ServerWorld world) {
        if (this.random.nextInt(14) == 0) this.tunnelDir = Direction.fromHorizontal(this.random.nextInt(4));
        BlockPos front = this.getBlockPos().offset(this.tunnelDir);
        breakBlockWithReward(world, front.up());
        breakBlockWithReward(world, front);
        if (world.getBlockState(front.down()).isAir()) world.setBlockState(front.down(), Blocks.COBBLESTONE.getDefaultState());
        this.getNavigation().startMovingTo(front.getX() + 0.5, front.getY(), front.getZ() + 0.5, 1.05);
    }

    private void breakBlockWithReward(ServerWorld world, BlockPos pos) {
        BlockState state = world.getBlockState(pos);
        if (state.isAir() || 0 > state.getHardness(world, pos) || state.isLiquid()) return;
        if (state.isIn(BlockTags.LOGS)) this.logs++;
        else if (state.isOf(Blocks.STONE) || state.isOf(Blocks.DEEPSLATE) || state.isOf(Blocks.COBBLESTONE)) this.cobble++;
        else if (state.isOf(Blocks.IRON_ORE) || state.isOf(Blocks.DEEPSLATE_IRON_ORE)) this.iron += 2;
        else if (state.isOf(Blocks.DIAMOND_ORE) || state.isOf(Blocks.DEEPSLATE_DIAMOND_ORE)) this.diamonds += 2;
        this.swingHand(Hand.MAIN_HAND);
        world.breakBlock(pos, false, this);
    }

    private void wanderStep() {
        if (this.getNavigation().isIdle()) {
            BlockPos next = this.getBlockPos().add(this.random.nextInt(17) - 8, 0, this.random.nextInt(17) - 8);
            this.getNavigation().startMovingTo(next.getX(), next.getY(), next.getZ(), 1.0);
        }
    }
    private void handleCombat(ServerWorld world, LivingEntity target) {
        float playerSkill = PlayerPvpTracker.getPlayerSkill();
        float effectiveSkill = Math.min(1.45f, (0.45f + this.botTier * 0.11f) * playerSkill);

        if (this.botTier == 1 && 8.0f > this.getHealth()) {
            Vec3d away = this.getPos().subtract(target.getPos()).normalize().multiply(6.0);
            this.getNavigation().startMovingTo(this.getX() + away.x, this.getY(), this.getZ() + away.z, 1.25);
            return;
        }

        if (this.buffPotions > 0 && this.potionCooldown == 0 && !this.hasStatusEffect(StatusEffects.STRENGTH)) {
            this.buffPotions--;
            this.potionCooldown = 50;
            this.addStatusEffect(new StatusEffectInstance(StatusEffects.STRENGTH, 1200, 0));
            this.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 1200, 0));
            world.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.ENTITY_GENERIC_DRINK, SoundCategory.PLAYERS, 1.0f, 1.0f);
        }

        if (this.healingPotions > 0 && this.potionCooldown == 0 && 11.0f > this.getHealth()) {
            this.healingPotions--;
            this.potionCooldown = 45;
            this.heal(8.0f);
            world.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.ENTITY_GENERIC_DRINK, SoundCategory.PLAYERS, 1.0f, 1.1f);
        }

        double dist = this.distanceTo(target);
        if (4.5 > dist && effectiveSkill > 0.85f) {
            float strafeDir = ((this.age / 16) % 2 == 0) ? 0.45f : -0.45f;
            this.getMoveControl().strafeTo(0.85f, strafeDir * effectiveSkill);
            if (this.isOnGround() && effectiveSkill > 1.05f && 3 >= this.attackCooldown && 0.35f > this.random.nextFloat()) {
                this.jump();
            }
        }

        int hitDelay = Math.max(11, Math.round(18 / effectiveSkill));
        if (3.1 >= dist && this.attackCooldown == 0) {
            this.swingHand(Hand.MAIN_HAND);
            this.tryAttack(target);
            this.attackCooldown = hitDelay;
        }
    }

    private void updateGear() {
        if (this.gearStage == 1) {
            this.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.WOODEN_SWORD));
        } else if (this.gearStage == 2) {
            this.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
            this.equipStack(EquipmentSlot.CHEST, new ItemStack(Items.LEATHER_CHESTPLATE));
            this.equipStack(EquipmentSlot.FEET, new ItemStack(Items.LEATHER_BOOTS));
        } else if (this.gearStage == 3) {
            this.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
            this.equipStack(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
            this.equipStack(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
            this.equipStack(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
            this.equipStack(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
        } else if (this.gearStage == 4) {
            this.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
            this.equipStack(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
            this.equipStack(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
            this.equipStack(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS));
            this.equipStack(EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS));
        } else if (this.gearStage == 5) {
            ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
            sword.addEnchantment(Enchantments.SHARPNESS, 3);
            this.equipStack(EquipmentSlot.MAINHAND, sword);
            equipEnchantedArmor(Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS, 2);
            this.equipStack(EquipmentSlot.OFFHAND, PotionUtil.setPotion(new ItemStack(Items.POTION), Potions.STRONG_HEALING));
        } else if (this.gearStage >= 6) {
            ItemStack sword = new ItemStack(Items.NETHERITE_SWORD);
            sword.addEnchantment(Enchantments.SHARPNESS, 4);
            sword.addEnchantment(Enchantments.UNBREAKING, 3);
            this.equipStack(EquipmentSlot.MAINHAND, sword);
            equipEnchantedArmor(Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE, Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS, 3);
            this.equipStack(EquipmentSlot.OFFHAND, PotionUtil.setPotion(new ItemStack(Items.POTION), Potions.STRONG_HEALING));
        }
    }

    private void equipEnchantedArmor(Item head, Item chest, Item legs, Item feet, int protLevel) {
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        Item[] items = {head, chest, legs, feet};
        for (int i = 0; 4 > i; i++) {
            ItemStack piece = new ItemStack(items[i]);
            piece.addEnchantment(Enchantments.PROTECTION, protLevel);
            this.equipStack(slots[i], piece);
        }
    }

    @Override
    protected void dropEquipment(DamageSource source, int lootingMultiplier, boolean allowDrops) {
        super.dropEquipment(source, lootingMultiplier, allowDrops);
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack stack = this.getEquippedStack(slot);
            if (!stack.isEmpty()) this.dropStack(stack.copy());
        }
        if (this.buffPotions > 0) {
            this.dropStack(PotionUtil.setPotion(new ItemStack(Items.POTION), Potions.STRENGTH));
        }
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!this.getWorld().isClient && this.getWorld() instanceof ServerWorld serverWorld && this.forcedChunk != null) {
            serverWorld.setChunkForced(this.forcedChunk.x, this.forcedChunk.z, false);
            this.forcedChunk = null;
        }
        super.remove(reason);
    }

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putInt("BotTier", this.botTier);
        nbt.putInt("GearStage", this.gearStage);
        nbt.putInt("Logs", this.logs);
        nbt.putInt("Cobble", this.cobble);
        nbt.putInt("Iron", this.iron);
        nbt.putInt("Diamonds", this.diamonds);
        nbt.putInt("Netherite", this.netherite);
        nbt.putInt("HealPots", this.healingPotions);
        nbt.putInt("BuffPots", this.buffPotions);
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        if (nbt.contains("BotTier")) this.botTier = nbt.getInt("BotTier");
        if (nbt.contains("GearStage")) this.gearStage = nbt.getInt("GearStage");
        this.logs = nbt.getInt("Logs");
        this.cobble = nbt.getInt("Cobble");
        this.iron = nbt.getInt("Iron");
        this.diamonds = nbt.getInt("Diamonds");
        this.netherite = nbt.getInt("Netherite");
        this.healingPotions = nbt.getInt("HealPots");
        this.buffPotions = nbt.getInt("BuffPots");
        updateGear();
    }
}
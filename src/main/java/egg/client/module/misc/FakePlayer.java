package egg.client.module.misc;

import com.mojang.authlib.GameProfile;
import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.ModuleManager;
import egg.client.module.render.DamageNumbers;
import egg.client.module.render.HitParticles;
import egg.client.module.render.KillEffect;
import egg.client.module.render.TotemPop;
import egg.client.module.setting.BooleanSetting;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.OtherClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.Random;
import java.util.UUID;

public class FakePlayer extends Module {
    private static final float MAX_HP = 20.0f;
    private static final float HIT_DAMAGE = 2.0f;
    private static final long HIT_COOLDOWN_MS = 140L;
    private static final long RESPAWN_DELAY_MS = 1200L;

    private static int nextFakeEntityId = -133701;
    private static FakePlayer instance;

    private final BooleanSetting copyArmor = new BooleanSetting("Копировать броню", true,
            "Копировать вашу надетую броню на фейк-игрока");
    private final BooleanSetting copyItems = new BooleanSetting("Копировать оружие", true,
            "Копировать предмет из вашей основной руки");
    private final BooleanSetting infiniteTotems = new BooleanSetting("Бесконечные тотемы", true,
            "При 0 ХП прокает тотем и восстанавливает 20 ХП");
    private final BooleanSetting autoRespawn = new BooleanSetting("Авто-респавн", true,
            "Переспавнить фейк-игрока после смерти, если тотемы выключены")
            .setVisible(() -> !infiniteTotems.isEnabled());
    private final BooleanSetting hitRecoil = new BooleanSetting("Реакция на удар", true,
            "Анимация получения урона и вспышка при каждом ударе");

    private final Random random = new Random();
    private DummyPlayer fakeEntity;
    private ClientWorld spawnedWorld;
    private Vec3d spawnPos = Vec3d.ZERO;
    private float spawnYaw;
    private float spawnPitch;
    private long lastHitMs;
    private long pendingRespawnAtMs;
    private int popCount;

    public FakePlayer() {
        super("FakePlayer", "Спавнит манекен игрока для теста критов, звуков, тотемов и киллэффектов", Category.MISC);
        instance = this;
        addSettings(copyArmor, copyItems, infiniteTotems, autoRespawn, hitRecoil);
    }

    public static FakePlayer getInstance() {
        return instance;
    }

    public static boolean isSingleplayerWorld() {
        MinecraftClient client = MinecraftClient.getInstance();
        return client != null && client.world != null && client.isInSingleplayer();
    }

    @Override
    public boolean isBlocked() {
        return super.isBlocked() || !isSingleplayerWorld();
    }

    @Override
    public void setEnabled(boolean enabled) {
        if (enabled && !isSingleplayerWorld()) {
            if (isEnabled()) {
                super.setEnabled(false);
            }
            return;
        }
        super.setEnabled(enabled);
    }

    public boolean isFakeEntity(Entity entity) {
        return isEnabled() && isSingleplayerWorld() && fakeEntity != null && entity == fakeEntity;
    }

    @Override
    public void onEnable() {
        if (!isSingleplayerWorld()) {
            super.setEnabled(false);
            return;
        }
        popCount = 0;
        pendingRespawnAtMs = 0L;
        lastHitMs = 0L;
        spawnFake();
    }

    @Override
    public void onDisable() {
        pendingRespawnAtMs = 0L;
        removeFake();
    }

    @Override
    public void onTick(MinecraftClient client) {
        if (!isSingleplayerWorld()) {
            removeFake();
            setEnabled(false);
            return;
        }
        if (client == null || client.world == null || client.player == null) {
            fakeEntity = null;
            spawnedWorld = null;
            return;
        }

        if (spawnedWorld != null && spawnedWorld != client.world) {
            fakeEntity = null;
            spawnedWorld = null;
            if (pendingRespawnAtMs == 0L) {
                spawnFake();
            }
        }

        if (pendingRespawnAtMs > 0L) {
            if (System.currentTimeMillis() >= pendingRespawnAtMs) {
                pendingRespawnAtMs = 0L;
                spawnAt(client, spawnPos, spawnYaw, spawnPitch);
            }
            return;
        }

        if (fakeEntity == null || fakeEntity.isRemoved()) {
            spawnFake();
            return;
        }

        syncEquipment(client.player, fakeEntity);
    }

    public void handlePlayerAttack(PlayerEntity attacker) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.world == null || fakeEntity == null || fakeEntity.isRemoved() || attacker == null) {
            return;
        }
        if (pendingRespawnAtMs > 0L) return;

        long now = System.currentTimeMillis();
        if (now - lastHitMs < HIT_COOLDOWN_MS) {
            return;
        }
        lastHitMs = now;

        boolean strictCrit = HitParticles.isCriticalHit(attacker, fakeEntity);
        boolean jumpHit = !attacker.isOnGround()
                && (attacker.fallDistance > 0.0f || attacker.getVelocity().y < -0.04)
                && !attacker.isClimbing()
                && !attacker.isTouchingWater()
                && !attacker.hasVehicle();
        boolean isCrit = strictCrit || jumpHit;

        playAttackSoundsAndParticles(mc, attacker, isCrit);

        float prevHp = MathHelper.clamp(fakeEntity.getHealth(), 0.0f, MAX_HP);
        float newHp = Math.max(0.0f, prevHp - HIT_DAMAGE);
        fakeEntity.setHealth(newHp);
        fakeEntity.setAbsorptionAmount(0.0f);

        if (hitRecoil.isEnabled()) {
            fakeEntity.hurtTime = 10;
            fakeEntity.maxHurtTime = 10;
            fakeEntity.animateDamage(attacker.getYaw());
        }

        DamageNumbers dmgNumbers = ModuleManager.getInstance().getModule(DamageNumbers.class);
        if (dmgNumbers != null && dmgNumbers.isEnabled()) {
            dmgNumbers.onEntityDamage(fakeEntity);
        }

        if (newHp <= 0.0f) {
            if (infiniteTotems.isEnabled()) {
                triggerInfiniteTotem(mc, dmgNumbers);
            } else {
                triggerFakeDeath(mc);
            }
        }
    }

    private void triggerInfiniteTotem(MinecraftClient mc, DamageNumbers dmgNumbers) {
        popCount++;
        fakeEntity.equipStack(EquipmentSlot.OFFHAND, new ItemStack(Items.TOTEM_OF_UNDYING));
        fakeEntity.setHealth(MAX_HP);
        fakeEntity.setAbsorptionAmount(0.0f);

        if (dmgNumbers != null && dmgNumbers.isEnabled()) {
            dmgNumbers.onEntityDamage(fakeEntity);
        }

        TotemPop totemPop = ModuleManager.getInstance().getModule(TotemPop.class);
        if (totemPop != null && totemPop.isEnabled()) {
            totemPop.onTotemPop(fakeEntity);
        }

        if (totemPop == null || !totemPop.shouldCancelVanilla()) {
            mc.particleManager.addEmitter(fakeEntity, ParticleTypes.TOTEM_OF_UNDYING, 30);
        }

        float pitch = 0.94f + random.nextFloat() * 0.12f;
        mc.world.playSoundClient(fakeEntity.getX(), fakeEntity.getY() + 1.0, fakeEntity.getZ(),
                SoundEvents.ITEM_TOTEM_USE, SoundCategory.PLAYERS, 0.9f, pitch, false);
    }

    private void triggerFakeDeath(MinecraftClient mc) {
        mc.world.playSoundClient(fakeEntity.getX(), fakeEntity.getY() + 1.0, fakeEntity.getZ(),
                SoundEvents.ENTITY_PLAYER_DEATH, SoundCategory.PLAYERS, 0.9f, 0.95f + random.nextFloat() * 0.1f, false);

        KillEffect killEffect = ModuleManager.getInstance().getModule(KillEffect.class);
        if (killEffect != null && killEffect.isEnabled()) {
            killEffect.onEntityDeath(fakeEntity);
        }

        if (autoRespawn.isEnabled()) {
            removeFake();
            pendingRespawnAtMs = System.currentTimeMillis() + RESPAWN_DELAY_MS;
        } else {
            removeFake();
            setEnabled(false);
        }
    }

    private void playAttackSoundsAndParticles(MinecraftClient mc, PlayerEntity attacker, boolean isCrit) {
        double x = fakeEntity.getX();
        double y = fakeEntity.getY() + 1.0;
        double z = fakeEntity.getZ();

        if (isCrit) {
            float critPitch = 0.92f + random.nextFloat() * 0.22f;
            float punchPitch = 1.02f + random.nextFloat() * 0.16f;
            mc.world.playSoundClient(x, y, z, SoundEvents.ENTITY_PLAYER_ATTACK_CRIT, SoundCategory.PLAYERS, 1.0f, critPitch, false);
            mc.world.playSoundClient(x, y, z, SoundEvents.ENTITY_PLAYER_ATTACK_STRONG, SoundCategory.PLAYERS, 0.65f, punchPitch, false);

            for (int i = 0; i < 10; i++) {
                double px = x + (random.nextDouble() - 0.5) * 0.6;
                double py = fakeEntity.getY() + 0.6 + random.nextDouble() * 1.1;
                double pz = z + (random.nextDouble() - 0.5) * 0.6;
                mc.world.addParticleClient(ParticleTypes.CRIT, px, py, pz,
                        (random.nextDouble() - 0.5) * 0.35, 0.15 + random.nextDouble() * 0.25, (random.nextDouble() - 0.5) * 0.35);
            }
        } else {
            float slashPitch = 0.92f + random.nextFloat() * 0.16f;
            mc.world.playSoundClient(x, y, z, SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, SoundCategory.PLAYERS, 0.88f, slashPitch, false);

            if (attacker.isSprinting()) {
                mc.world.playSoundClient(x, y, z, SoundEvents.ENTITY_PLAYER_ATTACK_KNOCKBACK, SoundCategory.PLAYERS,
                        0.75f, 0.95f + random.nextFloat() * 0.12f, false);
            } else if (attacker.getAttackCooldownProgress(0.5f) < 0.65f) {
                mc.world.playSoundClient(x, y, z, SoundEvents.ENTITY_PLAYER_ATTACK_WEAK, SoundCategory.PLAYERS,
                        0.65f, 0.95f + random.nextFloat() * 0.12f, false);
            } else {
                mc.world.playSoundClient(x, y, z, SoundEvents.ENTITY_PLAYER_ATTACK_STRONG, SoundCategory.PLAYERS,
                        0.78f, 0.94f + random.nextFloat() * 0.14f, false);
            }

            Vec3d look = attacker.getRotationVec(1.0f);
            double sx = x - look.x * 0.25;
            double sy = fakeEntity.getY() + 1.05;
            double sz = z - look.z * 0.25;
            mc.world.addParticleClient(ParticleTypes.SWEEP_ATTACK, sx, sy, sz, 0.0, 0.0, 0.0);
        }

        mc.world.playSoundClient(x, y, z, SoundEvents.ENTITY_PLAYER_HURT, SoundCategory.PLAYERS,
                0.85f, 0.92f + random.nextFloat() * 0.16f, false);
    }

    private void spawnFake() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.world == null || mc.player == null) return;
        spawnPos = new Vec3d(mc.player.getX(), mc.player.getY(), mc.player.getZ());
        spawnYaw = mc.player.getYaw();
        spawnPitch = mc.player.getPitch();
        spawnAt(mc, spawnPos, spawnYaw, spawnPitch);
    }

    private void spawnAt(MinecraftClient mc, Vec3d pos, float yaw, float pitch) {
        removeFake();
        if (mc.world == null || mc.player == null) return;

        GameProfile profile = new GameProfile(UUID.randomUUID(), "FakePlayer", mc.player.getGameProfile().properties());
        DummyPlayer dummy = new DummyPlayer(mc.world, profile);
        dummy.setId(nextFakeEntityId--);
        dummy.refreshPositionAndAngles(pos.x, pos.y, pos.z, yaw, pitch);
        dummy.setHeadYaw(yaw);
        dummy.setBodyYaw(yaw);
        dummy.setHealth(MAX_HP);
        dummy.setAbsorptionAmount(0.0f);

        syncEquipment(mc.player, dummy);
        mc.world.addEntity(dummy);

        fakeEntity = dummy;
        spawnedWorld = mc.world;
    }

    private void syncEquipment(PlayerEntity source, DummyPlayer dummy) {
        EquipmentSlot[] armorSlots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (EquipmentSlot slot : armorSlots) {
            ItemStack wanted = copyArmor.isEnabled() ? source.getEquippedStack(slot) : ItemStack.EMPTY;
            if (!ItemStack.areEqual(dummy.getEquippedStack(slot), wanted)) {
                dummy.equipStack(slot, wanted.isEmpty() ? ItemStack.EMPTY : wanted.copy());
            }
        }

        ItemStack mainWanted = copyItems.isEnabled() ? source.getEquippedStack(EquipmentSlot.MAINHAND) : ItemStack.EMPTY;
        if (!ItemStack.areEqual(dummy.getEquippedStack(EquipmentSlot.MAINHAND), mainWanted)) {
            dummy.equipStack(EquipmentSlot.MAINHAND, mainWanted.isEmpty() ? ItemStack.EMPTY : mainWanted.copy());
        }

        ItemStack offWanted = infiniteTotems.isEnabled()
                ? new ItemStack(Items.TOTEM_OF_UNDYING)
                : (copyItems.isEnabled() ? source.getEquippedStack(EquipmentSlot.OFFHAND) : ItemStack.EMPTY);
        if (!ItemStack.areEqual(dummy.getEquippedStack(EquipmentSlot.OFFHAND), offWanted)) {
            dummy.equipStack(EquipmentSlot.OFFHAND, offWanted.isEmpty() ? ItemStack.EMPTY : offWanted.copy());
        }
    }

    private void removeFake() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (fakeEntity != null) {
            if (mc != null && mc.world != null) {
                mc.world.removeEntity(fakeEntity.getId(), Entity.RemovalReason.DISCARDED);
            }
            fakeEntity = null;
        }
        spawnedWorld = null;
    }

    private static final class DummyPlayer extends OtherClientPlayerEntity {
        private DummyPlayer(ClientWorld world, GameProfile profile) {
            super(world, profile);
        }

        @Override
        public SkinTextures getSkin() {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc != null && mc.player != null) {
                return mc.player.getSkin();
            }
            return super.getSkin();
        }

        @Override
        public boolean isPushable() {
            return false;
        }
    }
}

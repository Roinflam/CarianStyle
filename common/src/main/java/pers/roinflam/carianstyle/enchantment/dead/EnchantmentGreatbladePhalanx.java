package pers.roinflam.carianstyle.enchantment.dead;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import org.jetbrains.annotations.NotNull;
import pers.roinflam.carianstyle.annotation.AutoRegisterEnchantment;
import pers.roinflam.carianstyle.annotation.EnchantSlot;
import pers.roinflam.carianstyle.annotation.EnchantType;
import pers.roinflam.carianstyle.annotation.EnchantmentRarity;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.annotation.context.EnchantmentContext;
import pers.roinflam.carianstyle.annotation.data.EnchantmentDataManager;
import pers.roinflam.carianstyle.entity.projectile.EntityGlintblades;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.utils.helper.task.SynchronizationTask;

@AutoRegisterEnchantment(
        id = "greatblade_phalanx",
        category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.DEAD,
        rarity = EnchantmentRarity.RARE,
        type = EnchantType.ARMOR,
        slots = {EnchantSlot.HEAD, EnchantSlot.CHEST, EnchantSlot.LEGS, EnchantSlot.FEET}
)
public class EnchantmentGreatbladePhalanx extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.greatblade_phalanx.desc，描述里的数是写死的

    private static final String VALUE_ID = "greatblade_phalanx";

    private static final EnchantmentValues.Handle BLADE_COUNT =
            EnchantmentValues.define(VALUE_ID, "blade_count",
                    3, 1, 32);

    // 巨剑 size=7.5，4 格半径下三把剑互不穿模，又都在死者视野里
    private static final EnchantmentValues.Handle RING_RADIUS =
            EnchantmentValues.define(VALUE_ID, "ring_radius",
                    4.0D, 0.5D, 32.0D);

    private static final EnchantmentValues.Handle RING_HEIGHT =
            EnchantmentValues.define(VALUE_ID, "ring_height",
                    4.5D, 0.0D, 32.0D);

    private static final EnchantmentValues.Handle COOLDOWN =
            EnchantmentValues.define(VALUE_ID, "cooldown",
                    6000, 20, 144000);

    private static final EnchantmentValues.Handle BASE_DELAY =
            EnchantmentValues.define(VALUE_ID, "base_delay",
                    75, 0, 600);

    private static final EnchantmentValues.Handle DELAY_STEP =
            EnchantmentValues.define(VALUE_ID, "delay_step",
                    25, 0, 300);

    private static final EnchantmentValues.Handle DAMAGE_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "damage_per_level",
                    0.1D, 0.0D, 5.0D);

    private static final EnchantmentValues.Handle TRACKING_STRENGTH =
            EnchantmentValues.define(VALUE_ID, "tracking_strength",
                    0.08D, 0.0D, 1.0D);

    private static final EnchantmentValues.Handle MAX_LIFETIME =
            EnchantmentValues.define(VALUE_ID, "max_lifetime",
                    120, 20, 1200);


    public EnchantmentGreatbladePhalanx() {
        super(EnchantmentCategory.ARMOR, new EquipmentSlot[]{
                EquipmentSlot.HEAD,
                EquipmentSlot.CHEST,
                EquipmentSlot.LEGS,
                EquipmentSlot.FEET
        });
    }

    @Override
    protected void onDeath(@NotNull EnchantmentContext ctx, int pieceLevel) {
        if (!(ctx.getDamageSource().getEntity() instanceof LivingEntity)) {
            return;
        }

        LivingEntity hurter = ctx.getHolder();
        int level = highestLevel(hurter);
        LivingEntity attacker = (LivingEntity) ctx.getDamageSource().getEntity();

        if (EnchantmentDataManager.isOnCooldown("greatblade_phalanx", hurter.getUUID())) {
            return;
        }

        EnchantmentDataManager.setCooldown("greatblade_phalanx", hurter.getUUID(), COOLDOWN.getInt());

        for (int i = 0; i < BLADE_COUNT.getInt(); i++) {
            double angle = Math.PI * 2.0 * i / BLADE_COUNT.getInt();
            double posX = hurter.getX() + Math.cos(angle) * RING_RADIUS.get();
            double posY = hurter.getY() + RING_HEIGHT.get();
            double posZ = hurter.getZ() + Math.sin(angle) * RING_RADIUS.get();

            int delayTicks = BASE_DELAY.getInt() + i * DELAY_STEP.getInt();

            // 不挂锚点：持有者已经死了，没东西可跟
            EntityGlintblades showBlade = new EntityGlintblades(hurter, attacker)
                    .setDeadTick(delayTicks)
                    .setSize(7.5f);
            showBlade.setPos(posX, posY, posZ);
            hurter.level().addFreshEntity(showBlade);

            int finalLevel = level;
            double finalPosX = posX;
            double finalPosY = posY;
            double finalPosZ = posZ;

            new SynchronizationTask(delayTicks) {
                @Override
                public void run() {
                    // 攻击者死了也照样朝死亡地点砸下去：死亡反击最该出现的就是同归于尽
                    net.minecraft.world.phys.Vec3 aimPoint = new net.minecraft.world.phys.Vec3(
                            attacker.getX(),
                            attacker.getY() + attacker.getEyeHeight() * 0.8,
                            attacker.getZ());

                    EntityGlintblades attackBlade = new EntityGlintblades(hurter, attacker)
                            .setSize(7.5f)
                            .setAimPoint(aimPoint)
                            .setDamage((attacker.getMaxHealth() - attacker.getHealth()) * finalLevel * (float) DAMAGE_PER_LEVEL.get())
                            .setDamageSource(hurter.damageSources().indirectMagic(null, hurter))
                            .setTrackingStrength((float) TRACKING_STRENGTH.get())
                            .setMaxLifetime(MAX_LIFETIME.getInt());

                    attackBlade.setPos(finalPosX, finalPosY, finalPosZ);
                    attackBlade.shoot(1.0f);  // 降低初始速度，依靠追踪
                    hurter.level().addFreshEntity(attackBlade);
                }
            }.start();
        }
    }

    @Override
    public int getMinCost(int enchantmentLevel) {
        return (int) ((30 + (enchantmentLevel - 1) * 15) * ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int enchantmentLevel) {
        return getMinCost(enchantmentLevel) + 50;
    }
}

package pers.roinflam.carianstyle.enchantment;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.Vec3;
import pers.roinflam.carianstyle.event.damage.LivingDamageEvent;
import pers.roinflam.carianstyle.bus.EventPriority;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import org.jetbrains.annotations.NotNull;
import pers.roinflam.carianstyle.annotation.AutoRegisterEnchantment;
import pers.roinflam.carianstyle.annotation.EnchantSlot;
import pers.roinflam.carianstyle.annotation.EnchantType;
import pers.roinflam.carianstyle.annotation.EnchantmentRarity;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentEventHandler;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.annotation.registry.EnchantmentRegistry;
import pers.roinflam.carianstyle.entity.projectile.EntityGlintblades;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import pers.roinflam.carianstyle.utils.helper.task.SynchronizationTask;
import pers.roinflam.carianstyle.utils.java.random.RandomUtil;
import pers.roinflam.carianstyle.utils.util.DamageSourceUtil;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

// 剑阵在施法者身后展开并跟着他走，照原作卡利亚圆阵从施法者身边射向目标，不在被打的人头顶生成。
// 依次发射不齐射：同一帧生成一排投射物看不清，也容易撞上同一 tick 的多次 hurt 判定。
// 默认 9 把是对着语言文件里「生成9道魔法辉剑」定的。
@AutoRegisterEnchantment(id = "carian_phalanx", category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.GENERAL, rarity = EnchantmentRarity.RARE, type = EnchantType.BOW, slots = {EnchantSlot.MAINHAND}, conflictsWith = {EnchantmentPyroxeneIce.class})
@EventBusSubscriber
public class EnchantmentCarianPhalanx extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.carian_phalanx.desc，描述里的数是写死的

    private static final String VALUE_ID = "carian_phalanx";

    private static final EnchantmentValues.Handle BLADE_COUNT =
            EnchantmentValues.define(VALUE_ID, "blade_count",
                    9, 1, 64);

    private static final EnchantmentValues.Handle FAN_RADIUS =
            EnchantmentValues.define(VALUE_ID, "fan_radius",
                    2.1D, 0.5D, 32.0D);

    private static final EnchantmentValues.Handle BASE_DELAY =
            EnchantmentValues.define(VALUE_ID, "base_delay",
                    45, 0, 600);

    private static final EnchantmentValues.Handle DELAY_STEP =
            EnchantmentValues.define(VALUE_ID, "delay_step",
                    5, 0, 120);

    private static final EnchantmentValues.Handle TRIGGER_CHANCE_PER_LEVEL =
            EnchantmentValues.define(VALUE_ID, "trigger_chance_per_level",
                    2.0D, 0.0D, 100.0D);


    // FOV 70 是垂直视角，16:9 下水平半视角约 51°；张角 θ 的剑偏离视线 180° - θ，取 125° 时第一人称只有最外侧一对落在余光边缘。
    // 超过 140° 中间几把会绕到身前挡视线
    private static final double FAN_HALF_SPREAD = 125.0;

    private static final double FAN_HEIGHT_CENTER = 2.0;

    // 玩家眼高约 1.62，外侧剑落在 2.0 - 0.75 = 1.25 格，略低于视线、正好在余光里；抬到眼高就成了挡在脸边上
    private static final double FAN_HEIGHT_DROP = 0.75;

    public EnchantmentCarianPhalanx() {
        super(EnchantmentCategory.BOW, new EquipmentSlot[]{EquipmentSlot.MAINHAND});
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onLivingDamage(@NotNull LivingDamageEvent evt) {
        if (evt.getEntity().level().isClientSide) return;
        DamageSource damageSource = evt.getSource();
        if (!(damageSource.getDirectEntity() instanceof AbstractArrow)) return;
        if (!(damageSource.getEntity() instanceof LivingEntity attacker)) return;

        if (EnchantmentEventHandler.shouldBlockMobTrigger(attacker, false)) return;

        LivingEntity victim = evt.getEntity();
        ItemStack heldItem = attacker.getItemInHand(InteractionHand.MAIN_HAND);
        if (heldItem.isEmpty()) return;
        Enchantment carianPhalanx = EnchantmentRegistry.getEnchantmentByClass(EnchantmentCarianPhalanx.class);
        if (carianPhalanx == null) return;
        int level = EnchantmentHelper.getItemEnchantmentLevel(carianPhalanx, heldItem);
        level = applyLevelLimit(carianPhalanx, level, 10);
        if (level <= 0 || !RandomUtil.percentageChance(level * TRIGGER_CHANCE_PER_LEVEL.get())) return;

        final int effectiveLevel = level;
        final float baseDamage = evt.getAmount();

        for (int i = 0; i < BLADE_COUNT.getInt(); i++) {
            double t = (BLADE_COUNT.getInt() == 1) ? 0.0 : (i * 2.0 / (BLADE_COUNT.getInt() - 1) - 1.0);
            double spreadRad = Math.toRadians(FAN_HALF_SPREAD * t);

            // 局部轴：x=右，y=上，z=前。剑在身后，故前向分量恒为负。
            final double offsetX = Math.sin(spreadRad) * FAN_RADIUS.get();
            final double offsetY = FAN_HEIGHT_CENTER - FAN_HEIGHT_DROP * Math.abs(t);
            final double offsetZ = -Math.cos(spreadRad) * FAN_RADIUS.get();
            final int delay = BASE_DELAY.getInt() + i * DELAY_STEP.getInt();

            EntityGlintblades showBlade = new EntityGlintblades(attacker, victim)
                    .setDeadTick(delay)
                    .setSize(1.0f)
                    .setHoverAnchor(new Vec3(offsetX, offsetY, offsetZ));
            showBlade.setPos(attacker.getX() + offsetX, attacker.getY() + offsetY, attacker.getZ() + offsetZ);
            attacker.level().addFreshEntity(showBlade);

            new SynchronizationTask(delay) {
                @Override
                public void run() {
                    // 施法者没了就取消：发射点是相对他算出来的，人不在就无处可发
                    if (!attacker.isAlive() || attacker.isRemoved()) return;

                    // 目标死了也照样朝死亡地点发射，不然补刀瞬间还没射出去的剑会凭空消失
                    Vec3 aimPoint = new Vec3(
                            victim.getX(),
                            victim.getY() + victim.getEyeHeight() * 0.8,
                            victim.getZ());

                    // 发射点按施法者当前的位置和朝向算：悬浮剑一直跟着他走，用生成时的坐标剑会从空地里飞出来
                    float yawRad = (float) Math.toRadians(attacker.getYRot());
                    double sin = Math.sin(yawRad);
                    double cos = Math.cos(yawRad);
                    double launchX = attacker.getX() + (-cos) * offsetX + (-sin) * offsetZ;
                    double launchY = attacker.getY() + offsetY;
                    double launchZ = attacker.getZ() + (-sin) * offsetX + cos * offsetZ;

                    EntityGlintblades attackBlade = new EntityGlintblades(attacker, victim)
                            .setSize(1.0f)
                            .setAimPoint(aimPoint)
                            .setDamage(baseDamage * effectiveLevel * 0.05f)
                            .setDamageSource(attacker.damageSources().thrown(null, attacker))
                            .setTrackingStrength(0.2f)
                            .setMaxLifetime(80);
                    DamageSourceUtil.setMagicDamage(attackBlade.getDamageSource());
                    attackBlade.setPos(launchX, launchY, launchZ);
                    attackBlade.shoot(1.5f);
                    attacker.level().addFreshEntity(attackBlade);
                }
            }.start();
        }
    }

    @Override
    public int getMinCost(int l) {
        return (int) ((20 + (l - 1) * 10) * ConfigLoader.enchantingDifficulty);
    }

    @Override
    public int getMaxCost(int l) {
        return getMinCost(l) + 50;
    }
}

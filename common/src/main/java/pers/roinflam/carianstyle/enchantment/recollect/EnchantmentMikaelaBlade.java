package pers.roinflam.carianstyle.enchantment.recollect;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import pers.roinflam.carianstyle.event.damage.LivingHurtEvent;
import pers.roinflam.carianstyle.bus.SubscribeEvent;
import org.jetbrains.annotations.NotNull;
import pers.roinflam.carianstyle.annotation.AutoRegisterEnchantment;
import pers.roinflam.carianstyle.annotation.EnchantSlot;
import pers.roinflam.carianstyle.annotation.EnchantType;
import pers.roinflam.carianstyle.annotation.EnchantmentRarity;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentEventHandler;
import pers.roinflam.carianstyle.config.ConfigLoader;
import pers.roinflam.carianstyle.annotation.data.EnchantmentDataManager;
import pers.roinflam.carianstyle.annotation.registry.EnchantmentRegistry;
import pers.roinflam.carianstyle.tuning.EnchantmentValues;
import java.util.UUID;
import pers.roinflam.carianstyle.bus.EventBusSubscriber;

@AutoRegisterEnchantment(id = "mikaela_blade", category = pers.roinflam.carianstyle.annotation.EnchantmentCategory.RECOLLECT, rarity = EnchantmentRarity.VERY_RARE, type = EnchantType.WEAPON, slots = {EnchantSlot.MAINHAND})
@EventBusSubscriber
public class EnchantmentMikaelaBlade extends EnchantmentBase {

    // 改了这里的默认值要一起改语言文件里的 enchantment.carianstyle.mikaela_blade.desc，描述里的数是写死的

    private static final String VALUE_ID = "mikaela_blade";

    private static final EnchantmentValues.Handle BASE_MULTIPLIER =
            EnchantmentValues.define(VALUE_ID, "base_multiplier",
                    0.4D, 0.0D, 5.0D);

    private static final EnchantmentValues.Handle MULTIPLIER_PER_COMBO =
            EnchantmentValues.define(VALUE_ID, "multiplier_per_combo",
                    0.2D, 0.0D, 5.0D);

    private static final EnchantmentValues.Handle COMBO_DURATION =
            EnchantmentValues.define(VALUE_ID, "combo_duration",
                    40, 1, 1200);

    private static final EnchantmentValues.Handle VICTIM_COMBO_BONUS =
            EnchantmentValues.define(VALUE_ID, "victim_combo_bonus",
                    0.1D, 0.0D, 5.0D);


    private static final String COMBO_COUNT_KEY = "mikaela_blade_combo";
    private static final int RECOLLECT_ENCHANTABILITY = 35;
    public EnchantmentMikaelaBlade() { super(EnchantmentCategory.WEAPON, new EquipmentSlot[]{EquipmentSlot.MAINHAND}); }

    @SubscribeEvent
    public static void onLivingHurt(@NotNull LivingHurtEvent evt) {
        if (evt.getEntity().level().isClientSide) return;
        Enchantment mikaelaBlade = EnchantmentRegistry.getEnchantmentByClass(EnchantmentMikaelaBlade.class);
        if (mikaelaBlade == null) return;

        if (evt.getSource().getDirectEntity() instanceof LivingEntity attacker) {
            if (!EnchantmentEventHandler.shouldBlockMobTrigger(attacker, false)) {
                ItemStack heldItem = attacker.getItemInHand(InteractionHand.MAIN_HAND);
                if (!heldItem.isEmpty()) {
                    int level = EnchantmentHelper.getItemEnchantmentLevel(mikaelaBlade, heldItem);
                    level = applyLevelLimit(mikaelaBlade, level, 10);
                    if (level > 0) {
                        // 未满蓄力只吃基础倍率，不加层、不刷新、不吃层数加成；不能整段跳过，
                        // 否则低层数时连点（×1.0）反而比满蓄力（×0.4 起）伤害高，下面的受击者分支也要照常走
                        if (EnchantmentBase.isFullyCharged(attacker)) {
                            UUID uuid = attacker.getUUID();
                            int combo = EnchantmentDataManager.getCounter(COMBO_COUNT_KEY, uuid);
                            evt.setAmount(evt.getAmount() * (float) BASE_MULTIPLIER.get()
                                    + evt.getAmount() * combo * (float) MULTIPLIER_PER_COMBO.get());
                            EnchantmentDataManager.setCounter(COMBO_COUNT_KEY, uuid, combo + 1, COMBO_DURATION.getInt());
                        } else {
                            evt.setAmount(evt.getAmount() * (float) BASE_MULTIPLIER.get());
                        }
                    }
                }
            }
        }

        LivingEntity victim = evt.getEntity();

        if (EnchantmentEventHandler.shouldBlockMobTrigger(victim, false)) return;

        int victimCombo = EnchantmentDataManager.getCounter(COMBO_COUNT_KEY, victim.getUUID());
        if (victimCombo > 0) evt.setAmount(evt.getAmount() + evt.getAmount() * victimCombo * (float) VICTIM_COMBO_BONUS.get());
    }

    @Override public int getMinCost(int l) { return (int)(RECOLLECT_ENCHANTABILITY * ConfigLoader.enchantingDifficulty); }
    @Override public int getMaxCost(int l) { return getMinCost(l) + 50; }
}

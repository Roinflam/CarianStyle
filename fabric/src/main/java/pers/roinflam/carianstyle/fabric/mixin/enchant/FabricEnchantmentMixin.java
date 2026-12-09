package pers.roinflam.carianstyle.fabric.mixin.enchant;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pers.roinflam.carianstyle.base.enchantment.EnchantmentBase;

// 和 Forge 上 canEnchant 转调 canApplyAtEnchantingTable 的结果一致；原版这里也读 category，理由同 FabricEnchantmentHelperMixin
@Mixin(Enchantment.class)
public abstract class FabricEnchantmentMixin {

    @Inject(method = "canEnchant", at = @At("HEAD"), cancellable = true)
    private void carianstyle$askModEnchantment(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof EnchantmentBase base) {
            cir.setReturnValue(base.canApplyAtEnchantingTable(stack));
        }
    }
}

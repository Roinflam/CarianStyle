package pers.roinflam.carianstyle.mixin.client;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffect;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pers.roinflam.carianstyle.init.CarianStylePotion;

// 切腹、出血每刻在服务端 setHealth，客户端每刻收到生命包走 hurtTo，hurtTime 一直被顶回 10，bobHurt 的镜头晃动永远从头播，invulnerableTime 也被顶回 20。
// 真实受击的晃动走实体事件 2（broadcastAndSend 也发给被打的人自己），不走 hurtTo，跳过这里不会丢受击反馈。
// hurtTo 只在 LocalPlayer 上有，Player 基类没有；放在 client 列表里，服务端不加载。
// 取消原版时没管 flashOnSetHealth：首个生命包在进世界时就到了，那时不可能已经在掉血。
@Mixin(LocalPlayer.class)
public class MixinPlayerHurtTo {

    @Inject(method = "hurtTo(F)V", at = @At("HEAD"), cancellable = true)
    private void carianstyle$suppressDrainHurtAnimation(float targetHealth, CallbackInfo ci) {
        LocalPlayer self = (LocalPlayer) (Object) this;

        if (targetHealth >= self.getHealth()) {
            return;
        }

        if (!carianstyle$hasContinuousDrainEffect(self)) {
            return;
        }

        self.setHealth(targetHealth);
        ci.cancel();
    }

    // 以后加每刻直接扣血的效果也要加到这里
    @Unique
    private static boolean carianstyle$hasContinuousDrainEffect(LocalPlayer player) {
        return carianstyle$hasEffect(player, CarianStylePotion.INCISION.get())
                || carianstyle$hasEffect(player, CarianStylePotion.HEMORRHAGE.get());
    }

    // 效果被配置禁用时为 null
    @Unique
    private static boolean carianstyle$hasEffect(LocalPlayer player, MobEffect effect) {
        return effect != null && player.hasEffect(effect);
    }
}
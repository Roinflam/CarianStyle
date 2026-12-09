package pers.roinflam.carianstyle.event;

import net.minecraft.world.entity.player.Player;

// 末影龙的后段经验 Fabric 侧拿不到击杀玩家（NeoForge 用的是不过期的字段，原版没有），getAttackingPlayer() 可能为空
public abstract class LivingExperienceDropEvent extends LivingEvent {

    public abstract Player getAttackingPlayer();

    public abstract int getDroppedExperience();

    public abstract void setDroppedExperience(int experience);
}

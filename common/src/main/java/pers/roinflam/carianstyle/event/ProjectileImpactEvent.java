package pers.roinflam.carianstyle.event;

import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.HitResult;

// getEntity() 就是弹射物本身；没打中（MISS）不发
// NeoForge 对 7 种弹射物都发，Fabric 侧只发箭（本模组只认箭），以后要认别的弹射物再补发出点
public abstract class ProjectileImpactEvent extends EntityEvent {

    public abstract Projectile getProjectile();

    public abstract HitResult getRayTraceResult();
}

package pers.roinflam.carianstyle.entity.projectile;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import pers.roinflam.carianstyle.init.CarianStyleEntity;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

public class EntityGlintblades extends ThrowableProjectile {

    private static final EntityDataAccessor<Boolean> SHOOTED =
            SynchedEntityData.defineId(EntityGlintblades.class, EntityDataSerializers.BOOLEAN);

    private static final EntityDataAccessor<Integer> DEAD_TICK =
            SynchedEntityData.defineId(EntityGlintblades.class, EntityDataSerializers.INT);

    private static final EntityDataAccessor<Float> SIZE =
            SynchedEntityData.defineId(EntityGlintblades.class, EntityDataSerializers.FLOAT);

    // target 只在服务端有，朝向每 10 tick 才同步一次，客户端靠这个 id 每帧自己算剑尖朝向；服务端逻辑一律用 target
    private static final EntityDataAccessor<Integer> TARGET_ID =
            SynchedEntityData.defineId(EntityGlintblades.class, EntityDataSerializers.INT);

    public static final int NO_TARGET = -1;

    // 剑阵跟着释放者走（原作卡利亚圆阵的辉剑浮在施法者身周）；偏移同步下去，客户端在 tick 里用同一个公式算位置，不靠 10 tick 一次的位置同步
    // 全零表示不跟随：全零等于浮在施法者体内，没有合理用途；巨剑阵在持有者死亡瞬间触发，走的就是这条
    private static final EntityDataAccessor<Vector3f> HOVER_OFFSET =
            SynchedEntityData.defineId(EntityGlintblades.class, EntityDataSerializers.VECTOR3);

    private float damage = 0;

    // 客户端上是 null，渲染用 getRenderTarget()
    @Nullable
    private Entity target;

    private DamageSource damageSource;

    private float trackingStrength = 0.1f;

    private int maxLifetime = 200;

    private boolean hasHit = false;

    private int faceTargetCounter = 0;

    // 目标死了剑不撤，朝最后已知位置飞完（原作放出去的魔法不会因为目标没了撤回）
    // 不同步：两端各自解析目标，缓存的结果一致，误差最多一个 tick 的目标位移
    private double aimX;
    private double aimY;
    private double aimZ;
    private boolean hasAimPoint = false;

    // 只是兜底，客户端正常每帧自己算朝向；悬浮期一般只有 55~150 tick，5 tick 一次够了
    private static final int FACE_TARGET_INTERVAL = 5;

    public EntityGlintblades(@Nonnull EntityType<? extends EntityGlintblades> type, @Nonnull Level level) {
        super(type, level);
        this.target = null;
        this.setNoGravity(true);
        this.damageSource = level.damageSources().magic();
    }

    public EntityGlintblades(@Nonnull Level level) {
        this(CarianStyleEntity.GLINTBLADES.get(), level);
    }

    public EntityGlintblades(@Nonnull LivingEntity thrower, @Nullable Entity target) {
        super(CarianStyleEntity.GLINTBLADES.get(), thrower, thrower.level());
        this.target = target;
        this.setNoGravity(true);
        this.damageSource = thrower.level().damageSources().magic();
        syncTargetId(target);
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(SHOOTED, false);
        this.entityData.define(DEAD_TICK, 0);
        this.entityData.define(SIZE, 1f);
        this.entityData.define(TARGET_ID, NO_TARGET);
        this.entityData.define(HOVER_OFFSET, new Vector3f());
    }

    public float getDamage() {
        return damage;
    }

    @Nonnull
    public EntityGlintblades setDamage(float damage) {
        this.damage = damage;
        return this;
    }

    public DamageSource getDamageSource() {
        return damageSource;
    }

    @Nonnull
    public EntityGlintblades setDamageSource(DamageSource damageSource) {
        this.damageSource = damageSource;
        return this;
    }

    @Nullable
    public Entity getTarget() {
        return target;
    }

    @Nonnull
    public EntityGlintblades setTarget(@Nullable Entity target) {
        this.target = target;
        syncTargetId(target);
        return this;
    }

    private void syncTargetId(@Nullable Entity target) {
        if (this.level().isClientSide) {
            return;
        }
        this.entityData.set(TARGET_ID, target == null ? NO_TARGET : target.getId());
    }

    @Nullable
    public Entity getRenderTarget() {
        if (this.target != null) {
            return this.target;
        }
        int id = this.entityData.get(TARGET_ID);
        if (id == NO_TARGET) {
            return null;
        }
        return this.level().getEntity(id);
    }

    public boolean isShooted() {
        return this.entityData.get(SHOOTED);
    }

    @Nonnull
    private EntityGlintblades setShooted(boolean shooted) {
        this.entityData.set(SHOOTED, shooted);
        return this;
    }

    public int getDeadTick() {
        return this.entityData.get(DEAD_TICK);
    }

    @Nonnull
    public EntityGlintblades setDeadTick(int tick) {
        this.entityData.set(DEAD_TICK, tick);
        return this;
    }

    public float getSize() {
        return this.entityData.get(SIZE);
    }

    @Nonnull
    public EntityGlintblades setSize(float size) {
        this.entityData.set(SIZE, size);
        return this;
    }

    @Nonnull
    public EntityGlintblades setTrackingStrength(float strength) {
        this.trackingStrength = Math.max(0, Math.min(1, strength));
        return this;
    }

    @Nonnull
    public EntityGlintblades setMaxLifetime(int ticks) {
        this.maxLifetime = ticks;
        return this;
    }

    @Nonnull
    public Vec3 getRenderCenter(float partialTicks) {
        // 用释放者的插值位置和插值 yaw 现算，才和释放者的渲染同相位
        Vec3 anchored = computeAnchorPos(partialTicks);
        Vec3 base = (anchored != null) ? anchored : this.getPosition(partialTicks);
        return base.add(0.0, this.getBbHeight() * 0.5, 0.0);
    }

    // 飞行中取速度方向不直接指向目标：updateTracking 会让速度一直偏向目标，直接指目标看着像剑横着平移
    @Nullable
    public Vec3 getAimDirection(float partialTicks) {
        if (isShooted()) {
            Vec3 motion = this.getDeltaMovement();
            if (motion.lengthSqr() > 1.0e-6) {
                return motion.normalize();
            }
        }
        // 瞄准眼高的 80%，和服务端 calculateDirectionToTarget 一致
        Entity aim = getRenderTarget();
        if (aim != null) {
            Vec3 self = getRenderCenter(partialTicks);
            Vec3 targetPos = aim.getPosition(partialTicks)
                    .add(0.0, aim.getEyeHeight() * 0.8, 0.0);
            Vec3 delta = targetPos.subtract(self);
            if (delta.lengthSqr() > 1.0e-6) {
                return delta.normalize();
            }
        }
        return null;
    }

    public float getChargeProgress() {
        if (isShooted()) {
            return 1f;
        }
        int dead = getDeadTick();
        if (dead <= 0) {
            return 1f;
        }
        return Mth.clamp((float) this.tickCount / (float) dead, 0f, 1f);
    }

    public void shoot(float velocity) {
        refreshAimPoint();
        if (!hasAimPoint) {
            this.discard();
            return;
        }

        setShooted(true);

        Vec3 direction = calculateDirectionToTarget();

        if (direction != null) {
            Vec3 motion = direction.normalize().scale(velocity);
            this.setDeltaMovement(motion);

            this.setYRot((float) (Math.atan2(motion.x, motion.z) * (180D / Math.PI)));
            this.setXRot((float) (Math.atan2(motion.y, Math.sqrt(motion.x * motion.x + motion.z * motion.z)) * (180D / Math.PI)));
        }
    }

    @Nullable
    private Vec3 calculateDirectionToTarget() {
        Entity aim = getRenderTarget();
        if (aim != null && aim.isAlive()) {
            Vec3 targetPos = new Vec3(aim.getX(), aim.getY() + aim.getEyeHeight() * 0.8, aim.getZ());
            Vec3 targetMotion = aim.getDeltaMovement();
            double distance = this.position().distanceTo(targetPos);
            double predictionTime = Math.min(distance * 0.1, 5.0);
            return targetPos.add(targetMotion.scale(predictionTime)).subtract(this.position());
        }
        if (hasAimPoint) {
            return new Vec3(aimX, aimY, aimZ).subtract(this.position());
        }
        return null;
    }

    private void refreshAimPoint() {
        Entity aim = getRenderTarget();
        if (aim != null && aim.isAlive()) {
            this.aimX = aim.getX();
            this.aimY = aim.getY() + aim.getEyeHeight() * 0.8;
            this.aimZ = aim.getZ();
            this.hasAimPoint = true;
        }
    }

    // 延迟发射的攻击剑是到点才新建的，目标已死时它没见过活着的目标，要由附魔把悬浮期记下的位置传进来
    @Nonnull
    public EntityGlintblades setAimPoint(@Nullable Vec3 point) {
        if (point != null) {
            this.aimX = point.x;
            this.aimY = point.y;
            this.aimZ = point.z;
            this.hasAimPoint = true;
        }
        return this;
    }

    @Nullable
    public Vec3 getAimPoint() {
        return hasAimPoint ? new Vec3(aimX, aimY, aimZ) : null;
    }

    // 悬浮期不参与碰撞：剑阵贴着释放者，每 tick 的射线检测会让剑一生成就撞上释放者、立刻销毁
    // 永不命中释放者：Projectile.canHitEntity 默认不排除 owner，等到 onHitEntity 再跳过时剑已经 discard 了
    @Override
    protected boolean canHitEntity(@Nonnull Entity entity) {
        if (!isShooted()) {
            return false;
        }
        if (entity.equals(this.getOwner())) {
            return false;
        }
        return super.canHitEntity(entity);
    }

    @Override
    protected void onHit(@Nonnull HitResult result) {
        super.onHit(result);

        if (hasHit) {
            return;
        }
        hasHit = true;

        extraAction(result);

        if (getSize() > 5) {
            this.level().explode(
                    this.getOwner(),
                    this.getX(),
                    this.getY(),
                    this.getZ(),
                    getSize(),
                    Level.ExplosionInteraction.NONE
            );
        }

        this.discard();
    }

    @Override
    protected void onHitEntity(@Nonnull EntityHitResult result) {
        super.onHitEntity(result);

        if (hasHit) {
            return;
        }

        Entity hitEntity = result.getEntity();
        // 多部位生物（末影龙、一些模组的 BOSS 等）被撞到的是部位实体，它不是 LivingEntity，
        // 伤害要转给本体，否则这一剑什么也不做
        Entity parent = pers.roinflam.carianstyle.platform.Services.platform().partParent(hitEntity);
        if (parent != null) {
            hitEntity = parent;
        }

        if (hitEntity.equals(this.getOwner())) {
            return;
        }

        if (hitEntity instanceof LivingEntity livingTarget) {
            int oldInvulnerableTime = livingTarget.invulnerableTime;
            livingTarget.invulnerableTime = 0;

            boolean damaged = livingTarget.hurt(damageSource, damage);

            // 恢复部分无敌帧（防止其他伤害源立即叠加）
            if (damaged) {
                livingTarget.invulnerableTime = Math.min(oldInvulnerableTime, livingTarget.invulnerableDuration / 2);
            }
        }
    }

    public void extraAction(HitResult result) {
    }

    @Override
    public void tick() {
        super.tick();

        // 放在 isClientSide 判断外面：两端用同一个公式各算各的，跟随不受 updateInterval 影响
        if (!isShooted()) {
            followAnchor();
        }

        refreshAimPoint();

        if (!this.level().isClientSide) {
            if (this.tickCount > maxLifetime) {
                this.discard();
                return;
            }

            if (!hasAimPoint && getRenderTarget() == null) {
                this.discard();
                return;
            }

            if (!isShooted()) {
                faceTargetOnServer();
                if (getDeadTick() > 0 && this.tickCount >= getDeadTick() - 1) {
                    this.discard();
                }
                return;
            }

            if (trackingStrength > 0) {
                updateTracking();
            }
        }
    }

    // 只是兜底：客户端解析不到目标（没加载）时退回同步下来的旋转值，别的模组读旋转也能拿到大致对的值
    // 圆阵一次 9 把、巨剑阵 3 把，人多时逐 tick 算三角函数浪费，所以低频
    private void faceTargetOnServer() {
        if (++faceTargetCounter < FACE_TARGET_INTERVAL) {
            return;
        }
        faceTargetCounter = 0;

        Vec3 direction = calculateDirectionToTarget();
        if (direction == null || direction.lengthSqr() < 1.0e-6) {
            return;
        }
        Vec3 dir = direction.normalize();
        this.setYRot((float) (Math.atan2(dir.x, dir.z) * (180D / Math.PI)));
        this.setXRot((float) (Math.atan2(dir.y, Math.sqrt(dir.x * dir.x + dir.z * dir.z)) * (180D / Math.PI)));
    }

    // 偏移按释放者朝向的右 / 上 / 前解释：剑阵浮在背后要跟着转身，按世界轴的话原地转 180° 剑会跑到脸前挡视线
    // 传 null 或零向量表示不跟随（巨剑阵）；只在服务端调有效，客户端凭同步下来的值自己跟
    @Nonnull
    public EntityGlintblades setHoverAnchor(@Nullable Vec3 offset) {
        if (this.level().isClientSide) {
            return this;
        }
        if (offset == null) {
            this.entityData.set(HOVER_OFFSET, new Vector3f());
        } else {
            this.entityData.set(HOVER_OFFSET, new Vector3f((float) offset.x, (float) offset.y, (float) offset.z));
        }
        return this;
    }

    @Nonnull
    public Vec3 getHoverAnchor() {
        Vector3f v = this.entityData.get(HOVER_OFFSET);
        return new Vec3(v.x(), v.y(), v.z());
    }

    // 释放者死了或卸载了就原地悬停：巨剑阵本来就是这样，施法者中途被打死时剑阵也留在原地把这一轮打完
    private void followAnchor() {
        Vec3 pos = computeAnchorPos(1.0f);
        if (pos == null) {
            return;
        }
        this.setPos(pos.x, pos.y, pos.z);
        // 悬浮期不应有残余速度，否则 ThrowableProjectile 的移动会与本次 setPos 打架
        this.setDeltaMovement(Vec3.ZERO);
    }

    // 渲染时要传真实的 partialTicks：取释放者的 tick 位置会和它的插值渲染差一整个 tick，跑动时剑会抖、转视角一格一格甩
    // tick 里传 1.0 推进逻辑位置
    @Nullable
    private Vec3 computeAnchorPos(float partialTicks) {
        Vector3f offset = this.entityData.get(HOVER_OFFSET);
        if (offset.x() == 0f && offset.y() == 0f && offset.z() == 0f) {
            return null;
        }
        Entity owner = this.getOwner();
        if (owner == null || !owner.isAlive()) {
            return null;
        }

        // Minecraft 的 yaw：0 面向 +Z。前向量 =(-sin, 0, cos)，右向量 =(-cos, 0, -sin)
        float yawRad = (float) Math.toRadians(owner.getViewYRot(partialTicks));
        double sin = Math.sin(yawRad);
        double cos = Math.cos(yawRad);

        double localRight = offset.x();
        double localUp = offset.y();
        double localForward = offset.z();

        Vec3 base = owner.getPosition(partialTicks);
        return new Vec3(
                base.x + (-cos) * localRight + (-sin) * localForward,
                base.y + localUp,
                base.z + (-sin) * localRight + cos * localForward
        );
    }

    private void updateTracking() {
        Vec3 currentMotion = this.getDeltaMovement();
        double currentSpeed = currentMotion.length();

        if (currentSpeed < 0.01) {
            return;
        }

        Vec3 targetDirection = calculateDirectionToTarget();
        if (targetDirection == null) {
            return;
        }

        Vec3 normalizedTarget = targetDirection.normalize();
        Vec3 normalizedCurrent = currentMotion.normalize();

        Vec3 newDirection = normalizedCurrent.lerp(normalizedTarget, trackingStrength);

        this.setDeltaMovement(newDirection.normalize().scale(currentSpeed));

        Vec3 motion = this.getDeltaMovement();
        this.setYRot((float) (Math.atan2(motion.x, motion.z) * (180D / Math.PI)));
        this.setXRot((float) (Math.atan2(motion.y, Math.sqrt(motion.x * motion.x + motion.z * motion.z)) * (180D / Math.PI)));
    }

    @Override
    public void addAdditionalSaveData(@Nonnull CompoundTag compound) {
        super.addAdditionalSaveData(compound);
        compound.putBoolean("shooted", isShooted());
        compound.putInt("deadTick", getDeadTick());
        compound.putFloat("size", getSize());
        compound.putFloat("damage", this.damage);
        compound.putFloat("trackingStrength", this.trackingStrength);
        compound.putInt("maxLifetime", this.maxLifetime);
        compound.putBoolean("hasHit", this.hasHit);
        // targetId 不存档：网络 id 重新载入后会重新分配；target 本来也不存，重进世界后 tick() 里会直接销毁
    }

    @Override
    public void readAdditionalSaveData(@Nonnull CompoundTag compound) {
        super.readAdditionalSaveData(compound);
        setShooted(compound.getBoolean("shooted"));
        setDeadTick(compound.getInt("deadTick"));
        setSize(compound.getFloat("size"));
        this.damage = compound.getFloat("damage");
        this.trackingStrength = compound.getFloat("trackingStrength");
        this.maxLifetime = compound.getInt("maxLifetime");
        this.hasHit = compound.getBoolean("hasHit");
    }
}

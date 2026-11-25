package ru.chsv.leapfrog.mixin;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.chsv.leapfrog.client.PoseAnim;

/**
 * Ставит углы конечностей и головы после ванильной анимации. Если миксин не применился, мод всё равно работает:
 * корпус наклоняется через PoseStack, просто руки и ноги остаются ванильными.
 */
@Mixin(PlayerModel.class)
public class PlayerModelMixin {

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"), require = 0)
    private void chsv$pose(LivingEntity entity, float limbSwing, float limbSwingAmount, float age,
                           float headYaw, float headPitch, CallbackInfo ci) {
        PoseAnim.View v = PoseAnim.current;
        if (PoseAnim.currentId != entity.getId() || v == null || !v.active()) return;

        PlayerModel<?> m = (PlayerModel<?>) (Object) this;
        if (v.headLock()) {
            // V: голова опущена (подбородок к груди), чтобы не получить пяткой в лицо.
            m.head.xRot = v.headBias();
        } else {
            // Остальные позы: голова смотрит туда же, куда игрок, несмотря на наклон корпуса.
            float comp = Mth.wrapDegrees(v.tilt()) * Mth.DEG_TO_RAD;
            m.head.xRot = Mth.clamp(m.head.xRot - comp, -1.25f, 1.0f);
        }

        m.rightArm.xRot = v.armR();
        m.leftArm.xRot = v.armL();
        m.rightLeg.xRot = v.legR();
        m.leftLeg.xRot = v.legL();
        m.rightArm.zRot = v.armZ();
        m.leftArm.zRot = -v.armZ();
        m.rightLeg.zRot = v.legZ();
        m.leftLeg.zRot = -v.legZ();
        m.rightArm.yRot = 0f;
        m.leftArm.yRot = 0f;
        m.rightLeg.yRot = 0f;
        m.leftLeg.yRot = 0f;

        // Второй слой скина копирует позу базового слоя в конце ванильного setupAnim: копируем заново.
        m.hat.copyFrom(m.head);
        m.leftPants.copyFrom(m.leftLeg);
        m.rightPants.copyFrom(m.rightLeg);
        m.leftSleeve.copyFrom(m.leftArm);
        m.rightSleeve.copyFrom(m.rightArm);
        m.jacket.copyFrom(m.body);
    }
}

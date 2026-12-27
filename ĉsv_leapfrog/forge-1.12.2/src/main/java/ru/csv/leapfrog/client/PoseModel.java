package ru.csv.leapfrog.client;

import net.minecraft.client.model.ModelPlayer;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.MathHelper;

/**
 * Модель игрока, которая после ванильной анимации ставит углы конечностей и головы (аналог миксина из версии 1.21.1).
 * Подменяет mainModel у обоих рендеров игрока (обычного и slim), броня и слои копируют углы с неё сами.
 * Если подмена не удалась, мод всё равно работает: корпус наклоняется матрицей, а руки и ноги остаются ванильными.
 */
public class PoseModel extends ModelPlayer {
    private static final float DEG_TO_RAD = (float) (Math.PI / 180.0);

    public PoseModel(float modelSize, boolean smallArms) {
        super(modelSize, smallArms);
    }

    @Override
    public void setRotationAngles(float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw,
                                  float headPitch, float scaleFactor, Entity entityIn) {
        super.setRotationAngles(limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch, scaleFactor, entityIn);
        PoseAnim.View v = PoseAnim.current;
        if (entityIn == null || PoseAnim.currentId != entityIn.getEntityId() || v == null || !v.active) return;

        if (v.headLock) {
            // V: голова опущена (подбородок к груди), чтобы не получить пяткой в лицо.
            bipedHead.rotateAngleX = v.headBias;
        } else {
            // Остальные позы: голова смотрит туда же, куда игрок, несмотря на наклон корпуса.
            float comp = MathHelper.wrapDegrees(v.tilt) * DEG_TO_RAD;
            bipedHead.rotateAngleX = MathHelper.clamp(bipedHead.rotateAngleX - comp, -1.25f, 1.0f);
        }

        bipedRightArm.rotateAngleX = v.armR;
        bipedLeftArm.rotateAngleX = v.armL;
        bipedRightLeg.rotateAngleX = v.legR;
        bipedLeftLeg.rotateAngleX = v.legL;
        bipedRightArm.rotateAngleZ = v.armZ;
        bipedLeftArm.rotateAngleZ = -v.armZ;
        bipedRightLeg.rotateAngleZ = v.legZ;
        bipedLeftLeg.rotateAngleZ = -v.legZ;
        bipedRightArm.rotateAngleY = 0f;
        bipedLeftArm.rotateAngleY = 0f;
        bipedRightLeg.rotateAngleY = 0f;
        bipedLeftLeg.rotateAngleY = 0f;

        // Второй слой скина копирует позу базового слоя в конце ванильного метода: копируем заново.
        copyModelAngles(bipedHead, bipedHeadwear);
        copyModelAngles(bipedLeftLeg, bipedLeftLegwear);
        copyModelAngles(bipedRightLeg, bipedRightLegwear);
        copyModelAngles(bipedLeftArm, bipedLeftArmwear);
        copyModelAngles(bipedRightArm, bipedRightArmwear);
        copyModelAngles(bipedBody, bipedBodyWear);
    }
}

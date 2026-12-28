package ru.csv.leapfrog.client;

import net.minecraft.client.model.ModelBase;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.client.model.ModelPlayer;
import net.minecraft.client.model.ModelRenderer;

/**
 * Часть модели (рука или нога), которая перед отрисовкой ставит угол позы.
 *
 * <p>Ванильная модель каждый кадр сама выставляет углы всех частей, поэтому «выставить заранее» нельзя.
 * Зато её части рисуются уже после этого, и именно здесь мы подправляем угол: так делают моды анимаций на 1.12.2.
 * Подменяем только поля конечностей в уже существующей модели (они публичные), саму модель и рендер игрока не трогаем,
 * поэтому работает вместе с любыми другими модами и слоями (броня, предметы в руках, элитры).
 * Углы остаются записанными в поле, и слой брони, который копирует их с основной модели, повторяет позу.
 */
final class PoseRenderer extends ModelRenderer {
    enum Part {ARM_R, ARM_L, LEG_R, LEG_L}

    private final Part part;

    private PoseRenderer(ModelBase model, ModelRenderer src, Part part) {
        super(model);
        this.part = part;
        // Копия части: те же кубы (список общий), точка вращения, текстура и т. д.
        this.cubeList = src.cubeList;
        this.childModels = src.childModels;
        this.textureWidth = src.textureWidth;
        this.textureHeight = src.textureHeight;
        this.mirror = src.mirror;
        this.showModel = src.showModel;
        this.isHidden = src.isHidden;
        this.rotationPointX = src.rotationPointX;
        this.rotationPointY = src.rotationPointY;
        this.rotationPointZ = src.rotationPointZ;
        this.offsetX = src.offsetX;
        this.offsetY = src.offsetY;
        this.offsetZ = src.offsetZ;
        this.rotateAngleX = src.rotateAngleX;
        this.rotateAngleY = src.rotateAngleY;
        this.rotateAngleZ = src.rotateAngleZ;
    }

    /** Ставим угол позы, если сейчас рисуется игрок в позе (между RenderPlayerEvent.Pre и Post). */
    private void applyPose() {
        PoseAnim.View v = PoseAnim.current;
        if (v == null || !v.active) return;
        switch (part) {
            case ARM_R:
                rotateAngleX = v.armR;
                rotateAngleY = 0f;
                rotateAngleZ = v.armZ;
                break;
            case ARM_L:
                rotateAngleX = v.armL;
                rotateAngleY = 0f;
                rotateAngleZ = -v.armZ;
                break;
            case LEG_R:
                rotateAngleX = v.legR;
                rotateAngleY = 0f;
                rotateAngleZ = v.legZ;
                break;
            default:
                rotateAngleX = v.legL;
                rotateAngleY = 0f;
                rotateAngleZ = -v.legZ;
        }
    }

    @Override
    public void render(float scale) {
        applyPose();
        super.render(scale);
    }

    /** Предмет в руке крепится к руке через postRender: она тоже должна быть в позе. */
    @Override
    public void postRender(float scale) {
        applyPose();
        super.postRender(scale);
    }

    /** Подготовить модель игрока: заменить руки и ноги (и их второй слой) на PoseRenderer. Можно вызывать много раз. */
    static boolean prepare(ModelBiped model) {
        if (model == null) return false;
        if (model.bipedRightArm instanceof PoseRenderer) return true;
        model.bipedRightArm = new PoseRenderer(model, model.bipedRightArm, Part.ARM_R);
        model.bipedLeftArm = new PoseRenderer(model, model.bipedLeftArm, Part.ARM_L);
        model.bipedRightLeg = new PoseRenderer(model, model.bipedRightLeg, Part.LEG_R);
        model.bipedLeftLeg = new PoseRenderer(model, model.bipedLeftLeg, Part.LEG_L);
        if (model instanceof ModelPlayer) {
            ModelPlayer m = (ModelPlayer) model;
            m.bipedRightArmwear = new PoseRenderer(m, m.bipedRightArmwear, Part.ARM_R);
            m.bipedLeftArmwear = new PoseRenderer(m, m.bipedLeftArmwear, Part.ARM_L);
            m.bipedRightLegwear = new PoseRenderer(m, m.bipedRightLegwear, Part.LEG_R);
            m.bipedLeftLegwear = new PoseRenderer(m, m.bipedLeftLegwear, Part.LEG_L);
        }
        return true;
    }
}

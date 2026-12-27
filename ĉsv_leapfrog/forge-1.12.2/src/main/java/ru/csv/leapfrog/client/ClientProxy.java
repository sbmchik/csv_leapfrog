package ru.csv.leapfrog.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.ModelPlayer;
import net.minecraft.client.renderer.entity.RenderLivingBase;
import net.minecraft.client.renderer.entity.RenderPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.relauncher.ReflectionHelper;
import ru.csv.leapfrog.CommonProxy;

import java.util.Map;

/** Клиентская сторона: клавиши, события, интерфейс, подмена модели игрока. */
public class ClientProxy extends CommonProxy {
    @Override
    public void preInit() {
        ClientRegistry.registerKeyBinding(Keys.POSE);
        ClientRegistry.registerKeyBinding(Keys.LEAP);
        ClientRegistry.registerKeyBinding(Keys.QTE);
        ClientRegistry.registerKeyBinding(Keys.REPLAY);
        MinecraftForge.EVENT_BUS.register(new ClientEvents());
        MinecraftForge.EVENT_BUS.register(new LeapHud());
    }

    @Override
    public void init() {
        installPoseModel();
    }

    @Override
    public void runOnClient(Runnable r) {
        Minecraft.getMinecraft().addScheduledTask(r);
    }

    private static final java.util.Set<RenderPlayer> INSTALLED =
            java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<RenderPlayer, Boolean>());

    /** Ранняя попытка (на init рендеры игрока могут быть ещё не созданы: тогда подменим при первой отрисовке). */
    private static void installPoseModel() {
        try {
            Map<String, RenderPlayer> skins = Minecraft.getMinecraft().getRenderManager().getSkinMap();
            if (skins == null) return;
            for (Map.Entry<String, RenderPlayer> e : skins.entrySet()) {
                ensureModel(e.getValue(), "slim".equals(e.getKey()));
            }
        } catch (Throwable t) {
            // не страшно: повторим при первой отрисовке игрока
        }
    }

    /**
     * Подменяем модель рендера игрока на PoseModel (один раз на рендер). Части тела берём у старой модели,
     * чтобы слои, захватившие их при создании (голова под шлем и т. п.), продолжали работать. Если рендер чужой
     * (другой мод уже подменил модель), не трогаем: тогда мод работает, но руки и ноги остаются ванильными.
     * Вызывается и из ClientEvents перед отрисовкой игрока, потому что это самый надёжный момент.
     */
    static void ensureModel(RenderPlayer rp, boolean slim) {
        if (rp == null || INSTALLED.contains(rp)) return;
        INSTALLED.add(rp);
        try {
            if (rp.getMainModel() instanceof PoseModel) return;
            if (rp.getMainModel().getClass() != ModelPlayer.class) {
                net.minecraftforge.fml.common.FMLLog.log.warn("csv_leapfrog: модель игрока уже подменена другим модом ({}), позы без углов рук и ног",
                        rp.getMainModel().getClass().getName());
                return;
            }
            ModelPlayer old = rp.getMainModel();
            PoseModel m = new PoseModel(0.0f, slim);
            m.bipedHead = old.bipedHead;
            m.bipedHeadwear = old.bipedHeadwear;
            m.bipedBody = old.bipedBody;
            m.bipedRightArm = old.bipedRightArm;
            m.bipedLeftArm = old.bipedLeftArm;
            m.bipedRightLeg = old.bipedRightLeg;
            m.bipedLeftLeg = old.bipedLeftLeg;
            m.bipedLeftArmwear = old.bipedLeftArmwear;
            m.bipedRightArmwear = old.bipedRightArmwear;
            m.bipedLeftLegwear = old.bipedLeftLegwear;
            m.bipedRightLegwear = old.bipedRightLegwear;
            m.bipedBodyWear = old.bipedBodyWear;
            ReflectionHelper.setPrivateValue(RenderLivingBase.class, rp, m, "field_77045_g", "mainModel");
            net.minecraftforge.fml.common.FMLLog.log.info("csv_leapfrog: модель игрока подменена ({})", slim ? "slim" : "default");
        } catch (Throwable t) {
            net.minecraftforge.fml.common.FMLLog.log.warn("csv_leapfrog: не удалось подменить модель игрока, углы рук и ног будут ванильными", t);
        }
    }
}

package ru.csv.leapfrog.client;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;

/**
 * «Призрак» игрока для реплея: клиентская копия модели, которую мы двигаем сами по записи.
 * Сам не тикает (ни физики, ни собственной анимации ног), всё ему задаёт {@link Replay}.
 * Скин и слои одежды берутся у настоящего игрока, потому что у призрака другой UUID.
 */
final class GhostPlayer extends EntityOtherPlayerMP {
    private final ResourceLocation skin;
    private final String skinType;

    GhostPlayer(World world, GameProfile profile, ResourceLocation skin, String skinType, byte layers) {
        super(world, profile);
        this.skin = skin;
        this.skinType = skinType;
        this.getDataManager().set(PLAYER_MODEL_FLAG, layers);
        this.onGround = true;
        this.setNoGravity(true);
    }

    /** Слои одежды (куртка, рукава, шляпа и т. д.) настоящего игрока в виде битовой маски. */
    static byte layersOf(AbstractClientPlayer p) {
        return p.getDataManager().get(PLAYER_MODEL_FLAG);
    }

    @Override
    public ResourceLocation getLocationSkin() {
        return skin;
    }

    @Override
    public String getSkinType() {
        return skinType;
    }

    /** Без тика: иначе ванильный игрок каждый тик гасит анимацию ног, которую мы ведём вручную. */
    @Override
    public void onUpdate() {
    }
}

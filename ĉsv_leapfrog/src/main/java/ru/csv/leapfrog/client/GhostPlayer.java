package ru.csv.leapfrog.client;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.resources.PlayerSkin;

/**
 * «Призрак» игрока для реплея: клиентская копия модели, которую мы двигаем сами по записи.
 * Сам не тикает (ни физики, ни собственной анимации ног), всё ему задаёт {@link Replay}.
 * Скин и слои одежды берутся у настоящего игрока, потому что у призрака другой UUID.
 */
final class GhostPlayer extends RemotePlayer {
    private final PlayerSkin skin;

    GhostPlayer(ClientLevel level, GameProfile profile, PlayerSkin skin, byte layers) {
        super(level, profile);
        this.skin = skin;
        this.entityData.set(DATA_PLAYER_MODE_CUSTOMISATION, layers);
        this.setOnGround(true);
        this.setNoGravity(true);
    }

    /** Слои одежды (куртка, рукава, шляпа и т. д.) настоящего игрока в виде битовой маски. */
    static byte layersOf(AbstractClientPlayer p) {
        return p.getEntityData().get(DATA_PLAYER_MODE_CUSTOMISATION);
    }

    @Override
    public PlayerSkin getSkin() {
        return skin;
    }

    /** Без тика: иначе ванильный RemotePlayer каждый тик гасит анимацию ног, которую мы ведём вручную. */
    @Override
    public void tick() {
    }
}

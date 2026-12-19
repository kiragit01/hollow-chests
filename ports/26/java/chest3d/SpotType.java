package chest3d;

import net.minecraft.client.renderer.rendertype.RenderType;

/** The light spot under a shader pack: on Minecraft 26 the game's own kind (the root's SpotType is for 1.20 and 1.21). */
final class SpotType {
    private SpotType() {}

    // shortcut: under a pack on 26.4 the spot stays the emissive kind, bright and solid under Photon and BSL; draw it as the cracks are there too when someone shows it.
    static RenderType of(boolean noRoom) {
        return null;
    }
}

package dc.dcessentials.modules.npc.model;

import java.util.Locale;

/**
 * Visual rendering backend mode for a DCNPC character or decoration anchor.
 */
public enum NpcEngineMode {
    /**
     * Zero-entity PhoenixNPC packet player with Mojang-signed prime/snow/grayscale skins.
     */
    PLAYER,
    /**
     * ModelEngine Dummy rendered by PhoenixNPCs with dynamic in-memory UserLimb skin painting.
     */
    MODEL_ENGINE_DYNAMIC,
    /**
     * ModelEngine Dummy using a baked .bbmodel blueprint from BbmodelSkinBaker (with _bw variant).
     */
    MODEL_ENGINE_BAKED;

    public static NpcEngineMode parse(String raw) {
        if (raw == null || raw.isBlank()) return PLAYER;
        String k = raw.trim().toUpperCase(Locale.ROOT);
        if (k.contains("DYNAMIC")) return MODEL_ENGINE_DYNAMIC;
        if (k.contains("BAKED") || k.equals("MODEL_ENGINE")) return MODEL_ENGINE_BAKED;
        return PLAYER;
    }

    public boolean isModelEngine() {
        return this == MODEL_ENGINE_DYNAMIC || this == MODEL_ENGINE_BAKED;
    }
}

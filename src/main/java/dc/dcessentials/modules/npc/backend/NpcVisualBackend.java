package dc.dcessentials.modules.npc.backend;

import dc.dcessentials.modules.npc.model.NpcAnchorSpec;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.function.Consumer;

/**
 * Engine abstraction decoupling DCNPC storyline, setup, and animation systems
 * from underlying packet/entity NPC plugins (PhoenixNPCs 1.6.1+).
 */
public interface NpcVisualBackend {

    record SignedSkinVariant(String primeVal, String primeSig, String snowVal, String snowSig, String bwVal, String bwSig) {
        public static final SignedSkinVariant EMPTY = new SignedSkinVariant("", "", "", "", "", "");
    }

    boolean isAvailable();

    void registerHooks();

    void unregisterHooks();

    /**
     * Creates or updates a persistent zero-entity packet NPC anchor in PhoenixNPCs.
     */
    boolean upsertAnchor(NpcAnchorSpec spec, String displayName, String groupName, SignedSkinVariant skin, String indicatorSymbol, String indicatorCond);

    /**
     * Deletes a persistent NPC anchor cleanly if present.
     */
    boolean removeAnchor(String anchorId);

    /**
     * Checks whether an anchor with this ID currently exists and is enabled.
     */
    boolean hasAnchor(String anchorId);

    /**
     * Resolves the current world location of a managed anchor.
     */
    Location getAnchorLocation(String anchorId);

    /**
     * Re-evaluates per-player visibility conditions and overhead quest indicators.
     */
    void syncPlayerView(Player player);

    /**
     * Pops an interaction-only overhead speech bubble visible strictly to one player.
     */
    boolean speak(String anchorId, Player player, String formattedLines, int durationSeconds);

    /**
     * Spawns an isolated per-player packet walker NPC using PhoenixNPCs temporary API
     * so chapter-completion transitions animate smoothly without skin flicker or leakage.
     */
    void spawnWalkTransition(
            Player viewer,
            String walkKey,
            String displayName,
            Location start,
            Location destination,
            String skinVal,
            String skinSig,
            Runnable onArrival
    );

    /**
     * Purges all DCNPC-managed persistent anchors cleanly during reset/re-migration.
     */
    int purgeManagedAnchors();

    /**
     * Registers a custom click callback invoked strictly on player interaction.
     */
    void setInteractionCallback(InteractionHandler callback);

    @FunctionalInterface
    interface InteractionHandler {
        void onInteract(Player player, String anchorId, boolean leftClick);
    }

    @FunctionalInterface
    interface ConditionEvaluator {
        boolean test(Player player, String ruleExpr);
    }

    void setConditionEvaluator(ConditionEvaluator evaluator);
}

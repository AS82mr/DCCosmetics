package dc.dcessentials.modules.items.util;

import org.bukkit.Bukkit;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class FontImageUtil {

    private static final Map<String, String> UNICODE_MAP = new HashMap<>();
    private static final Map<String, String> GLYPH_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, String> LIVE_IA_CACHE = new ConcurrentHashMap<>();
    private static volatile boolean iaReflectionResolved = false;
    private static volatile Constructor<?> iaWrapperCtor = null;
    private static volatile Method iaGetStringMethod = null;
    private static volatile Method iaReplaceMethod = null;

    static {
        // Direct ItemsAdder Unicode glyph mappings from default.json
        UNICODE_MAP.put("item", "\ue001");
        UNICODE_MAP.put("ingredient", "\ue001");
        UNICODE_MAP.put("currency", "\ue002");
        UNICODE_MAP.put("block", "\ue003");
        UNICODE_MAP.put("furniture", "\ue004");
        UNICODE_MAP.put("armor", "\ue005");
        UNICODE_MAP.put("hat", "\ue006");
        UNICODE_MAP.put("cosmetic", "\ue007");
        UNICODE_MAP.put("weapon", "\ue008");
        UNICODE_MAP.put("food", "\ue009");
        UNICODE_MAP.put("tool", "\ue00a");
        UNICODE_MAP.put("other", "\ue00b");
        UNICODE_MAP.put("common", "\ue00c");
        UNICODE_MAP.put("uncommon", "\ue00d");
        UNICODE_MAP.put("rare", "\ue00e");
        UNICODE_MAP.put("epic", "\ue00f");
        UNICODE_MAP.put("legendary", "\ue010");
        UNICODE_MAP.put("mastery", "\ue011");
        UNICODE_MAP.put("artifact", "\ue011");
        UNICODE_MAP.put("mythic", "\ue011");
        UNICODE_MAP.put("transcendent", "\ue011");
        UNICODE_MAP.put("pet", "\ue012");
        UNICODE_MAP.put("accessory", "\ue013");
        UNICODE_MAP.put("decoration", "\ue014");
        UNICODE_MAP.put("guilds", "\ue004");
        UNICODE_MAP.put("casino", "\ue001");
        UNICODE_MAP.put("amulet", "\ue06c");
        UNICODE_MAP.put("cloak", "\ue06d");
        UNICODE_MAP.put("gloves", "\ue06e");
        UNICODE_MAP.put("keystone", "\ue06f");

        // Universal Dragoncote Segmented Progress Bars & UI Micro-Badges
        UNICODE_MAP.put("dc_bar_full", "\ue070");
        UNICODE_MAP.put("dc_bar_half", "\ue071");
        UNICODE_MAP.put("dc_bar_empty", "\ue072");
        UNICODE_MAP.put("dc_bar_max", "\ue073");
        UNICODE_MAP.put("rng_bar_full", "\ue074");
        UNICODE_MAP.put("rng_bar_half", "\ue075");
        UNICODE_MAP.put("rng_bar_empty", "\ue076");
        UNICODE_MAP.put("rng_bar_max", "\ue077");
        UNICODE_MAP.put("pity_bar_full", "\ue078");
        UNICODE_MAP.put("pity_bar_half", "\ue079");
        UNICODE_MAP.put("pity_bar_empty", "\ue07a");
        UNICODE_MAP.put("pity_bar_ready", "\ue07b");
        UNICODE_MAP.put("vault_unlocked", "\ue07c");
        UNICODE_MAP.put("vault_locked", "\ue07d");
        UNICODE_MAP.put("stat_offense", "\ue07e");
        UNICODE_MAP.put("stat_defense", "\ue07f");
        UNICODE_MAP.put("stat_utility", "\ue080");
        UNICODE_MAP.put("stat_wisdom", "\ue081");
        UNICODE_MAP.put("taming_bond", "\ue082");
        UNICODE_MAP.put("cost_efficiency", "\ue083");
        UNICODE_MAP.put("heat_shield", "\ue084");
        UNICODE_MAP.put("drop_pity", "\ue085");

        // Chromatic Progression Bar Ramp (s0 crimson -> s9 turquoise) & Dynamic Functional Lore Tags
        UNICODE_MAP.put("prog_empty", "\ue086");
        UNICODE_MAP.put("prog_max", "\ue087");
        for (int i = 0; i < 10; i++) {
            UNICODE_MAP.put("prog_s" + i + "_full", String.valueOf((char) (0xE088 + (i * 2))));
            UNICODE_MAP.put("prog_s" + i + "_half", String.valueOf((char) (0xE089 + (i * 2))));
        }
        String[] extraTags = {
                "state_charged", "state_low", "state_overload", "state_parked",
                "state_surging", "state_ready", "state_capped", "state_active", "state_locked",
                "tier_recruit", "tier_initiate", "tier_operative", "tier_agent", "tier_specialist",
                "tier_pathfinder", "tier_vanguard", "tier_chrono", "tier_enforcer", "tier_sovereign",
                "tier_executioner", "tier_ascendant", "tier_harbinger", "tier_paradox"
        };
        for (int i = 0; i < extraTags.length; i++) {
            UNICODE_MAP.put(extraTags[i], String.valueOf((char) (0xE09C + i)));
        }

        // Phase 3 B&W Memory Rift & 8-Piece Jigsaw Glyphs
        UNICODE_MAP.put("mem_haze_left", "§8§l«§7§o");
        UNICODE_MAP.put("mem_haze_right", "§8§l»");
        UNICODE_MAP.put("mem_piece_unlocked", "§d✦");
        UNICODE_MAP.put("mem_piece_locked", "§8◇");
        UNICODE_MAP.put("mem_rift_badge", "§5❖");

        // Hexagonal Socket Frame & Architectural Divider Font Glyphs (0xE200-0xE20A)
        UNICODE_MAP.put("socket_hex_empty", "\ue200");
        UNICODE_MAP.put("socket_hex_common", "\ue201");
        UNICODE_MAP.put("hr_cap_left", "\ue202");
        UNICODE_MAP.put("hr_seg", "\ue203");
        UNICODE_MAP.put("hr_center", "\ue204");
        UNICODE_MAP.put("hr_cap_right", "\ue205");
        UNICODE_MAP.put("socket_hex_uncommon", "\ue206");
        UNICODE_MAP.put("socket_hex_rare", "\ue207");
        UNICODE_MAP.put("socket_hex_epic", "\ue208");
        UNICODE_MAP.put("socket_hex_legendary", "\ue209");
        UNICODE_MAP.put("socket_hex_mastery", "\ue20a");

        // DCNPC v2 ItemsAdder Speech Bubble Kit (dcbubbles namespace, 0xE300-0xE31B)
        String[] bubbleThemes = {"rebellion", "casino", "blackmarket", "empire", "abyssal"};
        int bubbleCode = 0xE300;
        for (String theme : bubbleThemes) {
            UNICODE_MAP.put("badge_" + theme, String.valueOf((char) bubbleCode++));
            UNICODE_MAP.put("wing_l_" + theme, String.valueOf((char) bubbleCode++));
            UNICODE_MAP.put("wing_r_" + theme, String.valueOf((char) bubbleCode++));
            UNICODE_MAP.put("tail_" + theme, String.valueOf((char) bubbleCode++));
        }
        String[] questGlyphs = {"quest_avail", "quest_active", "quest_ready", "quest_side", "quest_memory",
                "pill_cap_l", "pill_seg", "pill_cap_r",
                "sci_track", "sci_travel", "sci_dossier", "sci_claim", "sci_continue", "sci_service",
                "sci_choice_1", "sci_choice_2", "sci_choice_3", "sci_choice_4",
                "sci_tag_tactical", "sci_tag_bold", "sci_tag_credits", "sci_tag_locked"};
        for (String qg : questGlyphs) {
            UNICODE_MAP.put(qg, String.valueOf((char) bubbleCode++));
        }

        // Custom sci-fi textured speech-bubble & interactive question-bubble panels (0xE330-0xE33F)
        int panelCode = 0xE330;
        for (String theme : bubbleThemes) {
            UNICODE_MAP.put("bubble_bg_" + theme + "_1", String.valueOf((char) panelCode++));
            UNICODE_MAP.put("bubble_bg_" + theme + "_2", String.valueOf((char) panelCode++));
        }
        String[] choicePanels = {"tactical", "bold", "credits", "default", "locked", "hover"};
        for (String cp : choicePanels) {
            UNICODE_MAP.put("choice_bg_" + cp, String.valueOf((char) panelCode++));
        }

        // Location & World Speech Bubble Extensions + Dragoncote Font Logo (0xE340-0xE35E)
        String[] extThemes = {"slums", "club", "bw", "snow", "main"};
        int extCode = 0xE340;
        for (String theme : extThemes) {
            UNICODE_MAP.put("badge_" + theme, String.valueOf((char) extCode++));
            UNICODE_MAP.put("wing_l_" + theme, String.valueOf((char) extCode++));
            UNICODE_MAP.put("wing_r_" + theme, String.valueOf((char) extCode++));
            UNICODE_MAP.put("tail_" + theme, String.valueOf((char) extCode++));
        }
        for (String theme : extThemes) {
            UNICODE_MAP.put("bubble_bg_" + theme + "_1", String.valueOf((char) extCode++));
            UNICODE_MAP.put("bubble_bg_" + theme + "_2", String.valueOf((char) extCode++));
        }
        UNICODE_MAP.put("dc_logo", String.valueOf((char) extCode)); // 0xE35E
    }

    /**
     * Resolves a font-image glyph character without injecting white color/reset wrappers,
     * allowing callers to tint grayscale bitmap sprites with dynamic hex colors.
     */
    public static String rawTag(String name) {
        String g = getGlyph(name);
        if (g == null || g.isEmpty() || g.startsWith(":")) {
            return "";
        }
        return g;
    }

    /**
     * Encodes an exact pixel cursor shift using the lztooltips space provider (\uE220-\uE227).
     */
    public static String pixelShift(int pixels) {
        if (pixels == 0) return "";
        StringBuilder sb = new StringBuilder();
        int rem = pixels;
        if (rem < 0) {
            int[] negVals = {16, 8, 4, 2, 1};
            char[] negChars = {'\ue224', '\ue223', '\ue222', '\ue221', '\ue220'};
            rem = -rem;
            for (int i = 0; i < negVals.length; i++) {
                while (rem >= negVals[i]) {
                    sb.append(negChars[i]);
                    rem -= negVals[i];
                }
            }
        } else {
            int[] posVals = {8, 4, 2, 1};
            char[] posChars = {'\ue228', '\ue227', '\ue226', '\ue225'};
            for (int i = 0; i < posVals.length; i++) {
                while (rem >= posVals[i]) {
                    sb.append(posChars[i]);
                    rem -= posVals[i];
                }
            }
        }
        return sb.toString();
    }

    /**
     * Builds a seamless straight dual-rail architectural divider using grayscale bitmap glyphs
     * stitched with -1px negative spaces and tinted smoothly across a hex gradient.
     */
    public static String buildGradientDivider(String startHex, String endHex, String centerHex, int sideSegments) {
        String leftCap = rawTag("hr_cap_left");
        String seg = rawTag("hr_seg");
        String center = rawTag("hr_center");
        String rightCap = rawTag("hr_cap_right");
        if (leftCap.isEmpty() || seg.isEmpty() || center.isEmpty() || rightCap.isEmpty()) {
            return "&8&m--------------------------------";
        }

        int sides = Math.max(4, Math.min(20, sideSegments));
        int[] c1 = parseHexRgb(startHex, new int[]{128, 128, 128});
        int[] c2 = parseHexRgb(endHex, c1);
        boolean hasExplicitCenter = centerHex != null && !centerHex.isBlank();
        int[] cCenter = hasExplicitCenter ? parseHexRgb(centerHex, c1) : lerpRgb(c1, c2, 0.5);

        int totalParts = 3 + (sides * 2);
        String stitch = pixelShift(-1);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < totalParts; i++) {
            String glyph;
            int[] rgb;
            if (i == 0) {
                glyph = leftCap;
                rgb = c1;
            } else if (i == totalParts - 1) {
                glyph = rightCap;
                rgb = c2;
            } else if (i == sides + 1) {
                glyph = center;
                rgb = cCenter;
            } else {
                glyph = seg;
                double t = (double) i / (totalParts - 1);
                rgb = lerpRgb(c1, c2, t);
            }
            if (i > 0) {
                sb.append(stitch);
            }
            sb.append(String.format(Locale.ROOT, "&#%02X%02X%02X", rgb[0], rgb[1], rgb[2])).append(glyph);
        }
        return sb.append("&r").toString();
    }

    private static int[] parseHexRgb(String raw, int[] fallback) {
        if (raw == null) return fallback;
        String clean = raw.replace("<", "").replace(">", "").replace("&", "").replace("#", "").trim();
        if (clean.length() != 6) return fallback;
        try {
            return new int[]{
                    Integer.parseInt(clean.substring(0, 2), 16),
                    Integer.parseInt(clean.substring(2, 4), 16),
                    Integer.parseInt(clean.substring(4, 6), 16)
            };
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static int[] lerpRgb(int[] a, int[] b, double t) {
        double clamped = Math.max(0.0, Math.min(1.0, t));
        return new int[]{
                (int) Math.round(a[0] + (b[0] - a[0]) * clamped),
                (int) Math.round(a[1] + (b[1] - a[1]) * clamped),
                (int) Math.round(a[2] + (b[2] - a[2]) * clamped)
        };
    }

    /**
     * Wraps a font-image badge in pure white + reset formatting so it never inherits
     * italic styling or bleeds neighboring hex colors.
     */
    /**
     * Resolves a font-image glyph ONLY if ItemsAdder currently has it loaded (prevents
     * broken tofu boxes before /iazip builds newly added PNGs, without caching misses).
     */
    public static String liveIaTag(String name) {
        if (name == null || name.isBlank()) return "";
        String lower = name.toLowerCase(Locale.ROOT).trim();
        String explicitNs = lower.startsWith("dcbubbles:") ? "dcbubbles:"
                : (lower.startsWith("lztooltips:") ? "lztooltips:" : null);
        String clean = lower.replace("lztooltips:", "").replace("dcbubbles:", "").replace(":", "").trim();
        String cached = LIVE_IA_CACHE.get(clean);
        if (cached != null && !cached.isEmpty() && !cached.startsWith(":")) {
            return "§r§f" + cached + "§r";
        }
        ensureIaReflection();
        if (iaWrapperCtor != null && iaGetStringMethod != null) {
            String[] tryNs = explicitNs != null
                    ? new String[]{explicitNs + clean}
                    : new String[]{"dcbubbles:" + clean, "lztooltips:" + clean};
            for (String fullId : tryNs) {
                try {
                    Object wrapper = iaWrapperCtor.newInstance(fullId);
                    String res = (String) iaGetStringMethod.invoke(wrapper);
                    if (res != null && !res.isEmpty() && !res.startsWith(":")) {
                        LIVE_IA_CACHE.put(clean, res);
                        return "§r§f" + res + "§r";
                    }
                } catch (Throwable ignored) {}
            }
        }
        return "";
    }

    /**
     * Resolves the inline Dragoncote dragon logo font icon if live in ItemsAdder,
     * falling back cleanly to crisp cyan "DC" text before the pack rebuilds.
     */
    public static String dcLogoTag() {
        String live = liveIaTag("dc_logo");
        return !live.isEmpty() ? live : "&#0CBF93DC";
    }

    public static String tag(String name) {
        String g = getGlyph(name);
        if (g == null || g.isEmpty() || g.startsWith(":")) {
            return "";
        }
        return "§r§f" + g + "§r";
    }

    /**
     * Resolves the dynamic Operative Clearance Tier plate sprite for a given Clearance level.
     */
    public static String clearanceTag(int level) {
        dc.dcessentials.modules.clearance.ClearanceBracket bracket =
                dc.dcessentials.modules.clearance.ClearanceBracket.fromLevel(level);
        String key = switch (bracket) {
            case RECRUIT -> "tier_recruit";
            case INITIATE -> "tier_initiate";
            case OPERATIVE -> "tier_operative";
            case AGENT -> "tier_agent";
            case SPECIALIST -> "tier_specialist";
            case PATHFINDER -> "tier_pathfinder";
            case VANGUARD -> "tier_vanguard";
            case CHRONO_AGENT -> "tier_chrono";
            case ENFORCER -> "tier_enforcer";
            case SOVEREIGN -> "tier_sovereign";
            case EXECUTIONER -> "tier_executioner";
            case ASCENDANT -> "tier_ascendant";
            case HARBINGER -> "tier_harbinger";
            case PARADOX -> "tier_paradox";
        };
        return tag(key);
    }

    /**
     * Builds a chromatic progression bar (Crimson Red -> Orange -> Yellow -> Mint -> Turquoise)
     * across N segments using lztooltips bitmap glyphs, always wrapped cleanly in white non-tinted formatting.
     */
    public static String buildSegmentedBar(String barPrefix, double ratio, int segments) {
        double clamped = Math.max(0.0, Math.min(1.0, ratio));
        int count = Math.max(1, segments);
        String prefix = (barPrefix == null || barPrefix.isBlank()) ? "prog_bar" : barPrefix.trim();

        // Keep explicit skill_bar compatible with Adapt sprites if specifically requested
        if (prefix.equals("skill_bar")) {
            if (clamped >= 0.999) {
                return "§r§f" + getGlyph("skill_bar_max").repeat(count) + "§r";
            }
            double fillSegments = clamped * count;
            String fullGlyph = getGlyph("skill_bar_full");
            String halfGlyph = getGlyph("skill_bar_half");
            String emptyGlyph = getGlyph("skill_bar_empty");
            StringBuilder sb = new StringBuilder("§r§f");
            for (int i = 0; i < count; i++) {
                double rem = fillSegments - i;
                sb.append(rem >= 0.75 ? fullGlyph : (rem >= 0.25 ? halfGlyph : emptyGlyph));
            }
            return sb.append("§r").toString();
        }

        // Dynamic chromatic progression spectrum (s0 Crimson -> s9 Turquoise)
        if (clamped >= 0.999) {
            StringBuilder sb = new StringBuilder("§r§f");
            for (int i = 0; i < count; i++) {
                int step = count == 1 ? 9 : (int) Math.round((i * 9.0) / (count - 1));
                sb.append(getGlyph("prog_s" + step + "_full"));
            }
            return sb.append("§r").toString();
        }

        double fillSegments = clamped * count;
        String emptyGlyph = getGlyph("prog_empty");
        StringBuilder sb = new StringBuilder("§r§f");
        for (int i = 0; i < count; i++) {
            int step = count == 1 ? 9 : (int) Math.round((i * 9.0) / (count - 1));
            double rem = fillSegments - i;
            if (rem >= 0.75) {
                sb.append(getGlyph("prog_s" + step + "_full"));
            } else if (rem >= 0.25) {
                sb.append(getGlyph("prog_s" + step + "_half"));
            } else {
                sb.append(emptyGlyph);
            }
        }
        return sb.append("§r").toString();
    }

    /**
     * Builds an inverted thermal gauge (Turquoise -> Yellow -> Orange -> Crimson) for Heat meters.
     */
    public static String buildHeatBar(double ratio, int segments) {
        double clamped = Math.max(0.0, Math.min(1.0, ratio));
        int count = Math.max(1, segments);
        double fillSegments = clamped * count;
        String emptyGlyph = getGlyph("prog_empty");
        StringBuilder sb = new StringBuilder("§r§f");
        for (int i = 0; i < count; i++) {
            int step = count == 1 ? 0 : (9 - (int) Math.round((i * 9.0) / (count - 1)));
            double rem = fillSegments - i;
            if (rem >= 0.75) {
                sb.append(getGlyph("prog_s" + step + "_full"));
            } else if (rem >= 0.25) {
                sb.append(getGlyph("prog_s" + step + "_half"));
            } else {
                sb.append(emptyGlyph);
            }
        }
        return sb.append("§r").toString();
    }

    public static void clearCache() {
        GLYPH_CACHE.clear();
        LIVE_IA_CACHE.clear();
        iaReflectionResolved = false;
        dc.dcessentials.modules.hud.EclipseHudService.clearDynamicBarCache();
    }

    private static void ensureIaReflection() {
        if (iaReflectionResolved) return;
        try {
            Class<?> clazz = Class.forName("dev.lone.itemsadder.api.FontImages.FontImageWrapper");
            iaWrapperCtor = clazz.getConstructor(String.class);
            iaGetStringMethod = clazz.getMethod("getString");
            iaReplaceMethod = clazz.getMethod("replaceFontImages", String.class);
        } catch (Throwable ignored) {
            iaWrapperCtor = null;
            iaGetStringMethod = null;
            iaReplaceMethod = null;
        }
        iaReflectionResolved = true;
    }

    public static String getGlyph(String name) {
        if (name == null) return "";
        String lower = name.toLowerCase(Locale.ROOT).trim();
        String explicitNs = lower.startsWith("dcbubbles:") ? "dcbubbles:"
                : (lower.startsWith("lztooltips:") ? "lztooltips:" : null);
        String clean = lower.replace("lztooltips:", "").replace("dcbubbles:", "").replace(":", "").trim();
        String cached = GLYPH_CACHE.get(clean);
        if (cached != null) return cached;

        ensureIaReflection();
        // 1. Try ItemsAdder FontImageWrapper API via cached reflection
        if (iaWrapperCtor != null && iaGetStringMethod != null) {
            String[] tryNamespaces = explicitNs != null
                    ? new String[]{explicitNs + clean}
                    : new String[]{"lztooltips:" + clean, "dcbubbles:" + clean};
            for (String fullId : tryNamespaces) {
                try {
                    Object wrapper = iaWrapperCtor.newInstance(fullId);
                    String result = (String) iaGetStringMethod.invoke(wrapper);
                    if (result != null && !result.isEmpty() && !result.startsWith(":")) {
                        GLYPH_CACHE.put(clean, result);
                        return result;
                    }
                } catch (Throwable ignored) {}
            }
        }

        // 2. Direct Unicode fallback
        String fallback = UNICODE_MAP.getOrDefault(clean, UNICODE_MAP.getOrDefault(lower, ":" + clean + ":"));
        if (!fallback.startsWith(":")) {
            GLYPH_CACHE.put(clean, fallback);
        }
        return fallback;
    }

    public static String replaceFontImages(String text) {
        if (text == null || text.isEmpty()) return text;

        ensureIaReflection();
        // Try ItemsAdder global replacer first if active
        if (iaReplaceMethod != null) {
            try {
                text = (String) iaReplaceMethod.invoke(null, text);
            } catch (Throwable ignored) {
            }
        }

        // Fallback: replace known :lztooltips:xyz:, :dcbubbles:xyz:, or :xyz: tags with Unicode glyphs
        for (Map.Entry<String, String> entry : UNICODE_MAP.entrySet()) {
            String key = entry.getKey();
            String glyph = entry.getValue();
            text = text.replace(":lztooltips:" + key + ":", glyph);
            text = text.replace(":dcbubbles:" + key + ":", glyph);
            text = text.replace(":" + key + ":", glyph);
        }

        return text;
    }
}

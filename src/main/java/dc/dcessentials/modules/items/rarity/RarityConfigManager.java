package dc.dcessentials.modules.items.rarity;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.modules.items.model.ItemRarity;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.*;

public class RarityConfigManager {

    public static class RarityFormat {
        private final String nameColor;
        private final String bracketColor;
        private final String emptyBracketColor;
        private final String bracketLeft;
        private final String bracketRight;
        private final String tag;
        private final String divider;
        private final String tooltipStyle;
        private final List<String> header;
        private final List<String> footer;
        private final String dividerStart;
        private final String dividerEnd;
        private final String dividerCenter;
        private final int dividerSegments;
        private final boolean dividerAutoWidth;

        public RarityFormat(String nameColor, String bracketColor, String emptyBracketColor,
                            String bracketLeft, String bracketRight,
                            String tag, String divider, String tooltipStyle,
                            List<String> header, List<String> footer) {
            this(nameColor, bracketColor, emptyBracketColor, bracketLeft, bracketRight, tag, divider, tooltipStyle,
                    header, footer, "#808080", "#A0A0A0", "", 10, true);
        }

        public RarityFormat(String nameColor, String bracketColor, String emptyBracketColor,
                            String bracketLeft, String bracketRight,
                            String tag, String divider, String tooltipStyle,
                            List<String> header, List<String> footer,
                            String dividerStart, String dividerEnd, String dividerCenter,
                            int dividerSegments, boolean dividerAutoWidth) {
            this.nameColor = nameColor;
            this.bracketColor = bracketColor;
            this.emptyBracketColor = emptyBracketColor != null ? emptyBracketColor : "&8";
            this.bracketLeft = bracketLeft != null ? bracketLeft : "[";
            this.bracketRight = bracketRight != null ? bracketRight : "]";
            this.tag = tag;
            this.divider = divider;
            this.tooltipStyle = tooltipStyle;
            this.header = header != null ? header : Collections.emptyList();
            this.footer = footer != null ? footer : Collections.emptyList();
            this.dividerStart = dividerStart != null ? dividerStart : "#808080";
            this.dividerEnd = dividerEnd != null ? dividerEnd : this.dividerStart;
            this.dividerCenter = dividerCenter != null ? dividerCenter : "";
            this.dividerSegments = Math.max(4, Math.min(20, dividerSegments));
            this.dividerAutoWidth = dividerAutoWidth;
        }

        public String getNameColor() { return nameColor; }
        public String getBracketColor() { return bracketColor; }
        public String getEmptyBracketColor() { return emptyBracketColor; }
        public String getBracketLeft() { return bracketLeft; }
        public String getBracketRight() { return bracketRight; }
        public String getTag() { return tag; }
        public String getDivider() { return divider; }
        public String getTooltipStyle() { return tooltipStyle; }
        public List<String> getHeader() { return header; }
        public List<String> getFooter() { return footer; }
        public String getDividerStart() { return dividerStart; }
        public String getDividerEnd() { return dividerEnd; }
        public String getDividerCenter() { return dividerCenter; }
        public int getDividerSegments() { return dividerSegments; }
        public boolean isDividerAutoWidth() { return dividerAutoWidth; }

        /** Renders a custom bitmap font gradient divider bar using configured stops. */
        public String buildFontDivider(int sideSegments) {
            int segs = sideSegments > 0 ? sideSegments : this.dividerSegments;
            return dc.dcessentials.modules.items.util.FontImageUtil.buildGradientDivider(
                    dividerStart, dividerEnd, dividerCenter, segs);
        }
    }

    private static final Map<ItemRarity, RarityFormat> formats = new EnumMap<>(ItemRarity.class);

    public static void load() {
        File file = new File(DCCosmetics.getInstance().getDataFolder(), "rarities.yml");
        if (!file.exists()) {
            try {
                file.getParentFile().mkdirs();
                try (InputStream in = DCCosmetics.getInstance().getResource("rarities.yml")) {
                    if (in != null) {
                        Files.copy(in, file.toPath());
                    }
                }
            } catch (Exception e) {
                DCCosmetics.getInstance().getLogger().warning("[DCEssentials] Could not save default rarities.yml: " + e.getMessage());
            }
        }

        YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        formats.clear();

        for (ItemRarity rarity : ItemRarity.values()) {
            String sectionKey = rarity.name().toLowerCase();
            String nameColor = config.getString(sectionKey + ".name_color", rarity.getColor());
            String bracketColor = config.getString(sectionKey + ".bracket_color", getDefaultBracketColor(rarity));
            String emptyBracketColor = config.getString(sectionKey + ".empty_bracket_color", "&8");
            String bracketLeft = config.getString(sectionKey + ".bracket_left", "");
            String bracketRight = config.getString(sectionKey + ".bracket_right", "");
            String tag = config.getString(sectionKey + ".tag", ":lztooltips:" + sectionKey + ":");
            String style = config.getString(sectionKey + ".tooltip_style", rarity.getTooltipStyle());

            String[] defGrad = getDefaultGradient(rarity);
            String dStart = config.getString(sectionKey + ".divider_gradient.start", defGrad[0]);
            String dEnd = config.getString(sectionKey + ".divider_gradient.end", defGrad[1]);
            String dCenter = config.getString(sectionKey + ".divider_gradient.center", defGrad[2]);
            int dSegs = config.getInt(sectionKey + ".divider_gradient.segments", 10);
            boolean dAuto = config.getBoolean(sectionKey + ".divider_gradient.auto_width", true);

            String divider = config.getString(sectionKey + ".divider", "");
            if (divider.isBlank() || divider.contains("&l&n&m_")) {
                divider = dc.dcessentials.modules.items.util.FontImageUtil.buildGradientDivider(dStart, dEnd, dCenter, dSegs);
            }

            List<String> rawHeader = config.getStringList(sectionKey + ".header");
            List<String> rawFooter = config.getStringList(sectionKey + ".footer");
            List<String> header = sanitizeDividerLines(rawHeader, dStart, dEnd, dCenter, dSegs);
            List<String> footer = sanitizeDividerLines(rawFooter, dStart, dEnd, dCenter, dSegs);

            formats.put(rarity, new RarityFormat(nameColor, bracketColor, emptyBracketColor, bracketLeft, bracketRight,
                    tag, divider, style, header, footer, dStart, dEnd, dCenter, dSegs, dAuto));
        }
    }

    private static List<String> sanitizeDividerLines(List<String> lines, String start, String end, String center, int segs) {
        if (lines == null || lines.isEmpty()) return Collections.emptyList();
        List<String> out = new ArrayList<>(lines.size());
        for (String line : lines) {
            if (line == null) continue;
            if (line.contains("&l&n&m_") || line.trim().equalsIgnoreCase(":font_divider:")) {
                out.add(":font_divider:");
            } else {
                out.add(line);
            }
        }
        return out;
    }

    public static RarityFormat getFormat(ItemRarity rarity) {
        if (rarity == null) rarity = ItemRarity.COMMON;
        RarityFormat f = formats.get(rarity);
        if (f == null) {
            String[] defGrad = getDefaultGradient(rarity);
            return new RarityFormat(rarity.getColor(), getDefaultBracketColor(rarity), "&8", "", "",
                    ":lztooltips:" + rarity.name().toLowerCase() + ":",
                    getDefaultDivider(rarity), rarity.getTooltipStyle(), Collections.emptyList(), Collections.emptyList(),
                    defGrad[0], defGrad[1], defGrad[2], 10, true);
        }
        return f;
    }

    public static String getDefaultBracketColor(ItemRarity rarity) {
        if (rarity == null) return "&#9CA3AF";
        return switch (rarity) {
            case COMMON -> "&#9CA3AF";
            case UNCOMMON -> "&#55FF55";
            case RARE -> "&#0098FF";
            case EPIC -> "&#A855F7";
            case LEGENDARY -> "&#FFD700";
            case MASTERY -> "&#FF5555";
        };
    }

    public static String[] getDefaultGradient(ItemRarity rarity) {
        if (rarity == null) return new String[]{"#808080", "#55FF55", "#C8FACC"};
        return switch (rarity) {
            case COMMON -> new String[]{"#808080", "#55FF55", "#C8FACC"};
            case UNCOMMON -> new String[]{"#55FF55", "#0098FF", "#B8FFEE"};
            case RARE -> new String[]{"#0098FF", "#8A00FF", "#C4B5FD"};
            case EPIC -> new String[]{"#8A00FF", "#FFD700", "#FEF08A"};
            case LEGENDARY -> new String[]{"#FFD700", "#FF5555", "#FFF3B0"};
            case MASTERY -> new String[]{"#FF5555", "#451A1A", "#FCA5A5"};
        };
    }

    public static String getDefaultDivider(ItemRarity rarity) {
        String[] g = getDefaultGradient(rarity);
        return dc.dcessentials.modules.items.util.FontImageUtil.buildGradientDivider(g[0], g[1], g[2], 10);
    }
}

package dc.dcessentials.modules.npc.backend;

import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.modules.items.util.FontImageUtil;
import dc.dcessentials.modules.npc.model.NpcFactionTheme;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.ChatColor;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.util.Transformation;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Formats DCNPC v2 overhead speech bubbles (rendered strictly on interaction via PhoenixNPCs
 * {@code Npc.speak}) using custom ItemsAdder {@code dcbubbles} art, alongside clickable
 * Dragoncote chat dialogue transcripts and branching choice pills.
 */
public final class SpeechBubbleRenderer {

    public record OverheadBubbleSlide(
            List<String> lines,
            boolean customPanelBacked,
            int durationTicks
    ) {}

    public record OverheadChoiceVisual(
            List<String> lines,
            boolean customPanelBacked
    ) {}

    public record DialogueChoiceButton(
            String label,
            String command,
            String hoverText,
            boolean locked,
            String badgeHex
    ) {}

    private SpeechBubbleRenderer() {}

    /**
     * Builds paginated message-only overhead speech bubble slides (no redundant NPC name),
     * advancing smoothly through the entire spoken line without truncation.
     * Uses custom textured {@code dcbubbles:bubble_bg_*} panels when live in ItemsAdder.
     */
    public static List<OverheadBubbleSlide> buildOverheadBubbleSlides(
            NpcFactionTheme theme,
            String rawSpeech,
            boolean isBwWorld
    ) {
        NpcFactionTheme t = theme != null ? theme : NpcFactionTheme.REBELLION;
        String quoteHex = isBwWorld ? "&7" : "&" + t.getBodyHex();
        String speech = (rawSpeech == null || rawSpeech.isBlank()) ? "..." : rawSpeech;
        List<String> wrapped = wrapColoredWords(speech, 25, quoteHex);
        if (wrapped.isEmpty()) {
            wrapped = List.of(ColorUtil.colorize(quoteHex + "..."));
        }

        int totalSlides = (int) Math.ceil(wrapped.size() / 2.0);
        List<OverheadBubbleSlide> slides = new ArrayList<>(totalSlides);
        for (int s = 0; s < totalSlides; s++) {
            int from = s * 2;
            int to = Math.min(wrapped.size(), from + 2);
            List<String> chunk = new ArrayList<>(wrapped.subList(from, to));
            int chunkSize = chunk.size();
            boolean isLast = (s == totalSlides - 1);

            int visibleChars = 0;
            for (int i = 0; i < chunk.size(); i++) {
                String line = chunk.get(i);
                visibleChars += visibleLength(line);
                if (s == 0 && i == 0) {
                    line = ColorUtil.colorize(quoteHex) + "\"" + line;
                }
                if (isLast && i == chunk.size() - 1) {
                    line = line + ColorUtil.colorize(quoteHex) + "\"";
                } else if (!isLast && i == chunk.size() - 1) {
                    line = line + ColorUtil.colorize(" &#38BDF8»");
                }
                chunk.set(i, line);
            }

            String panelKey = "bubble_bg_" + t.getKey() + "_" + (chunkSize <= 1 ? "1" : "2");
            String panelSprite = FontImageUtil.liveIaTag(panelKey);
            boolean hasPanel = !panelSprite.isEmpty();

            List<String> finalLines = new ArrayList<>();
            if (hasPanel) {
                finalLines.add(panelSprite);
                finalLines.addAll(chunk);
            } else if (isBwWorld) {
                for (String ln : chunk) {
                    finalLines.add(ColorUtil.colorize("&8▎ ") + ln + ColorUtil.colorize(" &8▕"));
                }
                finalLines.add(ColorUtil.colorize("&7▼"));
            } else {
                for (String ln : chunk) {
                    finalLines.add(t.leftWing() + " " + ln + " " + t.rightWing());
                }
                finalLines.add(t.tail());
            }

            int durationTicks = Math.max(54, Math.min(90, 38 + visibleChars));
            slides.add(new OverheadBubbleSlide(finalLines, hasPanel, durationTicks));
        }
        return slides;
    }

    /**
     * Builds the compact floating interactive question-choice bubble visual (hovered or normal).
     */
    public static OverheadChoiceVisual buildChoiceBubbleVisual(
            DialogueChoiceButton btn,
            int idx,
            boolean hovered,
            boolean isBwWorld
    ) {
        String chipKey = resolveChoiceChipKey(idx, btn);
        String style = switch (chipKey) {
            case "sci_tag_tactical" -> "tactical";
            case "sci_tag_bold" -> "bold";
            case "sci_tag_credits" -> "credits";
            case "sci_tag_locked" -> "locked";
            default -> "default";
        };
        if (!btn.locked() && hovered) {
            style = "hover";
        }
        String panelSprite = !isBwWorld ? FontImageUtil.liveIaTag("choice_bg_" + style) : "";
        boolean hasPanel = !panelSprite.isEmpty();

        String labelClean = ChatColor.stripColor(ColorUtil.colorize(cleanChoiceLabel(btn.label(), chipKey)));
        if (labelClean == null) labelClean = "Select";
        if (labelClean.length() > 19) {
            labelClean = labelClean.substring(0, 17).trim() + "..";
        }

        String textCol = btn.locked() ? "&8✖ " : (hovered ? "&#FDE047&l▶ " : "&#F1F5F9▸ ");
        String textLine = ColorUtil.colorize(textCol + labelClean);

        if (hasPanel) {
            return new OverheadChoiceVisual(List.of(panelSprite, textLine), true);
        }
        String fallbackBorder = btn.locked() ? "&8" : (hovered ? "&#FDE047" : resolveChoiceAccentHex(style));
        return new OverheadChoiceVisual(
                List.of(ColorUtil.colorize(fallbackBorder + "[ " + textLine + fallbackBorder + " ]")),
                false
        );
    }

    private static String resolveChoiceAccentHex(String style) {
        return switch (style) {
            case "tactical" -> "&#38BDF8";
            case "bold" -> "&#F87171";
            case "credits" -> "&#FACC15";
            case "locked" -> "&#64748B";
            default -> "&#0CBF93";
        };
    }

    /**
     * Legacy single-slide string helper (message only, no NPC name).
     */
    public static String formatOverheadBubble(
            String speakerName,
            String roleTitle,
            NpcFactionTheme theme,
            String rawSpeech,
            boolean isBwWorld
    ) {
        List<OverheadBubbleSlide> slides = buildOverheadBubbleSlides(theme, rawSpeech, isBwWorld);
        if (slides.isEmpty()) return "";
        return String.join("\n", slides.get(0).lines());
    }

    public record TranscriptActionBar(
            String trackTarget,
            String trackLabel,
            String warpZone,
            String continueCmd,
            boolean claimStyle,
            String serviceCmd,
            String serviceLabel
    ) {
        public static final TranscriptActionBar LORE_ONLY =
                new TranscriptActionBar(null, null, null, null, false, null, null);
    }

    /**
     * Dispatches the formatted matching chat dialogue block (header + speech + task + choices + sci-fi controls).
     */
    public static void sendChatTranscript(
            Player player,
            String speakerName,
            String roleTitle,
            NpcFactionTheme theme,
            String speech,
            String reactiveQuip,
            String activeTaskLine,
            List<DialogueChoiceButton> choices,
            boolean isBwWorld
    ) {
        sendChatTranscript(player, speakerName, roleTitle, theme, speech, reactiveQuip,
                activeTaskLine, choices, TranscriptActionBar.LORE_ONLY, isBwWorld);
    }

    public static void sendChatTranscript(
            Player player,
            String speakerName,
            String roleTitle,
            NpcFactionTheme theme,
            String speech,
            String reactiveQuip,
            String activeTaskLine,
            List<DialogueChoiceButton> choices,
            TranscriptActionBar actionBar,
            boolean isBwWorld
    ) {
        if (player == null || !player.isOnline()) return;
        NpcFactionTheme t = theme != null ? theme : NpcFactionTheme.REBELLION;
        TranscriptActionBar bar = actionBar != null ? actionBar : TranscriptActionBar.LORE_ONLY;

        String dividerTop = isBwWorld
                ? "&8&m----------------------------------------"
                : FontImageUtil.buildGradientDivider(t.getPrimaryHex(), t.getSecondaryHex(), t.getSecondaryHex(), 11);
        player.sendMessage(ColorUtil.colorize(dividerTop));

        // Clickable speaker banner -> opens /lore dossier
        String headerRaw = isBwWorld
                ? "&f&l" + speakerName + " &7· " + t.getSmallCaps()
                : t.badgeOrFallback() + " &" + t.getPrimaryHex() + "&l" + speakerName
                        + " &8· &" + t.getSecondaryHex() + t.getSmallCaps()
                        + (roleTitle != null && !roleTitle.isBlank() ? " &8— &7" + roleTitle : "");
        TextComponent header = toComponent(FontImageUtil.replaceFontImages(ColorUtil.colorize(headerRaw)));
        header.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/lore"));
        header.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                new ComponentBuilder(ColorUtil.colorize("&#0CBF93Open Storyline & Dossier Hub &7(/lore)")).create()));
        player.spigot().sendMessage(header);

        if (reactiveQuip != null && !reactiveQuip.isBlank()) {
            String rx = isBwWorld
                    ? "  &7&o\"" + ChatColor.stripColor(ColorUtil.colorize(reactiveQuip)) + "\""
                    : "  &#94A3B8&o\"" + reactiveQuip + "\"";
            player.sendMessage(ColorUtil.colorize(rx));
        }

        if (speech != null && !speech.isBlank()) {
            String quoteHex = isBwWorld ? "&f" : "&" + t.getBodyHex();
            List<String> speechLines = wrapColoredWords(speech, 56, quoteHex);
            String coloredQuoteBase = ColorUtil.colorize(quoteHex);
            for (int i = 0; i < speechLines.size(); i++) {
                String seg = speechLines.get(i);
                String lineOut = (i == 0 ? coloredQuoteBase + "\"" : "")
                        + seg
                        + (i == speechLines.size() - 1 ? coloredQuoteBase + "\"" : "");
                player.sendMessage(ColorUtil.colorize("  &8┃ ") + lineOut);
            }
        }

        if (activeTaskLine != null && !activeTaskLine.isBlank()) {
            player.sendMessage(" ");
            player.sendMessage(ColorUtil.colorize("  " + activeTaskLine));
        }

        if (choices != null && !choices.isEmpty()) {
            player.sendMessage(" ");
            for (int i = 0; i < choices.size(); i++) {
                DialogueChoiceButton btn = choices.get(i);
                String chipKey = resolveChoiceChipKey(i, btn);
                String chipSprite = !isBwWorld ? FontImageUtil.liveIaTag(chipKey) : "";
                String fallbackChip = resolveFallbackChip(i, btn);
                String labelClean = cleanChoiceLabel(btn.label(), chipKey);
                String textCol = btn.locked() ? "&8" : "&#F1F5F9";

                TextComponent lineComp = new TextComponent("  ");
                TextComponent badgeComp = toComponent(!chipSprite.isEmpty() ? chipSprite : ColorUtil.colorize(fallbackChip));
                TextComponent labelComp = toComponent(ColorUtil.colorize(" " + textCol + labelClean));

                if (!btn.locked() && btn.command() != null && !btn.command().isBlank()) {
                    ClickEvent clk = new ClickEvent(ClickEvent.Action.RUN_COMMAND, btn.command());
                    badgeComp.setClickEvent(clk);
                    labelComp.setClickEvent(clk);
                }
                if (btn.hoverText() != null && !btn.hoverText().isBlank()) {
                    HoverEvent hv = new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                            new ComponentBuilder(ColorUtil.colorize(btn.hoverText()
                                    + (btn.locked() ? "" : "\n&#38BDF8▶ Click to select"))).create());
                    badgeComp.setHoverEvent(hv);
                    labelComp.setHoverEvent(hv);
                }
                lineComp.addExtra(badgeComp);
                lineComp.addExtra(labelComp);
                player.spigot().sendMessage(lineComp);
            }
        }

        // Bottom Sci-Fi Action Bar (Track / Travel / Claim or Continue / Service / Lore)
        List<TextComponent> barBtns = new ArrayList<>();
        if (bar.trackTarget() != null && !bar.trackTarget().isBlank()) {
            String tLabel = bar.trackLabel() != null && !bar.trackLabel().isBlank() ? bar.trackLabel() : bar.trackTarget();
            barBtns.add(buildSciFiButton("sci_track", "&#38BDF8[▸ TRACK]",
                    "/dcnpc waypoint " + bar.trackTarget(),
                    "&#38BDF8Track Objective &7-> &#FFFFFF" + tLabel, isBwWorld));
        }
        if (bar.warpZone() != null && !bar.warpZone().isBlank()) {
            barBtns.add(buildSciFiButton("sci_travel", "&#818CF8[⚡ TRAVEL]",
                    "/dcnpc warp " + bar.warpZone(),
                    "&#818CF8Fast Travel &7-> &#FFFFFF/warp " + bar.warpZone(), isBwWorld));
        }
        if (bar.continueCmd() != null && !bar.continueCmd().isBlank()) {
            String key = bar.claimStyle() ? "sci_claim" : "sci_continue";
            String fb = bar.claimStyle() ? "&#10B981[✔ CLAIM]" : "&#22D3EE[▸ NEXT]";
            String hov = bar.claimStyle() ? "&#10B981Claim Chapter Rewards" : "&#22D3EEContinue Dialogue";
            barBtns.add(buildSciFiButton(key, fb, bar.continueCmd(), hov, isBwWorld));
        }
        if (bar.serviceCmd() != null && !bar.serviceCmd().isBlank()) {
            String rawCmd = bar.serviceCmd().startsWith("/") ? bar.serviceCmd() : "/" + bar.serviceCmd();
            String sTitle = bar.serviceLabel() != null && !bar.serviceLabel().isBlank() ? bar.serviceLabel() : "Service";
            barBtns.add(buildSciFiButton("sci_service", "&#FBBF24[⚙ SERVICE]",
                    rawCmd, "&#FBBF24Open " + sTitle + " &7(" + rawCmd + ")", isBwWorld));
        }
        barBtns.add(buildSciFiButton("sci_dossier", "&#0CBF93[☰ LORE]",
                "/lore", "&#0CBF93Open Storyline & Dossier Hub &7(/lore)", isBwWorld));

        player.sendMessage(" ");
        TextComponent barLine = new TextComponent("  ");
        for (int i = 0; i < barBtns.size(); i++) {
            if (i > 0) barLine.addExtra(new TextComponent("  "));
            barLine.addExtra(barBtns.get(i));
        }
        player.spigot().sendMessage(barLine);

        String dividerBot = isBwWorld
                ? "&8&m----------------------------------------"
                : FontImageUtil.buildGradientDivider(t.getSecondaryHex(), t.getPrimaryHex(), t.getPrimaryHex(), 11);
        player.sendMessage(ColorUtil.colorize(dividerBot));
    }

    private static TextComponent buildSciFiButton(String iaKey, String fallbackText, String command, String hoverText, boolean isBw) {
        String sprite = !isBw ? FontImageUtil.liveIaTag(iaKey) : "";
        TextComponent btn = toComponent(!sprite.isEmpty() ? sprite : ColorUtil.colorize(fallbackText));
        if (command != null && !command.isBlank()) {
            btn.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command));
        }
        if (hoverText != null && !hoverText.isBlank()) {
            btn.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                    new ComponentBuilder(ColorUtil.colorize(hoverText)).create()));
        }
        return btn;
    }

    private static String resolveChoiceChipKey(int idx, DialogueChoiceButton btn) {
        if (btn.locked()) return "sci_tag_locked";
        String low = btn.label() != null ? btn.label().toLowerCase(Locale.ROOT) : "";
        if (low.contains("[tactical]") || low.contains("[intel]") || low.contains("[analyze]") || low.contains("[stealth]")) {
            return "sci_tag_tactical";
        }
        if (low.contains("[bold]") || low.contains("[threat]") || low.contains("[defy]") || low.contains("[confront]")) {
            return "sci_tag_bold";
        }
        if (low.contains("[bribe]") || low.contains("[pay]") || low.contains("[chips]") || low.contains("[credits]")) {
            return "sci_tag_credits";
        }
        return "sci_choice_" + Math.min(4, (idx + 1));
    }

    private static String resolveFallbackChip(int idx, DialogueChoiceButton btn) {
        if (btn.locked()) return "&#64748B▸ [LOCKED]";
        String low = btn.label() != null ? btn.label().toLowerCase(Locale.ROOT) : "";
        if (low.contains("[tactical]") || low.contains("[intel]")) return "&#38BDF8▸ [TAC]";
        if (low.contains("[bold]") || low.contains("[threat]")) return "&#F87171▸ [BLD]";
        if (low.contains("[bribe]") || low.contains("[pay]") || low.contains("[chips]")) return "&#FACC15▸ [PAY]";
        return "&#38BDF8▸ [0" + (idx + 1) + "]";
    }

    private static String cleanChoiceLabel(String raw, String chipKey) {
        if (raw == null) return "";
        String cleaned = raw.trim().replaceFirst("^(?:»\\s*|▸\\s*)+", "");
        if ("sci_tag_tactical".equals(chipKey) || "sci_tag_bold".equals(chipKey) || "sci_tag_credits".equals(chipKey)) {
            cleaned = cleaned.replaceFirst("^\\[[^\\]]+\\]\\s*", "");
        } else {
            // Convert any remaining inline [Category] prefix into sleek accented prefix without raw brackets
            cleaned = cleaned.replaceFirst("^\\[([^\\]]+)\\]\\s*", "&#38BDF8$1 &8· &#F1F5F9");
        }
        return cleaned.trim();
    }

    public static int estimateBubbleDurationSeconds(String text) {
        int len = text != null ? text.length() : 0;
        return Math.max(4, Math.min(9, 3 + (len / 28)));
    }

    private static TextComponent toComponent(String legacy) {
        TextComponent out = new TextComponent();
        for (BaseComponent c : TextComponent.fromLegacyText(legacy)) {
            out.addExtra(c);
        }
        return out;
    }

    /**
     * Wraps colored text by visible character count (ignoring {@code §} hex/legacy codes)
     * and preserves active tail colors across every wrapped line break cleanly.
     */
    private static List<String> wrapColoredWords(String rawText, int maxVisibleWidth, String defaultColorHex) {
        List<String> lines = new ArrayList<>();
        String baseColored = ColorUtil.colorize(defaultColorHex != null ? defaultColorHex : "&f");
        if (rawText == null || rawText.isBlank()) {
            lines.add(baseColored + "...");
            return lines;
        }
        String normalized = ColorUtil.colorize(rawText.trim());
        String[] words = normalized.split("\\s+");
        StringBuilder cur = new StringBuilder();
        int curVis = 0;
        String activePrefix = baseColored;

        for (String w : words) {
            int wVis = visibleLength(w);
            if (cur.isEmpty()) {
                cur.append(activePrefix).append(w);
                curVis = wVis;
            } else if (curVis + 1 + wVis <= maxVisibleWidth) {
                cur.append(' ').append(w);
                curVis += 1 + wVis;
            } else {
                String finished = cur.toString();
                lines.add(finished);
                activePrefix = activeTailColor(finished, baseColored);
                cur.setLength(0);
                cur.append(activePrefix).append(w);
                curVis = wVis;
            }
        }
        if (!cur.isEmpty()) {
            lines.add(cur.toString());
        }
        return lines;
    }

    /**
     * Synchronized two-layer world {@link TextDisplay} handle (back panel sprite + forward shadowed text)
     * shared across Slums, Club, Casino, and Port NPCs so ambient speech bubbles match storyline art cleanly.
     */
    public record WorldLayeredBubble(TextDisplay panelDisplay, TextDisplay textDisplay) {
        public boolean isAnyValid() {
            return (textDisplay != null && textDisplay.isValid()) || (panelDisplay != null && panelDisplay.isValid());
        }

        public void removeAll() {
            if (panelDisplay != null && panelDisplay.isValid()) {
                try { panelDisplay.remove(); } catch (Throwable ignored) {}
            }
            if (textDisplay != null && textDisplay.isValid()) {
                try { textDisplay.remove(); } catch (Throwable ignored) {}
            }
        }

        public void unmountAndRemove(Entity anchor) {
            if (anchor != null && anchor.isValid()) {
                if (panelDisplay != null) {
                    try { anchor.removePassenger(panelDisplay); } catch (Throwable ignored) {}
                }
                if (textDisplay != null) {
                    try { anchor.removePassenger(textDisplay); } catch (Throwable ignored) {}
                }
            }
            removeAll();
        }

        public void ensureMountedOn(Entity anchor) {
            if (anchor == null || !anchor.isValid()) return;
            List<Entity> pass = anchor.getPassengers();
            if (panelDisplay != null && panelDisplay.isValid() && !pass.contains(panelDisplay)) {
                try { anchor.addPassenger(panelDisplay); } catch (Throwable ignored) {}
            }
            if (textDisplay != null && textDisplay.isValid() && !pass.contains(textDisplay)) {
                try { anchor.addPassenger(textDisplay); } catch (Throwable ignored) {}
            }
        }

        public void teleport(Location loc) {
            if (loc == null || loc.getWorld() == null) return;
            if (panelDisplay != null && panelDisplay.isValid()) {
                try { panelDisplay.teleport(loc); } catch (Throwable ignored) {}
            }
            if (textDisplay != null && textDisplay.isValid()) {
                try { textDisplay.teleport(loc); } catch (Throwable ignored) {}
            }
        }

        public void collectValidIds(java.util.Set<java.util.UUID> out) {
            if (panelDisplay != null && panelDisplay.isValid()) out.add(panelDisplay.getUniqueId());
            if (textDisplay != null && textDisplay.isValid()) out.add(textDisplay.getUniqueId());
        }
    }

    /**
     * Spawns a crisp layered custom speech bubble in world space using {@link NpcFactionTheme} art
     * (`bubble_bg_<theme>_1` / `_2`), separating panel and text in billboard Z so zero Z-fighting occurs.
     */
    public static WorldLayeredBubble spawnWorldBubble(
            Location at,
            NpcFactionTheme theme,
            String rawMsg,
            String scoreboardTag,
            Vector3f baseTranslation
    ) {
        if (at == null || at.getWorld() == null) return null;
        NpcFactionTheme t = theme != null ? theme : NpcFactionTheme.MAIN;
        Vector3f base = baseTranslation != null ? baseTranslation : new Vector3f(0f, 0f, 0f);

        String wName = at.getWorld().getName().toLowerCase(Locale.ROOT);
        boolean isBw = wName.contains("bw") || wName.contains("void") || wName.contains("drain");
        String quoteHex = isBw ? "&7" : "&" + t.getBodyHex();
        List<String> wrapped = wrapColoredWords(rawMsg, 25, quoteHex);
        if (wrapped.isEmpty()) wrapped = List.of(ColorUtil.colorize(quoteHex + "..."));
        if (wrapped.size() > 2) {
            String second = wrapped.get(1);
            wrapped = List.of(wrapped.get(0), second + ColorUtil.colorize(" &#38BDF8..."));
        }

        String panelKey = "bubble_bg_" + t.getKey() + "_" + (wrapped.size() <= 1 ? "1" : "2");
        String panelSprite = FontImageUtil.liveIaTag(panelKey);
        boolean hasPanel = !panelSprite.isEmpty();

        StringBuilder fgSb = new StringBuilder();
        for (int i = 0; i < wrapped.size(); i++) {
            if (i > 0) fgSb.append('\n');
            fgSb.append(wrapped.get(i));
        }
        String fgText = fgSb.toString();

        TextDisplay panelDisplay = null;
        if (hasPanel) {
            StringBuilder panelSb = new StringBuilder(panelSprite);
            for (int i = 0; i < wrapped.size(); i++) panelSb.append("\n ");
            String panelStr = panelSb.toString();
            panelDisplay = at.getWorld().spawn(at, TextDisplay.class, d -> {
                d.setText(panelStr);
                d.setBillboard(Display.Billboard.CENTER);
                d.setAlignment(TextDisplay.TextAlignment.CENTER);
                d.setSeeThrough(false);
                d.setShadowed(false);
                d.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
                d.setViewRange(0.45f);
                d.setPersistent(false);
                d.setTransformation(new Transformation(
                        new Vector3f(base.x(), base.y(), base.z() - 0.02f),
                        new org.joml.AxisAngle4f(),
                        new Vector3f(0.86f, 0.86f, 0.86f),
                        new org.joml.AxisAngle4f()
                ));
                if (scoreboardTag != null && !scoreboardTag.isBlank()) d.addScoreboardTag(scoreboardTag);
            });
        }

        float textScale = hasPanel ? 0.86f : 1.0f;
        float textYOff = hasPanel ? base.y() + 0.015f : base.y();
        float textZOff = hasPanel ? base.z() + 0.07f : base.z();
        Color textBg = hasPanel ? Color.fromARGB(0, 0, 0, 0) : Color.fromARGB(145, 16, 18, 26);

        TextDisplay textDisplay = at.getWorld().spawn(at, TextDisplay.class, d -> {
            d.setText(fgText);
            d.setBillboard(Display.Billboard.CENTER);
            d.setAlignment(TextDisplay.TextAlignment.CENTER);
            d.setSeeThrough(false);
            d.setShadowed(true);
            d.setBackgroundColor(textBg);
            d.setViewRange(0.45f);
            d.setPersistent(false);
            d.setTransformation(new Transformation(
                    new Vector3f(base.x(), textYOff, textZOff),
                    new org.joml.AxisAngle4f(),
                    new Vector3f(textScale, textScale, textScale),
                    new org.joml.AxisAngle4f()
            ));
            if (scoreboardTag != null && !scoreboardTag.isBlank()) d.addScoreboardTag(scoreboardTag);
        });

        return new WorldLayeredBubble(panelDisplay, textDisplay);
    }

    private static int visibleLength(String legacyColored) {
        if (legacyColored == null || legacyColored.isEmpty()) return 0;
        String stripped = ChatColor.stripColor(legacyColored);
        return stripped != null ? stripped.length() : 0;
    }

    private static String activeTailColor(String legacyColored, String fallbackColored) {
        String last = ChatColor.getLastColors(legacyColored);
        if (last == null || last.isEmpty()) return fallbackColored;
        // If only §r or reset occurred without an explicit color after it, fall back to quote color
        if (last.equals(String.valueOf(ChatColor.RESET))) return fallbackColored;
        return last;
    }
}

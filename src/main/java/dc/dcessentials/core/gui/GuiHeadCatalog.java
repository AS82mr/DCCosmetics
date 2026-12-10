package dc.dcessentials.core.gui;

import dc.dccosmetics.DCCosmetics;
import dc.dccosmetics.util.HeadUtil;
import dc.dcessentials.modules.items.hook.ExecutableItemsHook;
import dc.dcessentials.modules.items.model.ItemStat;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Locale;

/**
 * Centralized catalog of verified {@code textures.minecraft.net} Base64 custom heads
 * shared across Dragoncote's GemShop-framed GUIs (RNG, Pity, Profile, Stats, Keystone).
 */
public final class GuiHeadCatalog {

    // Navigation & Global Chrome Heads
    public static final String UP_ARROW =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNzczMzRjZGRmYWI0NWQ3NWFkMjhlMWE0N2JmOGNmNTAxN2QyZjA5ODJmNjczN2RhMjJkNDk3Mjk1MjUxMDY2MSJ9fX0=";
    public static final String DOWN_ARROW =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZTc3NDIwMzRmNTlkYjg5MGM4MDA0MTU2YjcyN2M3N2NhNjk1YzQzOTlkOGUwZGE1Y2U5MjI3Y2Y4MzZiYjhlMiJ9fX0=";
    public static final String PREV_PAGE =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZWE1OWQ1M2Q2YWM0NTc0Y2JiZDU4ODM1YWQ2ZWNiZjc4YTQ1MDAxMzdkMTc3ODlhNmQ5ZjJkYzlkNWViNDc3NCJ9fX0=";
    public static final String NEXT_PAGE =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvYmQ1MGI3NDcwMGJmYTNjNWJmNDA1ZTFjN2I0YTBjNzBmZTIyOTBhNGVkZjYyMmRhMDcyNjllMzRiNTUyNzcxMCJ9fX0=";
    public static final String HUB_CUBE =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMzc3ZDRhMjA2ZDc3NTdmNDc5ZjMzMmVjMWEyYmJiZWU1N2NlZjk3NTY4ZGQ4OGRmODFmNDg2NGFlZTdkM2Q5OCJ9fX0=";
    public static final String FILTER_SORT =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNGMzNjA0NTIwOGY5YjVkZGNmOGM0NDMzZTQyNGIxY2ExN2I5NGY2Yjk2MjAyZmIxZTUyNzBlZThkNTM4ODFiMSJ9fX0=";
    public static final String ADMIN_EDITOR =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNWY1NjFiODExMmI2NGZiMDFkOWI2NWViZGQzYmM5ODU1NzJkMDIzMDZiNDJhZmU4OWNjODJiOWE1YzY1YzM3ZCJ9fX0=";
    public static final String INFO_ORB =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMTY0MzlkMmUzMDZiMjI1NTE2YWE5YTZkMDA3YTdlNzVlZGQyZDUwMTVkMTEzYjQyZjQ0YmU2MmE1MTdlNTc0ZiJ9fX0=";
    public static final String EMPTY_FILTER =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvYWRmMjFmNTMyMTIyNTY2YWY4OTNkYTI3ODgwYTFiNjA5NWMzNTcxMmYyOWEzNzhjZmVjYzdmZTJiMTMyOGFiNCJ9fX0=";

    // RNG & Pity Category Heads
    public static final String CAT_GLOBAL =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNTllNzk4MDM4YjU2MTA0M2U5YmNlZGQ1MmU0YTM2ZDVlZWJkOTkxNzA5NzM0ZWNjMzAxZDkyMmRhNjI1OWM0In19fQ==";
    public static final String CAT_OVERWORLD =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvYWIzNTNjMDcxNzk3NDUxMDAzMmM2MWYyZGU2NGFlZTA4MTg4MzUyZDZkMDE0NDQwOGZhMjI5NzYyOWEyZDYyIn19fQ==";
    public static final String CAT_NETHER =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvYTg4NTUxMWVhYWY3MjgzNTczMTFkODVkZTQ2MTdiMThjZDJmYTRhNTRhMTcwNjQ4YjI0NjdmYjg4YzU5NTQ5ZiJ9fX0=";
    public static final String CAT_END =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvYWE0MzA1NTBkNzc2YmU5MWI4ZWQ1MTg1M2ZlMzg4ZDU1MjYwMjU2YWMzMWY2OGU2N2RkNzJlNGY0NTg0M2M2MCJ9fX0=";
    public static final String CAT_BOSSES =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMjQ1ZGZlYzgzMzRkOGFiMGRjYTE4ZmMxOTczYjY5MDg5NDE2NjBlNDZmZGE3MjhlNDVhZjQ5ZTMzZjQzNDBlNyJ9fX0=";
    public static final String CAT_LOWERCITY =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvYTAyYzhkZDE4M2QwYzFhODEwYzc4ZTljNDJhZDE0ZTVjMjU2YjdjMGI0MGM1N2Y5MzNjZGVhODA4MmUxNDY5ZCJ9fX0=";
    public static final String CAT_WILDERNESS =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvYTM4MjYxODFjZTkwMTJiNjY1ODY1ZjNhYzAwNjYzMDdiNGQwMmRhMjgxNTQwMTA0ZTA0NjFmZmVmYTc0NTlmZCJ9fX0=";
    public static final String CAT_CASINO =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvYzU5ODk5ZmI5ZTNhOTY0NDZlZGJjZjU5ZDJiNDM5OTNlOThjMWU5ZWM3ZDg3ZDE5M2RjMzBlNTVhNzhlOTQxZSJ9fX0=";
    public static final String CAT_MINING =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNjFiZDMyMWZjY2Y1Zjk5ZDY1OTU1ZDJmMTQ3MDQxNDZhZDkyMTgwYWMzMGZhMzg5MjMxZmM5YmU0NTcwYmE4ZCJ9fX0=";
    public static final String CAT_FARMING =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNjQ5MWFhODNjMzA1ZmIzMzMwMzY1NjQ1NDA2MzM2N2M4NmUzOTMwMjg5ZGU1MTA3ZjU4MmVlMmY0YTk0MDhjYyJ9fX0=";
    public static final String CAT_FISHING =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMTI2ZTM0NjI4N2EyMWRiZmNhNWI1OGMxNDJkOGQ1NzEyYmRjODRmNWI3NWQ0MzE0ZWQyYTgzYjIyMmVmZmEifX19";
    public static final String CAT_COMBAT_MOBS =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNDFhNWMzOWI0MGI0ZWIxYTUzMDBjZmYwYjVjNTg0ZjQ0N2M3NjJmYTY2MTAzMWVhZWZkODMyZWQzOGRkMzNiOSJ9fX0=";
    public static final String CAT_CRATES =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNDI0ODZmMjg1OTE2OWM4YmZiNjZhNjg3YmNmNGM2OTkzNDE3ZjU4NGI1OGJiZmRiMzM2NDY0ZDUyMDcxY2NkNyJ9fX0=";

    // Pity Focus Heads
    public static final String PITY_ALL_TRACKS =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvN2E0MGVjMWFiNzQ0ZTUwMTI1NmIxOTQzNGM4YzRjOWUwZWU0MjU4MGE0NjRmYWVlNWVhNGZkZmQwYzNhMzcwMyJ9fX0=";
    public static final String PITY_GAUGE =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNzMzYjFhZDUxNzA5NjU2NGMwYThhZmQyOGMxZWQ2OWJiNTUzNzc1NWNhNzdmMGI0NWMxZTVkYjc4NjY1Mzg0ZiJ9fX0=";
    public static final String PITY_MILESTONES =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNDU1ODdkYTdmZTczMzZlOGFiOWY3OTFlYTVlMmNmYzhhODI3Y2E5NTk1NjdlYjlkNTNhNjQ3YmFiZjk0OGQ1In19fQ==";

    // Distinct Drop Heads
    public static final String DROP_CRIMSON_ORB =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZGU5ZTkzNjhkMWQwOTZmNTVmMzg0ZjkxNGQxMTlhYTVlOWFkMjhjNThlMzgyNDhhYjZiMDI1NTNkZjU3NDY0YyJ9fX0=";
    public static final String DROP_AZURE_ORB =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMTY0ZTg5OWRlMzRiNTRjYzc1Y2YwOTU5MDY3Njc4ZDJjNDE3M2YxZGEwZmMzZjhiYTEzODRiNmE1OGE2ZDg0NyJ9fX0=";
    public static final String DROP_AMETHYST_ORB =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvODQ0ODJmNGNhNmU2YTQ2MjUwNzVkMTY2NDcxNjg5MGQ0MmZkY2EwNTdkNjQ5NDE5ZDRlZjg3Y2I4ZGE3NDM4ZSJ9fX0=";
    public static final String DROP_TAG =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMjNjMDUwYWVhZWY1MmE0NTFhZGJhZWIxNDI4ZGZmOGZmNjFiMmEyZGU4Y2M1YTQzOTc5Yjk0MTU0NzQ3ZDhjMiJ9fX0=";
    public static final String DROP_GOLD_ORB =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZWM2ZTYwNGJkNTNkOTc4ODc1OTVhMDYyYjdjNTEyY2E0ZGJiZmU0OGJiNGFkY2VmNzEyNWQxZGIxMDNhYjdmZiJ9fX0=";
    public static final String DROP_KATANA =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZmE4MmJmMzRhMDQ0OTUzNGNiOWVlNGQ3YjA1NWVlZmVlYmQxNGMxOTY1ZjE2OTg1MGE1YjQ1ZTM0Mzg3MGFjYyJ9fX0=";
    public static final String DROP_SPECTRAL =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvN2ViNWZhYjE5MjVlMmY4ZGQzNWY5OTY5MWEwYzkxNDg2NDFlNzY4NWE3NTEzY2U0MTM3MjY3YWMxODk3Yzg0ZSJ9fX0=";
    public static final String DROP_SHADOW_ORB =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNmQxYzUyZDMzNTc4YjBhYWI5NTA3NGE4YjY1MjM4OTFlNjZhNWEyNzI5YjVlOTA0NzE1MmM5MzNhNjJlODFlNyJ9fX0=";
    public static final String DROP_SMAUG =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMjM3MTkwYmI5NDEyNjViMzAyNjIxNTU2ZTRlZDI1ZWYxYTM1YzJhZGRmNGU4ODkwNDQ3Mjk5NDQ5MzVhNDcxZCJ9fX0=";
    public static final String DROP_WHITE_DICE =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNWNmYWRhZWM3NzZlZWRlNDlhNDMzZTA5OTdmZTA0NDJmNzY1OTk4OTI0MTliYWFiODNkMjhlOGJhN2YxZjMifX19";
    public static final String DROP_RED_DICE =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNmUyMmMyOThlN2M2MzM2YWYxNzkwOWFjMWYxZWU2ODM0YjU4YjFhM2NjOTlhYmEyNTVjYTdlYWViNDc2MTczIn19fQ==";

    // Stats, Profile & Keystone Heads
    public static final String STAT_OFFENSE =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvN2ZlZTFjNTYwZDQzY2FjMTRlMjkwYjYzNDY1MjM4NmQ1MDcxZTg1MTY5MjJkMGJmZGRmMWE5ZDNiZjQ2MmY3NCJ9fX0=";
    public static final String STAT_DEFENSE =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvN2I5YTEyOTU4Y2RhZDljYjNmODc1NGY4OTFmNTA5Nzg0MmExNjYwY2Y3YjRkN2EyZWY0NTdmOTUyNmYyZjU0NyJ9fX0=";
    public static final String STAT_UTILITY =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvOGY1ZjhhMmFkMDVkMDU5YjA2MmI5NTI3NjhlMWNjNDEzZGM4MzYzNzZlZGJjNGYwYTUwZmY2NjMyMjNjNWY4ZCJ9fX0=";
    public static final String STAT_SYNERGY =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvYjQ2ZDRlODgwMTgxZTZmNWFkOGMwZTZhYjA4NGU2YjFjODFiZTRkYWQ1ZWIyZDRiYzIwYzAxNmViMDNiYjQ3NSJ9fX0=";

    // Individual 16 Stat Heads
    public static final String STAT_RESONANCE =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMmEwYzA1Mzk5MzJiOTAxN2FmZDBjZDFlZTA5NzRjZWExNWFhYTAyZTMwMGEyYjkzNTQ1ODVhNjQ3NzYxMjczYSJ9fX0=";
    public static final String STAT_SURGE =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZWQyZmYwOWNmNmU3OTNjYTg4NzFiNDYwNzBkMWE1ODJmZGMxNmU3YjlmYmE2N2QzYzA4ZjE1YzZlNDdlYjY0NSJ9fX0=";
    public static final String STAT_STASIS =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNDI0ODYyZmE0NmM1YzE2Zjc1MWVjMzVlZmRjNTc1NmMzZDk2YTIxNTZlMmUwZGVhMWUzNzQxOWFkZWYwMzJjYyJ9fX0=";
    public static final String STAT_CATALYST =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNDJkZmEwODMyNjQ0Mzg1YmMwZTQ4NjhiZmU4ZTEyZDJkMmNlNmQzMDc2MzRiOWNiMmYwNjE5NjUzNGZjMTMxZSJ9fX0=";
    public static final String STAT_EXECUTE =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNTFjYmVkZWFhZjNiY2FiZjE3ZmFhYzUwYzljMWU5M2Q5ZTg5OGNkZGVhN2FiODRhNGZjNWMxOTkzN2NjNGJjOSJ9fX0=";
    public static final String STAT_CLEAVE =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvYTUxMWI2NTg4N2JlNWQ0M2Y1Mjc4YWVhN2VjOTRjMDhlMzhmMzM1NTg3MTEyZDZhMjkzMzFiNTc5MDBiY2U5YSJ9fX0=";
    public static final String STAT_SIPHON =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMzcxZDcwOTY5NWJlNWM3ZTQ0ZDAyZTg2NDE2M2I2MTg1YzE0YmM5YjdiOGNiNWM0ODMwOWQzNjE3NWIxYjc1OCJ9fX0=";
    public static final String STAT_WARD =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNjg2MmE3ODRmN2ExMWU3ZTg5NzAyYTNkODAxMDEzZDNiNWYyNmYzYTlhYzQ3NGI5YjdlNjQwMzRmNTcyNmM0MCJ9fX0=";
    public static final String STAT_BASTION =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvYzg2NDM1ZjJlOWVhNTdlZDM1ZGNkN2MyMzk3MjdiYWE2NjBiYTMxYWExNWMzMzUwNzNiZmI2Y2JmYWZhZmE0OCJ9fX0=";
    public static final String STAT_DEFLECT =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZDg0ZTU2Y2FjZWY1NGNmOTNjMjRmNjgyZWU1MGQ4MjhiYmJiMDE2ZDk1MDM5ZmQ4ZDA2MzhiODdlOTEyYTVlNSJ9fX0=";
    public static final String STAT_AEGIS =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvODA4MjNkMWVjY2VjNDFhNDEyZTI5YjVkOWYzZDEyNDZjMjA2YTE4ZDlhMGY3YTBmODQ0MDc3OTMxZTgzY2RlMSJ9fX0=";
    public static final String STAT_PROSPERITY =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNzM0YmUwNWU0MmMwOTBhZGM2Nzc3ZWU1OWEyNjUyMzVjYWNkNGQ5NWUwMWNiZTAzZDQxNzA1ZWFjY2VkNTMzMiJ9fX0=";
    public static final String STAT_TEMPO =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNTE2NGE0NDE4NzdkODJiZjQxMmE3YThkMGFmYWNlMjgxMzBlYjYwMDY0OWUxODkwYWRiMTJmM2Q1MGRkZWRmZCJ9fX0=";
    public static final String STAT_REFINEMENT =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvOWI3ZjZiZGMyZTE2MDM4ZmVmOGM4ZmM3NDRiZjk1N2M0YWQxYzFjOTk3NmZlMTVkOTEwOTQ2M2QwZDlkMTA1In19fQ==";
    public static final String STAT_CONDUIT =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvYzQ2NWMxMjE5NThjMDUyMmUzZGNjYjNkMTRkNjg2MTJkNjMxN2NkMzgwYjBlNjQ2YjYxYjc0MjBiOTA0YWYwMiJ9fX0=";
    public static final String STAT_THERMAL =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNzBhZjJiM2MyN2FhNmRjMDU0Njc2NjA5OGU4NjczNTgyMmY0ODNiYjgzYjBkMmI5MGQyODEzNDc3NWUyOGNjOCJ9fX0=";

    // Profile & Synergy Card Heads
    public static final String PROFILE_COMPANION =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMmRmZTU4ZGNhNDQ2ODg4MDlhNDRjMjczNjdmY2MyODgwODk3NzkyYWY4ODM4ZjkzZjJiNTg1YWZjYmU4ZjEzNyJ9fX0=";
    public static final String PROFILE_CLEARANCE = CAT_GLOBAL;
    public static final String PROFILE_VAULTS =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZGRjYzE4OTYzM2M3ODljYjZkNWU3OGQxM2E1MDQzYjI2ZTdiNDBjZGI3Y2ZjNGUyM2FhMjI3OTU3NDk2N2I0In19fQ==";
    public static final String SYNERGY_SET_BONUS =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZTM0YTU5MmE3OTM5N2E4ZGYzOTk3YzQzMDkxNjk0ZmMyZmI3NmM4ODNhNzZjY2U4OWYwMjI3ZTVjOWYxZGZlIn19fQ==";
    public static final String SYNERGY_WISDOM =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvODM1ODg1NmExODQzMmY1MzkwNDBlNDBhYTQ1MjZjYjkzNzBlYjljZGYxMTZmN2I3MjQ1NDkxNDM2N2VjM2NiMSJ9fX0=";
    public static final String SYNERGY_LUCK = CAT_CASINO;

    // Keystone Matrix Heads
    public static final String KEYSTONE_ENERGY_CUBE =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZWExZTc2MjFlZDZiNjI4ZjFhZTIxOTA0Y2ZkYTY0YjUxMzE2ODRiMDgwYThjNmJjZTAyOWQ4ODFiN2ViYzZjZCJ9fX0=";
    public static final String KEYSTONE_DEPOSIT_1 =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNTIwNThjZTM3NjE3NDYyNzQ5NDlmYjVmZGNkYzk0OTcyYjFiNmFhMTFlMmE1YzEzM2EyZGMyMzhkYTMwMDc4YSJ9fX0=";
    public static final String KEYSTONE_DEPOSIT_10 =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZGM0YzIzNzUwNzZhNzI0MmQ5Yzk3MzA1M2FmZWEyZjdiZjk3YWY1MGY3Y2VkYTk1YTI4NGM1NDY5ZWMxMmMyYyJ9fX0=";
    public static final String KEYSTONE_DEPOSIT_ALL =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMWQ1ZDdmZjFkNjJkZTU5MTMxMGZlZTE2MzAyNDZjZGE0OWEzYzI4Y2FiMDYzYmZmNTQ3MDNiNWQ5NWUyNzFkMCJ9fX0=";
    public static final String KEYSTONE_INJECTOR =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMTM2NWYzNzBhMTJkMDU4YzFmZmJlZTkwMmNlNjQwMTRhMmI4NThlNDA0ZmYzMDJlNjJmYjNkYmFmZWYzMjAwNCJ9fX0=";
    public static final String KEYSTONE_WITHDRAW_1 =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvYTcyNjY0MDBkODUyNGRlZTAyY2VlM2QzNTg0NGE3Y2U1NzliNGM3MzY1NWNiM2I3Mzk0YjQ3NTg0Y2IwNjAyMSJ9fX0=";
    public static final String KEYSTONE_WITHDRAW_10 =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZTA1NTAyNzJjM2I5ZTcwMGE3ODBmZjUwY2FkYzY3N2Y4ODQ0OGFhYWQ4YzZlYzg2NzJmNmI1ZTZlMDRjMjQ1ZCJ9fX0=";
    public static final String KEYSTONE_MICRO_BUFFER = STAT_CONDUIT;
    public static final String KEYSTONE_HEAT_COOL = STAT_THERMAL;
    public static final String KEYSTONE_HEAT_HOT =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvYzc0ZjY1ZjliOTk1OGE2MzkyYzhiNjMzMjRkNzZlODBkMmI1MDljMTk4NWEwMDIzMmFlY2NlNDA5NTg1YWUyYSJ9fX0=";
    public static final String KEYSTONE_HEAT_OVERLOAD =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNjQ3Y2YwZjNiOWVjOWRmMjQ4NWE5Y2Q0Nzk1YjYwYTM5MWM4ZTZlYmFjOTYzNTRkZTA2ZTMzNTdhOWE4ODYwNyJ9fX0=";
    public static final String KEYSTONE_SOCKETS_TAB =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvYzcxNTA5NTc0MzQ0MjQxYjJjZGZmZmJiZjFkYzdhZjgzNDQwNTUzMzU0ZDBhNWM1MzhlZjllZWQ2NTYzNjE5OSJ9fX0=";
    public static final String KEYSTONE_SOCKET_EMPTY =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvYjFmOGM3MTRkYWI4M2NlMTM0NWQxYjUyYzg1M2E4MTZhYTZiZTNlZmQ1ZjVlYjM0YzRiNDRhZjFjZWRlODNhMCJ9fX0=";
    public static final String KEYSTONE_SOCKET_LOCKED =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZDQ2NzUxNThjMDc2N2VlNTA4YzUyZDUyNDI2Y2VmM2EyYzJiMjliN2U0ODdjOTI5NTNhMzgyM2Y1NjFkMDZhZiJ9fX0=";
    public static final String KEYSTONE_TP_COSMETICS =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvYzRkYTJhODg0MmY5ZGFjY2M4OTcxN2E0YmMxM2Q2Mjk3NzlkYTNjMWY3YmNkZTZjNGJjNWFlNzhkYTJmMmY1NiJ9fX0=";
    public static final String KEYSTONE_MISSION =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNDUyOGVkNDU4MDI0MDBmNDY1YjVjNGUzYTZiN2E5ZjJiNmE1YjNkNDc4YjZmZDg0OTI1Y2M1ZDk4ODM5MWM3ZCJ9fX0=";

    // Verified Forge, Economy, Guild & Bastion Defense Heads
    public static final String GUILD_EMBLEM =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNDFjZTUxNTBiZTdiNjJkYjAyYjlhZmIwNTRmMGQwZWJiYjhhY2I4MzNjMzQ3YWJmZDliNzgzY2EwYTllNTY4MiJ9fX0=";
    public static final String COINS_TREASURY =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZTQ2N2E3YjlkNzZiYTZkMGZlZDc0MzYwMjUzM2ZjOThjODdhZjBjNjBmODBmMzhkYTc3NGY3YTAxYTIwOTNmYSJ9fX0=";
    public static final String SHOP_CRATE =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNGQxMTEwOWY0YWIwM2FhNmM1Yjc2Y2FkMTI5MTc2ZmZiMWZjZThjMTc0ZTY5YzllOGJhMDZiOWY4MDYxZTVhZCJ9fX0=";
    public static final String AUCTION_CHEST =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMzMyNGE3ZDYxY2NkNDRiMDMxNzQ0YjUxN2Y5MTFhNWM0NjE2MTRiOTUzYjE3ZjY0ODI4MmUxNDdiMjlkMTBlIn19fQ==";
    public static final String CANCEL_RED =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNWJhMDc5MzgyNDZiOWQyNTY2MWZlYzUzNTFiNjBkNjliOTVkN2I5OTY0NjEyY2Y3ZDBiZmI2MGE5MDllOWY5ZSJ9fX0=";
    public static final String ADD_GREEN = KEYSTONE_DEPOSIT_1;
    public static final String BASTION_CORE = KEYSTONE_ENERGY_CUBE;
    public static final String BASTION_CABLE = STAT_CONDUIT;
    public static final String EXTRACTOR_POD = STAT_REFINEMENT;
    public static final String TURRET_LASER = DROP_CRIMSON_ORB;
    public static final String TURRET_CRYO = DROP_AZURE_ORB;
    public static final String TURRET_MORTAR = KEYSTONE_HEAT_HOT;
    public static final String BASTION_GATE = STAT_BASTION;
    public static final String BASTION_WALL = STAT_DEFENSE;
    public static final String SIEGE_CHARGE = KEYSTONE_HEAT_OVERLOAD;
    public static final String SIEGE_RADAR = CAT_WILDERNESS;
    public static final String GUILD_CHAT_BUBBLE =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNTI2NWI4YTRhOWZjNWNmODY0NjQzNzAwZWRhODMwOWY0YjAyM2FlZWIzOTkyNzdjZjAyZDZlZTU1YjIxYWJlYSJ9fX0=";

    private GuiHeadCatalog() {}

    public static String defaultCategoryHead(String categoryId) {
        if (categoryId == null) return CAT_GLOBAL;
        return switch (categoryId.toLowerCase(Locale.ROOT)) {
            case "general" -> CAT_GLOBAL;
            case "overworld" -> CAT_OVERWORLD;
            case "nether" -> CAT_NETHER;
            case "end" -> CAT_END;
            case "bosses" -> CAT_BOSSES;
            case "lowercity" -> CAT_LOWERCITY;
            case "survival_custom", "wilderness" -> CAT_WILDERNESS;
            case "casino" -> CAT_CASINO;
            case "mining" -> CAT_MINING;
            case "farming" -> CAT_FARMING;
            case "fishing" -> CAT_FISHING;
            case "combat_mobs", "mobs", "combat" -> CAT_COMBAT_MOBS;
            case "crates" -> CAT_CRATES;
            default -> CAT_GLOBAL;
        };
    }

    public static String defaultDropHead(String categoryId, String dropId) {
        if (dropId != null) {
            String key = dropId.toLowerCase(Locale.ROOT);
            switch (key) {
                case "gen_chat_crimson": return DROP_CRIMSON_ORB;
                case "gen_cosmetic_aura": return DROP_AZURE_ORB;
                case "gen_mystery_relic": return DROP_AMETHYST_ORB;
                case "ow_undead_crest": return CAT_OVERWORLD;
                case "ow_arachnid_silk": return DROP_WHITE_DICE;
                case "neth_infernal_ember": return CAT_NETHER;
                case "neth_withered_skull": return DROP_CRIMSON_ORB;
                case "end_void_singularity": return CAT_END;
                case "boss_sculk_heart": return DROP_SHADOW_ORB;
                case "boss_dragon_scale": return DROP_SMAUG;
                case "lc_emperor_blade": return DROP_KATANA;
                case "lc_cyber_visor": return DROP_SPECTRAL;
                case "surv_ancient_rune": return CAT_WILDERNESS;
                case "cas_highroller_tag": return DROP_TAG;
                case "cas_golden_chip": return DROP_RED_DICE;
                case "mine_tesseract_vein": return KEYSTONE_ENERGY_CUBE;
                case "mine_ancient_core": return CAT_MINING;
                case "farm_botanical_elixir": return CAT_FARMING;
                case "fish_abyssal_pearl": return CAT_FISHING;
                default: break;
            }
        }
        return defaultCategoryHead(categoryId);
    }

    public static String resolveStatHead(ItemStat stat) {
        if (stat == null) return INFO_ORB;
        return switch (stat) {
            case RESONANCE -> STAT_RESONANCE;
            case SURGE -> STAT_SURGE;
            case STASIS -> STAT_STASIS;
            case CATALYST -> STAT_CATALYST;
            case EXECUTE -> STAT_EXECUTE;
            case CLEAVE -> STAT_CLEAVE;
            case SIPHON -> STAT_SIPHON;
            case WARD -> STAT_WARD;
            case BASTION -> STAT_BASTION;
            case DEFLECT -> STAT_DEFLECT;
            case AEGIS -> STAT_AEGIS;
            case PROSPERITY -> STAT_PROSPERITY;
            case TEMPO -> STAT_TEMPO;
            case REFINEMENT -> STAT_REFINEMENT;
            case CONDUIT -> STAT_CONDUIT;
            case THERMAL -> STAT_THERMAL;
        };
    }

    /**
     * Resolves the icon ItemStack for a drop or pity reward:
     * 1. Real DCE_ITEM / SCROLL / EXECUTABLE_ITEM preview
     * 2. Explicit custom YAML Base64 head texture
     * 3. Synchronized GuiHeadCatalog fallback head
     * 4. Vanilla Material fallback
     */
    public static ItemStack resolveRewardPreviewIcon(
            String rewardType,
            String rewardId,
            String headTexture,
            String fallbackHeadTexture,
            Material fallbackMat
    ) {
        String rType = rewardType != null ? rewardType.toUpperCase(Locale.ROOT) : "COMMAND";
        String rId = rewardId != null ? rewardId.trim() : "";

        try {
            if ("DCE_ITEM".equals(rType) && !rId.isEmpty()) {
                var itemMod = DCCosmetics.getInstance().getItemModule();
                if (itemMod != null && itemMod.getItemRegistry() != null) {
                    ItemStack st = itemMod.getItemRegistry().createItemStack(rId, 1);
                    if (st != null && !st.getType().isAir()) return st;
                }
            } else if ("SCROLL".equals(rType) && !rId.isEmpty()) {
                var itemMod = DCCosmetics.getInstance().getItemModule();
                if (itemMod != null && itemMod.getScrollRegistry() != null) {
                    ItemStack st = itemMod.getScrollRegistry().createScrollItem(rId, 1);
                    if (st != null && !st.getType().isAir()) return st;
                }
            } else if ("EXECUTABLE_ITEM".equals(rType) && !rId.isEmpty()) {
                ItemStack st = ExecutableItemsHook.buildExecutableItem(rId, 1);
                if (st != null && !st.getType().isAir()) return st;
            }
        } catch (Throwable ignored) {}

        if (headTexture != null && !headTexture.isBlank()) {
            return HeadUtil.getCustomHead(headTexture);
        }
        if (fallbackHeadTexture != null && !fallbackHeadTexture.isBlank()) {
            return HeadUtil.getCustomHead(fallbackHeadTexture);
        }
        return new ItemStack(fallbackMat != null ? fallbackMat : Material.NETHER_STAR);
    }

    /**
     * Maps virtual Forge socket carvings & abstract UI actions to verified custom cube heads
     * when no real Minecraft item exists for that recipe or button.
     */
    public static String resolveForgeRecipeHead(String recipeId, String resultId, String explicitHead) {
        if (explicitHead != null && !explicitHead.isBlank()) {
            return explicitHead;
        }
        String key = (recipeId != null ? recipeId : "").toLowerCase(Locale.ROOT);
        if (key.contains("combat")) return STAT_OFFENSE;
        if (key.contains("boon")) return SYNERGY_WISDOM;
        if (key.contains("keystone")) return KEYSTONE_SOCKETS_TAB;
        if (key.contains("cosmetic")) return DROP_TAG;
        if (key.contains("ember")) return STAT_THERMAL;
        if (key.contains("alloy")) return CAT_END;
        if (key.contains("catalyst")) return STAT_CATALYST;
        return HUB_CUBE;
    }

    /**
     * Builds the Clearance custom cube head slot icon (dragon logo renders inline via {@link dc.dcessentials.modules.items.util.FontImageUtil#dcLogoTag()}).
     */
    public static ItemStack createClearanceEmblem(String displayName, List<String> lore, boolean glint) {
        return GemShopGuiFrame.createHead(PROFILE_CLEARANCE, displayName, lore, glint);
    }

    public static ItemStack getClearanceEmblemRaw() {
        return HeadUtil.getCustomHead(PROFILE_CLEARANCE);
    }
}

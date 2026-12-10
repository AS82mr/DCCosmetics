package dc.dcessentials.modules.randomscripts;

import dc.dcessentials.modules.randomscripts.SlumsOperationsService.SmugglerOffer;
import org.bukkit.Color;
import org.bukkit.Material;

import java.util.*;

/**
 * Curated Syndicate Smuggler &amp; Bounty Hunter identities, signed Mojang skins,
 * per-NPC rotating market stock (varied prices, quantities, speeds &amp; risk odds),
 * and multi-type Bounty Contracts so exploring LowerCity Slums &amp; Black Market Decks rewards discovery.
 */
public final class SlumsUnderworldProfiles {

    public static final long MARKET_ROTATION_MS = 45L * 60_000L;

    public enum BountyKind {
        BREACH_PORT_CARGO("Spaceport Cargo Breach"),
        HUNT_SENTINELS("Sentinel Elimination"),
        JAM_ALARMS("Relay Sabotage"),
        SUMP_QUOTA("Sump Salvage Quota");

        public final String label;
        BountyKind(String label) { this.label = label; }
    }

    public record OfferBlueprint(
            String id,
            String itemId,
            int minAmount,
            int maxAmount,
            double baseUnitPrice,
            int baseRiskPct,
            String label
    ) {}

    public record SmugglerArchetype(
            String key,
            String displayName,
            String specialty,
            String accentHex,
            String skinKey,
            String skinVal,
            String skinSig,
            Color coatRgb,
            Material handMat,
            String blurb,
            int deliveryDelaySeconds,
            List<OfferBlueprint> pool
    ) {}

    public record RolledSmugglerOffer(
            SmugglerOffer offer,
            int transitSeconds,
            String marketBadge
    ) {}

    public record BountyContractSpec(
            String id,
            String title,
            BountyKind kind,
            int targetCount,
            String targetItemId,
            double rewardCash,
            int rewardTrust,
            String rewardItemId,
            int rewardItemAmt,
            String summary
    ) {}

    public record BountyArchetype(
            String key,
            String displayName,
            String specialty,
            String accentHex,
            String skinKey,
            String skinVal,
            String skinSig,
            Color coatRgb,
            Material handMat,
            String blurb,
            List<BountyContractSpec> pool
    ) {}

    // 9 Verified Mojang-Signed Skins (5 Smugglers, 4 Bounty Hunters)
    private static final String VAL_KAELEN = "ewogICJ0aW1lc3RhbXAiIDogMTc5NjEzNTMzNzc4OSwKICAicHJvZmlsZUlkIiA6ICIzMjA3MWFlYjYzZjI0NmY0YTVlMGZhMWY3ODg3ZGRhNCIsCiAgInByb2ZpbGVOYW1lIiA6ICJNcl9HZW5lcyIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS8xNWQ4ZjdiN2JkYTJiMjhjYjFhOTA1N2E4ODFjY2I5ZmJlMjIzMzA2MWZhZDNmODIzYmFjYmY3ZDA3ZTBlZjI2IgogICAgfQogIH0KfQ==";
    private static final String SIG_KAELEN = "Eh+ammXPev5CiE34SiqYvIeYq94Rxap1HepHEDSMPU0Oiwyf81t5/zmHSg5eb0Ja5zuRBP9kTdp76Xvvlqe0H2FMfAObLjlNUzToI2Hthje658il8dDbzUp0AnjQCCbQ2ewq8JXbsvgmeOlwBU0At/Spg2OPad99XHJIkQHpYlyJYfKiVjisOZuAev35rwBQOFftV4Xa0c+RiP+LdNUXsJYA7xYWdtsuaYhdz2mcoUvyELa0kgfBLz/6ALh54jV7Yq5LXz6XwkjiV/K4byLDczsgjzCZQFLpWHQU4X7bVvNrtzv2icqqqPbZqgKUhy8zzGj8owuIfWl+xOjino9REZjCAK7lcOrHJMxX7heMK18FVB+UOn0OEzE7l75u9tvLOUNwnAAr2Wz9BYnebGIhN1hRVkVqM5160xksqeAH8b8SZ7BBtEpkQi1KUjBAiUbslUFimHJMjPtvWDpeLk3q6HH+JtaC/zotQI4rR5FVMTV38IcLCXvYmrIE/YY5avFqnyuDjf2MCZFvV6YP7Db5vr+/o94WeDCqUDkFJVP//t0mvwy7bdnEYmpgSrd0ECJQhnv3cmflLRL5gfu46T+HOanpVeN43odTx8nukcDSnxEmH2cvJxwA1TBNNiuUBXrXjI+/c6BFxdfsZVw+lnfP+WLrn6xcRf1OTLHCGi/BQO0=";

    private static final String VAL_VEX = "ewogICJ0aW1lc3RhbXAiIDogMTc5NjEzNTM0NzE5NywKICAicHJvZmlsZUlkIiA6ICI1MTAwZGZmZDI0NDI0M2I0OGQxMmVkZTVkMjgxMzk2ZSIsCiAgInByb2ZpbGVOYW1lIiA6ICJFbGVjdHJvbmljU2V4IiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzU4MDE1NDNhYjAzMzc3ZGZkNzg1Y2VlYzAyMzJiOTU4N2M3OTZiMTIwZDU1MzcyMzZmZjZmNjA5MTI0MWQyYmQiCiAgICB9CiAgfQp9";
    private static final String SIG_VEX = "jmUP3dsV0rWsxUUb8ES32/pHaPNUtyabc8aF1Vx0WauF5ibL7SY9QxYdLF/cS7K1SALES49evEDLXFJxkk1TK2z7J3jme6qds4FtucCjkr8u5m+yhTOXSinSPGB3kZLRYHKAFztC2rCNuDxEQdb/PbQmRMEXnPWStNHoKG/uvtbAfW/TFIHCGDFL2VolCy+i3pWp/4zm2s0fD639cES+08QQ9it0gZ0yhkPBh2YPzADsbHfWcfkO/hHCzawb0guNiBeG0Q5yyBgY2uzlVvRLzBfOOX/+w24lcsMep147bERePRga+y+ac3+xIA0R6PZhCV4LO9u7MVOaMtH3Z7CYFCvhyeixxeIPKvQpc8unwY7sTj7EgG7D/O5duE3XcInpqyxXjs9AH43UDcstJhybNM6A+QrKOadk6ZjJuARaNWWAgk8E1lPhnhbscRyl+fJ4DD24NTRLyh5Np0lK6m/lfyidx/Qzw3to5wMZPFH+BDX+4rt6qDcJgvmamallb9Mnis+hoGEiOUKOLX4hzbe+zIa5mQ/wnlUr9oD5CN333irejQCS7PBrkc//XC/nbh6GVGhjG3pt6EYul2Me17b013TNFV90dXSPZgxft02sCpgaW0T31/t3pxtpfdXebGOwKRUQKMT4xjzdBox43beNDs5bxMs6FeU4L5XFFEmKD5s=";

    private static final String VAL_NYX = "ewogICJ0aW1lc3RhbXAiIDogMTc5NjEzNTM1NTkwNSwKICAicHJvZmlsZUlkIiA6ICIxMGUzZmY0NDQ4NDA0MjM4OWY3ZmNjZGY5MzYwYzA0ZSIsCiAgInByb2ZpbGVOYW1lIiA6ICJBSV9BZ2VudCIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS85NGMxYzdmNjYwMGUzYjc4YmFiZGQ4YjA5OWRiZGY5ZDE2NjA0NTA0OTNiMjU3ZTUwOWYzYmIyYjRhYTcxNGZjIgogICAgfQogIH0KfQ==";
    private static final String SIG_NYX = "KpT4DLsxFLVpk+b5TS9xnjJqfeRpUwSO4f4w2gD4yr+C+lbd8Js9i/PDpg6DzJF/0wvz00zbfFVEmdOHuuVrFyo6RJul7kwzEtjwrswv9CVliuleXfhfGI6xIpVR2GmeLi214Mz6evU6c1GL9t+48Z0I7nmJH1FeHSr0bxJllCukQ6oNaZ4v+jbk910+ZJM8Iop8LkJXGeEPgBxE8lLSsx3iPbUp5hbnnDq31yM+gXf8Rz90+jOK3i0klIjaFc1XihAHgUZcwEOzDDU1bCJFCeK+lZtkVv6ONIjI/4J2U8572a+IaPKipxwESNQ+He0dyCYniw7PGc7eeXqaplb1Yh3quPf0XuWj6kOVoKcp9Ec9ijplW/K0GtT3bvc0xAm2+SDhFPjPmXEBa5fn3ZdoTjs8I4gXGdLbO0jDZekRZpzWFijvsXnBKvA1eOtL1RM0hMLPdyX5FD558M2wUQeB0g2tPDcsc0kQw2SULFS/qSxa9ecoWno7amf9gwzGDu+Q52/RscgteS8vK+HVliWZJfKFtUgQfvh5uBasCb/X+laljGDd6mm4LtHdKdFd6tXw197qrUOQPtpJBJuft/P7QkpUJvcv4eMBAV1WoYj7mSAdiy6S15SPOnFBRr5kXDZoHZiCPV0Wn38cEiSOluSe5mFPAyQOg0htkKoEaru9AEw=";

    private static final String VAL_RATS = "ewogICJ0aW1lc3RhbXAiIDogMTc5NjEzNTM2Mzk4MiwKICAicHJvZmlsZUlkIiA6ICJjOWZkZjFiMThhZGI0MGE3OTQwMzMyMTg3NThhZDJkMCIsCiAgInByb2ZpbGVOYW1lIiA6ICJfc3BhY2VfODAiLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvYWIyYjM4MDhkZWFhOTQ3MDE5YjE3ODJjMjY5NDdhMmVkNDdiMzcwMDc1OThkNGYzMjNhYjkzNTQ3YzY4NWQ2MSIKICAgIH0KICB9Cn0=";
    private static final String SIG_RATS = "F98Hb0q3Zezrr82Un+9Z4UR4ycdingLd06v0o0Pymc2SS4q6XQU4e29KZi7AwQkklkPFtxbBeGYvfTQfKlXbDV2YYitSgfXUqlkidJ/LkOZFMYw2sqzqu9DI6JakyQfs9DzATm3vg9GVaDxXLuCUvsjOq+SGh1FX8E7xic+Pk4PzvpmH4UGnAeE3qazz28rMge/WFgCJygVu97+n5R19DGvR7gNaOojIMKF3wDFJpYxPsKQdcM+X7BhYNUee33K5ZiQ8D/Qc2fITGTAKozqfCkYauFXaRLjSdCApUuT7IwWaRHb90vRgvatIOKYCVe0fKkjmrE7VxTzsvCz6cc0qsaB0QyfUkkiZ8SiEG7TzN60CSkUy0yHqM9ohdzEjW2pDD5qRxK4No8wLbR062q2cSGvNjPlE0zj0rdIB3ykfhsdrbHrpckAL5oCmfHz1QyYrycBWOhiKt8gj5ZrMiwxUeg9aEUESVHMUgq0g3E9z6aPMmsClJCLRv/ImYseMhV+BAHcfCh+3GaYIHCBSz2V9i8GSdf/1bIRNL/cPCAWXozkdPFFAhadSyWJCWuQgP8dDXRIoiHE6qbo+RbrTk3E2SmuY8VbtIBGJGHK8dcipG0yNwxJCIGUZHgml0Su20v2/wrQg8JZBAt3BupgOlvOyT3Zp8jA32eJV6560dJ7+HB8=";

    private static final String VAL_BRASS = "ewogICJ0aW1lc3RhbXAiIDogMTc5NjEzNTM3MjQ4NSwKICAicHJvZmlsZUlkIiA6ICJjOWM5YzkwOWIxNTI0ZDgzODY5NzU2OTE0M2JmNTY4OCIsCiAgInByb2ZpbGVOYW1lIiA6ICJ6dWtlbWF4IiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzIwMjk1YjVhMTlkNGFmNjhiMTg5ODBlZDg2NjAwOWVmMDA4NjNkODkzNzdlYWE1ZGUwNGJhYTc3NWMyMzU4NDUiCiAgICB9CiAgfQp9";
    private static final String SIG_BRASS = "J0+hAp9I0owsuI6gFXFtnge9vQQL0Q/hvA6aIhMpFQ0Uemsc8MWhCI0FVUODKL2XXFTts6eTlDKK0CYrRFm3rfWsGooncQmHFBstjYLAnnJjmUg8NQa10CsCIdRJD2ruuw4Q9t3dk+aST14wZz8qf4cSDHRXc6IQEPPviWDO8UQ6fQqYkVEh4E5wds+BozRtnPo5dzdbiff/znK051jqH0pB1gYpnPogRqdE3SxaKr3v5+Bt0RhHj0DBtIMv3L62GbgQr91q4iLJRVqvaoJRvbF9ZEbT0WWbnnV/upilNT+XMd9mBTCTgJl7EW7Cpdv6kAs5ao+Prk8R0Sfvjg7d5swl2AsOC9rYU5BZys1JCMUdQk6G/vtch0V70MDg2l3we+CN2110vnrzcxXDooxSXqDKFqakqsjp4U65fvx18okW2lIFaFYBRG6tjW8kyM8bYFsHJT+d/QBbD1d7Jk8WDk+nyT1ekr8edL/4u3pylHEAHJJO0xkXVu1XPDvwiW1HbC55XjrTeY27v0ErKIJ2CcaipaflVPrvPytUjDIDxM+P9QSl0MVooWflMhStep8uqzkJY/jjzEHNJweZ2ZSO5DphdEmHJ9nfPfQAPk6FI+Rd35tPalObhjgdZHll0SPCm4YELegKScqx87SsFfQk0K7Jy2BunWC/Bv4erVmB8Hg=";

    private static final String VAL_VANE = "ewogICJ0aW1lc3RhbXAiIDogMTc5NjEzNTM4MjEzOCwKICAicHJvZmlsZUlkIiA6ICJlOThhZTBlMTI5MDg0ZDA5OTk0MTg4N2Q2YTk0ZTI2NCIsCiAgInByb2ZpbGVOYW1lIiA6ICJTZXh5SGF1c2VNYXN0ZXIiLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvYjA0ZjhjYTVjNTQ1MDUwN2JhOThhN2UyZTU0ZWVmOWE2YTI2ZDU5MzM3MzE0ZDVkOTI1YWI4MzkwZGQ5NjcxZSIKICAgIH0KICB9Cn0=";
    private static final String SIG_VANE = "I1tlggh2B8fmkL/oCSftI93uWhlZ9VJAQ23ntlLm0KTJALHKiMCuCYGtoryhkaegNh7FY7l4SHPHa4FvatmaOCHqrfjs2h+53KbArBXnmF99A/AT9onxT78EY3LHGQosPniI/4vVqJM9lviEnO66eKFbiOrw6vosN0FGfOG0TUygYfbgsd6leTj7sRAflGWVniaB/5L5HKIUmMCsFxeQbl6vWLxtlE/i4XjOc6XfSx1gnCD2pNZhl2Jg0NAvqZP1Bhq+dvZeO71yWmzI9gkMSWFAeHatYli+UmzYfJZFAf+8cHiIt1VoXyEyrmigwgE4cUZFfuGqgIbgl503QGdsxc6Iv06DyYElz3tqrmGcbLyPPVJ6zO/uLdTH85Z2vx21EJfKXxV2usDwYbaFNY/JC7EX0fQoe/2CVrVUwxQSQ29VhHBF7BVOn9XAjRMen8DVS7befvtlcWfdyVNu5tktghassU2jrY/lJnB3l40anMGKakD7cCl7D88bikEs8klFaAT0FLVMXbr+ihTp9rSuphVQTMhpgaCseEXRExUV6owdLOTKjmc9lfyjjvkERbQluTrbv0pduQKcTMWkzn3/OtFQU0yCrqagWsA3kHEouDcQ0v4+VCGdH7cTZw/1fVmjFUES4ADkQ5paEW0iF5e34ZekFoLgzgbBixDcBteyFQw=";

    private static final String VAL_GIDEON = "ewogICJ0aW1lc3RhbXAiIDogMTc5NjEzNTM5MTE3MSwKICAicHJvZmlsZUlkIiA6ICJlNzVjZTk1MTc1OWI0MmVlYmY4ZmVjZDhhYjM0YjM2MyIsCiAgInByb2ZpbGVOYW1lIiA6ICJfS0tYRF8iLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNzFiOWU3Y2JmODkzMmE3MDYxMjdjNTQ1ZDVjMWI0NmU3OWEyMjJhMDVhOTVlMjA2ZjQ1NWMxN2YwMGI5YTU2ZiIKICAgIH0KICB9Cn0=";
    private static final String SIG_GIDEON = "IGDYTnlXDkqNoOGQMEU+ZUgZYN5fObLsXaYsIm0NUkmudYSQ9XxB0Kdegl9LGRiTUzk6AOcbv+83Bt5tkAf1QnNZRZUmdyEX6e2nK/Lm/brxU8NtBAAIQgE/bwiPR/4sK7GQWEpz+wImSWsY3zvapywYLsdzmgnSqigkcUa0muTNK2sMLX+hH+PVSUpxrZE9vuBOh2vKLy/NMfHILIqxmMIpsLPKp4la8jdmssgCQx9KXeLjaJ4E0VnG5LpjvtLDfbnOaOuWqxIBjTdPHub5IYHd1ueGTgehZjUXrOxKTYqbS1EGPfpvQU5Qrk8ub2awQGmfnbPJTmzcSSAOADF2RyDMkaCdCTYqJmIyK9cfiNjGfUAyGgW9B6RXcmNZtJcwrEhFZzNeahRC0mUGjTuxgluQZSQb6/z+spxtypKkk/Fg6YeY9e824RjvBjDv12fGyZndjtxO9aWopBN+HUM/LLeS9zSW9SQP8CRXYkXxVXv+q7jdKAubGMr1dr7gRvrKBGk+VzAwGDVJtQqj0C2YEwEQ3DZxgo/mHdCwWlIpalXJQSHyfnJ+mjLOMcskuMjtTwO7YXlbiXvx/3kQ8I+jwXHpbUe+RpN+qqscD75Kmej1IvPd/BYBd1rMu9urImXV+OB2jLuc33iALmD50BEOioTnHx5Ai92NvEGNk9+ZtAg=";

    private static final String VAL_BRUTUS = "ewogICJ0aW1lc3RhbXAiIDogMTc5NjEzNTM5OTQzNSwKICAicHJvZmlsZUlkIiA6ICJlMzZlMWFlNzY1NGE0NTdhYjMxMTBjMDY1OWMxNjlkMiIsCiAgInByb2ZpbGVOYW1lIiA6ICJjbG9tcCIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS82N2M0ZGJiZDk4MDFlZTQyMTRhMDE2NDMyMTk2YmE5YWZlZTU1MTI1ZTg5NzI2NTNmZmQyNjQ3MWU1NzA0ZTdlIgogICAgfQogIH0KfQ==";
    private static final String SIG_BRUTUS = "A8xcFfmikTYMpisDuFkB8lb7Lph1UNWb2LAnFVDFsXB3KNMv0rFN97Vl3lZDmlag9GwCr4drMNrSOi4Hs+Ie8FMmmg0nPb++iacBJRRnyHPA+1O6R/aHNPO2FcCTbpW7iFNWU8Fq8dkATvBHSXJJ6ju1jHkLk+2uGA0pjGOHYQXH9qDTWfl64/gx5iGyPvjy+CI5kFx52PUTB3g4TBCqFrOC9nseuZl5c05VZ8lob0xhd8F9q2wik1MWbtZUALQyh8aiHNBEsJhhesQfswx1Bp5K63gM6W6RekUesIz3Qhr/7m/zIeB1xKcmRR92tqo07t89GvFx692++Av581vOcNnBGtDDNyDgyEEE9P+uShS+B57jq8D2psBn2GBHQWxhr+Eb8QDIYbfBrgb0MBx7yPkwdAtOnzbH/j1ILW9TX4Rl0sInbqZZpZNQ/SNYN4+NAAIkCAKTZK2FMHWvcOMCYIgqKYcrGiII4yPJ3GTGpZyDfT82J2DyXn7008Ifypv87H74VnhcGd4G/eStsyoJWNSUvBfG6pkIw+banLZHspr90xO3lyO/fGgeu90YBPhDFhEe9MXr+/BNLZ88aMzKfPTHTavhuZkRHEWdUAfDf9vs8KGp18z4SJfNQ+XKqGVlQjLzkAOsM/IYdq2TW9DSEbfEbN2vTyhHQD73md2xJoU=";

    private static final String VAL_THORNE = "ewogICJ0aW1lc3RhbXAiIDogMTc5NjEzNTQwOTAzMCwKICAicHJvZmlsZUlkIiA6ICJjYTBkYWJjY2RmNjg0MjQxOWY2NTc3MzdlNmIzOGE1NSIsCiAgInByb2ZpbGVOYW1lIiA6ICJBR29sZW1XaXRoQVRvdGVtIiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzQzZWM1NDBkYjk3ODFkNTIyYTBlMmZhMDc0ZjIzZTAzOWI2MTkzYWFlNTRiNDkxNmU5NTkwZjQzOWQxNzc2MDciCiAgICB9CiAgfQp9";
    private static final String SIG_THORNE = "gUhXb969jmOT6xbgXm+KDyHvweKt+tvCAxv7qh23C6cdqtDcnaG9fDXSEr5uw6gDt72PiMymTgXtcLY075Nq5h223P+BKgByhWH11W3fXgaJwhV0Z6YnDWqLkUU80FvjRlPr5pTTZVtUnSuHBtwacw0tgoNiFDzx9MFlqMWspQoHG9n5ohB6bI7f1Ef6ziXHaQmUmnQH2JLmDJacoztOqptCPhUXN4/hT+YJ1HdCRr1lrkcvjW8VtrmWIHJZGQgpHhLuuxWCZva49MR4mj9QvU4xI375BgO2Sum2mgurB6n60JN8bZqnIpMGudh5ryZlJi4E/bEApd2KMNkwVDOTKlcrt9cI/XFklxelqh6Tntf8PGDCpWH5iaaSzMbB/bxDmABpXSNHvfZihu/mNX9R/QxD97QK6bKglo21H6hw17G7TbIoRqoCL99jUImbjrn9mu6fz0u0/tagoHcNSzuXz81O561jdQYgO8j9odzpdXmTH4OE5SFEjJTtawRKzI89J2NCAE3BSocRLl5jyvoJ8rCI4gV6SUszTzDrCagsrzcyRwnCBM57hJ6kXnzMiEmKidP7v8i5QZM4/Xricw8xzrvI7U1TrPwAM/oeM7zFr8z5QqwbYVG0D0nVtxL4o1acJJWnGL7riAbRt4tDiUiEZVzVhrNYVAtFTyWSH7I4rgE=";

    public static final List<SmugglerArchetype> SMUGGLER_ARCHETYPES = List.of(
            new SmugglerArchetype(
                    "kaelen", "Kaelen", "Chem-Runner", "&#34D399",
                    "smuggler_kaelen", VAL_KAELEN, SIG_KAELEN, Color.fromRGB(34, 64, 54), Material.RECOVERY_COMPASS,
                    "Clean Sump alchemy, low-profile drops & quiet back-alley routing.", 20,
                    List.of(
                            new OfferBlueprint("kaelen_residue", "sump_trench_residue", 2, 4, 2400, 16, "Sump Trench Vials"),
                            new OfferBlueprint("kaelen_catalyst", "infusion_catalyst", 1, 2, 8500, 22, "Crystal Socket Catalyst"),
                            new OfferBlueprint("kaelen_sumpstone", "abyssal_sump_stone", 3, 6, 1300, 14, "Refined Sump Stone"),
                            new OfferBlueprint("kaelen_alloy", "void_tempered_alloy", 1, 2, 5600, 20, "Void-Tempered Plate"),
                            new OfferBlueprint("kaelen_emp", "emp_charge", 1, 2, 2300, 18, "Silent EMP Charge")
                    )),
            new SmugglerArchetype(
                    "vex", "Vex", "Hardware Broker", "&#FBBF24",
                    "smuggler_vex", VAL_VEX, SIG_VEX, Color.fromRGB(78, 56, 32), Material.CLOCK,
                    "Priority 14s express couriers specializing in breach tools & grid gear.", 14,
                    List.of(
                            new OfferBlueprint("vex_emp", "emp_charge", 1, 3, 2250, 24, "Overclocked EMP Pack"),
                            new OfferBlueprint("vex_breach", "guild_breach_charge", 1, 2, 6200, 32, "Siege Breach Kit"),
                            new OfferBlueprint("vex_beacon", "guild_emp_beacon", 1, 1, 9800, 36, "Tactical Disruptor"),
                            new OfferBlueprint("vex_cable", "guild_relay_cable", 2, 5, 1900, 20, "Military Relay Spool"),
                            new OfferBlueprint("vex_ember", "chrono_ember", 1, 2, 4800, 28, "Ignition Chrono Ember")
                    )),
            new SmugglerArchetype(
                    "nyx", "Nyx", "Void Ferryman", "&#C084FC",
                    "smuggler_nyx", VAL_NYX, SIG_NYX, Color.fromRGB(48, 32, 74), Material.AMETHYST_SHARD,
                    "High-risk, high-yield contraband pulled from deep vaults.", 26,
                    List.of(
                            new OfferBlueprint("nyx_seal", "sovereign_seal_fragment", 1, 2, 11500, 48, "Imperial Seal Splinter"),
                            new OfferBlueprint("nyx_catalyst", "infusion_catalyst", 2, 3, 7900, 44, "Double Socket Prism"),
                            new OfferBlueprint("nyx_ember", "chrono_ember", 2, 4, 4200, 38, "Unstable Chrono Haul"),
                            new OfferBlueprint("nyx_alloy", "void_tempered_alloy", 2, 3, 5100, 42, "Smuggled Void Ingots"),
                            new OfferBlueprint("nyx_vein", "kouroush_vein_shard", 4, 6, 1150, 36, "Deep Vein Cluster")
                    )),
            new SmugglerArchetype(
                    "rats", "Rats", "Dock Scrapper", "&#38BDF8",
                    "smuggler_rats", VAL_RATS, SIG_RATS, Color.fromRGB(52, 60, 70), Material.COPPER_INGOT,
                    "Cheap bulk salvage torn straight off Imperial Spaceport skids.", 28,
                    List.of(
                            new OfferBlueprint("rats_vein", "kouroush_vein_shard", 5, 9, 980, 36, "Wholesale Vein Crate"),
                            new OfferBlueprint("rats_ore", "kouroush_ore_chunk", 4, 8, 1050, 42, "Scrap Ore Pallet"),
                            new OfferBlueprint("rats_stone", "abyssal_sump_stone", 6, 10, 880, 34, "Heavy Sump Slab Pile"),
                            new OfferBlueprint("rats_residue", "sump_trench_residue", 3, 5, 1950, 44, "Unlabeled Barrel Batch"),
                            new OfferBlueprint("rats_emp", "emp_charge", 2, 3, 2100, 40, "Salvaged EMP Bundle")
                    )),
            new SmugglerArchetype(
                    "brass", "Marrow", "Cartel Quartermaster", "&#FDE047",
                    "smuggler_brass", VAL_BRASS, SIG_BRASS, Color.fromRGB(82, 34, 42), Material.GOLD_INGOT,
                    "Bribed dock routes give minimal impound odds at Syndicate prices.", 22,
                    List.of(
                            new OfferBlueprint("brass_catalyst", "infusion_catalyst", 1, 2, 9900, 12, "Insured Catalyst Case"),
                            new OfferBlueprint("brass_seal", "sovereign_seal_fragment", 1, 1, 14500, 15, "Clean Seal Fragment"),
                            new OfferBlueprint("brass_alloy", "void_tempered_alloy", 2, 3, 6400, 10, "Vaulted Alloy Bars"),
                            new OfferBlueprint("brass_ember", "chrono_ember", 2, 3, 5400, 12, "Stabilized Chrono Ember"),
                            new OfferBlueprint("brass_vein", "kouroush_vein_shard", 3, 5, 1500, 8, "Bribe-Cleared Shards")
                    ))
    );

    public static final List<BountyArchetype> BOUNTY_ARCHETYPES = List.of(
            new BountyArchetype(
                    "vane", "Vane", "Iron-Debt Marshal", "&#EF4444",
                    "bounty_vane", VAL_VANE, SIG_VANE, Color.fromRGB(98, 22, 26), Material.NETHERITE_SWORD,
                    "Heavy Spaceport breaches and crimson sentinel takedowns.",
                    List.of(
                            new BountyContractSpec("vane_raid", "Spaceport Vault Raid", BountyKind.BREACH_PORT_CARGO, 1, "",
                                    9500, 12, "void_tempered_alloy", 2, "Slip past sentinels, breach Cargo Stash, and escape."),
                            new BountyContractSpec("vane_sentinels", "Crimson Sentinel Purge", BountyKind.HUNT_SENTINELS, 3, "",
                                    7500, 9, "emp_charge", 2, "Neutralize 3 Imperial Dock Sentinels patrolling the Spaceport."),
                            new BountyContractSpec("vane_quota", "Alloy Repossession", BountyKind.SUMP_QUOTA, 6, "abyssal_sump_stone",
                                    6000, 7, "chrono_ember", 1, "Deliver 6 Abyssal Sump Stones from Undercity digs.")
                    )),
            new BountyArchetype(
                    "gideon", "Gideon", "Sump Hound", "&#FB923C",
                    "bounty_gideon", VAL_GIDEON, SIG_GIDEON, Color.fromRGB(72, 48, 32), Material.CROSSBOW,
                    "Tracks deep sump haul quotas & quick ambush extraction jobs.",
                    List.of(
                            new BountyContractSpec("gideon_vein", "Kouroush Vein Harvest", BountyKind.SUMP_QUOTA, 6, "kouroush_vein_shard",
                                    6800, 8, "infusion_catalyst", 1, "Collect & turn in 6 Kouroush Vein Shards."),
                            new BountyContractSpec("gideon_ore", "Raw Ore Confiscation", BountyKind.SUMP_QUOTA, 5, "kouroush_ore_chunk",
                                    7200, 9, "void_tempered_alloy", 2, "Collect & turn in 5 Kouroush Ore Chunks."),
                            new BountyContractSpec("gideon_raid", "Dock Contraband Sweep", BountyKind.BREACH_PORT_CARGO, 1, "",
                                    8800, 10, "sump_trench_residue", 3, "Breach an impounded Spaceport cargo lock.")
                    )),
            new BountyArchetype(
                    "brutus", "Brutus", "Dock Breaker", "&#DC2626",
                    "bounty_brutus", VAL_BRUTUS, SIG_BRUTUS, Color.fromRGB(48, 28, 34), Material.NETHERITE_AXE,
                    "Brutal dock sweeps paying high coin for Crimson heads.",
                    List.of(
                            new BountyContractSpec("brutus_sentinels", "Dock Watch Slaughter", BountyKind.HUNT_SENTINELS, 4, "",
                                    11000, 13, "sovereign_seal_fragment", 1, "Eliminate 4 CRIMSON_MINION Dock Sentinels."),
                            new BountyContractSpec("brutus_alarms", "Grid Blindspot Strike", BountyKind.JAM_ALARMS, 2, "",
                                    8200, 10, "guild_breach_charge", 1, "Scramble 2 Spaceport Alarm Relays."),
                            new BountyContractSpec("brutus_raid", "Heavy Cargo Extraction", BountyKind.BREACH_PORT_CARGO, 1, "",
                                    9800, 12, "chrono_ember", 2, "Seize impounded Spaceport cargo under guard fire.")
                    )),
            new BountyArchetype(
                    "thorne", "Thorne", "Black-Ops Handler", "&#F43F5E",
                    "bounty_thorne", VAL_THORNE, SIG_THORNE, Color.fromRGB(64, 24, 46), Material.SPYGLASS,
                    "Precision relay sabotage & covert Spaceport intelligence runs.",
                    List.of(
                            new BountyContractSpec("thorne_alarms", "Signal Jamming Op", BountyKind.JAM_ALARMS, 1, "",
                                    5800, 7, "emp_charge", 2, "Disable a Spaceport Alarm Relay cleanly."),
                            new BountyContractSpec("thorne_residue", "Trench Reagent Bounty", BountyKind.SUMP_QUOTA, 4, "sump_trench_residue",
                                    8400, 10, "infusion_catalyst", 1, "Recover & deliver 4 Sump Trench Residues."),
                            new BountyContractSpec("thorne_sentinels", "Silent Perimeter Sweep", BountyKind.HUNT_SENTINELS, 2, "",
                                    6500, 8, "void_tempered_alloy", 1, "Neutralize 2 Imperial Dock Sentinels.")
                    ))
    );

    private SlumsUnderworldProfiles() {}

    public static SmugglerArchetype getSmugglerArchetype(String key) {
        for (SmugglerArchetype a : SMUGGLER_ARCHETYPES) {
            if (a.key().equalsIgnoreCase(key)) return a;
        }
        return SMUGGLER_ARCHETYPES.get(0);
    }

    public static BountyArchetype getBountyArchetype(String key) {
        for (BountyArchetype a : BOUNTY_ARCHETYPES) {
            if (a.key().equalsIgnoreCase(key)) return a;
        }
        return BOUNTY_ARCHETYPES.get(0);
    }

    public static long currentCycleEpoch(long manualOffset) {
        return (System.currentTimeMillis() / MARKET_ROTATION_MS) + manualOffset;
    }

    public static long secondsUntilNextRotation() {
        long rem = MARKET_ROTATION_MS - (System.currentTimeMillis() % MARKET_ROTATION_MS);
        return Math.max(1L, rem / 1000L);
    }

    /**
     * Generates deterministic-per-cycle unique offerings for a specific Smuggler NPC,
     * varying batch size, market price modifier, risk % and delivery time.
     */
    public static List<RolledSmugglerOffer> rollOffersForNpc(int npcId, SmugglerArchetype arch, long cycleEpoch) {
        Random rng = new Random((cycleEpoch * 73856093L) ^ (npcId * 19349663L) ^ arch.key().hashCode());
        List<OfferBlueprint> shuffled = new ArrayList<>(arch.pool());
        Collections.shuffle(shuffled, rng);

        List<RolledSmugglerOffer> rolled = new ArrayList<>();
        int count = Math.min(4, shuffled.size());
        for (int i = 0; i < count; i++) {
            OfferBlueprint bp = shuffled.get(i);
            int amt = bp.minAmount() >= bp.maxAmount()
                    ? bp.minAmount()
                    : bp.minAmount() + rng.nextInt(bp.maxAmount() - bp.minAmount() + 1);
            // Varied market swing: Hot Deal (0.78-0.88x), Fair (0.94-1.06x), Scarce/Tight (1.10-1.24x)
            int tierRoll = rng.nextInt(100);
            double mult;
            int riskMod;
            String badge;
            if (tierRoll < 28) {
                mult = 0.78 + rng.nextDouble() * 0.10;
                riskMod = rng.nextInt(9) - 2;
                badge = "&#34D399[Hot Deal]";
            } else if (tierRoll < 52) {
                mult = 0.90 + rng.nextDouble() * 0.12;
                riskMod = -6 - rng.nextInt(5);
                badge = "&#38BDF8[Safe Route]";
            } else if (tierRoll < 74) {
                mult = 0.85 + rng.nextDouble() * 0.14;
                riskMod = 6 + rng.nextInt(10);
                badge = "&#EF4444[High Risk]";
            } else {
                mult = 0.98 + rng.nextDouble() * 0.22;
                riskMod = rng.nextInt(7) - 3;
                badge = "&#FBBF24[Limited]";
            }

            double finalPrice = Math.max(400.0, Math.round((bp.baseUnitPrice() * amt * mult) / 50.0) * 50.0);
            int finalRisk = Math.max(5, Math.min(78, bp.baseRiskPct() + riskMod));
            int delay = Math.max(10, arch.deliveryDelaySeconds() + rng.nextInt(7) - 3);
            String qtyLabel = amt > 1 ? (bp.label() + " (x" + amt + ")") : bp.label();

            rolled.add(new RolledSmugglerOffer(
                    new SmugglerOffer(bp.id() + "_" + npcId, bp.itemId(), amt, finalPrice, finalRisk, qtyLabel),
                    delay,
                    badge
            ));
        }
        return rolled;
    }

    public static List<BountyContractSpec> rollContractsForHunter(int npcId, BountyArchetype arch, long cycleEpoch) {
        Random rng = new Random((cycleEpoch * 83492791L) ^ (npcId * 2971215073L) ^ arch.key().hashCode());
        List<BountyContractSpec> copy = new ArrayList<>(arch.pool());
        Collections.shuffle(copy, rng);
        return copy;
    }
}

package dc.dcessentials.modules.npc;

import dc.dccosmetics.DCCosmetics;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * Generates clean, human-editable YAML Cast and Story Arc defaults under
 * {@code plugins/DCEssentials/npc/cast/*.yml} and {@code plugins/DCEssentials/npc/arcs/*.yml}
 * on first boot without overwriting any admin customizations.
 */
public final class DefaultStoryContentSeeder {

    private DefaultStoryContentSeeder() {}

    public static void seedDefaultsIfMissing(File castDir, File arcsDir) {
        seedSanctuaryCast(new File(castDir, "sanctuary_allies.yml"));
        seedSlumsBlackmarketCast(new File(castDir, "slums_blackmarket.yml"));
        seedCasinoClubCast(new File(castDir, "casino_club_senators.yml"));
        seedCitadelCast(new File(castDir, "citadel_imperial.yml"));
        seedAbyssalCast(new File(castDir, "abyssal_sunken.yml"));

        seedAct1Sanctuary(new File(arcsDir, "act1_sanctuary_awakening.yml"));
        seedSideSanctuaryMentors(new File(arcsDir, "side_sanctuary_mentors.yml"));
        seedAct2SlumsBlackmarket(new File(arcsDir, "act2_slums_blackmarket.yml"));
        seedAct3CasinoClubSenators(new File(arcsDir, "act3_casino_club_senators.yml"));
        seedAct4PortGravityHeist(new File(arcsDir, "act4_port_gravity_heist.yml"));
        seedAct5AbyssalMemories(new File(arcsDir, "act5_abyssal_memories.yml"));
    }

    // =========================================================================
    // CAST SEEDING
    // =========================================================================

    private static void seedSanctuaryCast(File file) {
        if (file.exists()) return;
        YamlConfiguration cfg = new YamlConfiguration();
        addCast(cfg, "echo", "Echo", "Echo // Telemetry Conduit", "rebellion", "sanctuary", 1,
                "Cryo & Orientation Conduit", "END_CRYSTAL", "Spawn Hub (Central Plaza): welcome point beside spawn_main entry.",
                "PLAYER", List.of("Thermal readouts are stabilizing, Operative.", "Open /lore anytime to inspect active directives."));
        addCast(cfg, "corvus", "Corvus", "Commander Corvus", "rebellion", "sanctuary", 1,
                "Vanguard Resistance Commander", "AMETHYST_SHARD", "Spawn Hub (Central Plaza, main statue/dais overlooking courtyard).",
                "PLAYER", List.of("The Sovereign thinks history belongs to the Spire alone.", "Keep your Keystone cool when crossing rifts."));
        addCast(cfg, "kristoph", "Kristoph", "Forgemaster Kristoph", "rebellion", "forge", 1,
                "Head Artificer & Socket Engineer", "ANVIL", "Tech Forge (SE-Center of Spawn map: Forge House anvil bay).",
                "PLAYER", List.of("Sockets decide how far an alloy can sing.", "Bring Tesseract Cubes before every resonance surge."));
        addCast(cfg, "marion", "Marion", "Chemist Marion", "rebellion", "forge", 1,
                "Cryo & Thermal Regulator", "POTION", "Tech Forge (SE-Center near quenching basins / cauldrons).",
                "PLAYER", List.of("Overheated Keystones fracture under load.", "Water or powder snow dumps heat cleanly."));
        addCast(cfg, "lyra", "Lyra", "Archivist Lyra", "rebellion", "archives", 1,
                "Skills & Codex Archivist", "BOOKSHELF", "Library / Archives (North-Center academic wing near enchant tables).",
                "PLAYER", List.of("Spend earned skill XP wisely inside /skills.", "Every unlocked ability stacks silently behind combat."));
        addCast(cfg, "vivienne", "Vivienne", "Stylist Vivienne", "rebellion", "stylist", 1,
                "Couture & Wardrobe Quartermaster", "PINK_DYE", "Sanctuary Markets Salon (North strip boutiques).",
                "PLAYER", List.of("If we must dismantle an Empire, do it tailored.", "Type /wardrobe to preview tags, wings, and trails."));
        addCast(cfg, "valen", "Valen", "Auctioneer Valen", "casino", "auction", 1,
                "Grand Auction House Broker", "GOLD_INGOT", "Auction House (North Spawn plaza facing markets).",
                "PLAYER", List.of("Rare drops circulate through /ah every hour.", "Watch base stats before bidding on forged gear."));
        addCast(cfg, "aurelius", "Aurelius", "Banker Aurelius", "casino", "bank", 1,
                "Sanctuary Treasury & Guild Factor", "GOLD_BLOCK", "Bank House (East-Center Spawn wing).",
                "PLAYER", List.of("Guild Bastions need steady power & crystal reserves.", "Check /guild to coordinate with allies."));
        addCast(cfg, "hesper", "Hesper", "Seer Hesper", "rebellion", "observatory", 1,
                "Probability & RNG Astronomer", "ENDER_EYE", "Observatory Spire overlooking Spawn Plaza.",
                "PLAYER", List.of("Check /rng to inspect real drop tables.", "And /pity guarantees fortune eventually catches up."));
        addCast(cfg, "orion", "Orion", "Navigator Orion", "rebellion", "observatory", 1,
                "Celestial Waypoint Cartographer", "COMPASS", "Observatory upper balustrade beside Hesper.",
                "PLAYER", List.of("Your /profile Clearance unlocks deeper sectors.", "Never warp blind without checking destination risk."));
        addCast(cfg, "clara", "Clara", "Baker Clara", "rebellion", "bakery", 1,
                "Hearthstone Provisioner", "BREAD", "Bakery House (SW-Center Spawn terrace).",
                "PLAYER", List.of("Warm loaves settle nervous hands before a Slums drop.", "Fresh stamina buff trays cooling by the oven."));
        addCast(cfg, "valerius", "Valerius", "Champion Valerius", "rebellion", "colosseum", 1,
                "Snow Colosseum Tactician", "DIAMOND_SWORD", "Snow Colosseum (NW Snow biome arena gates).",
                "PLAYER", List.of("Steel tested on frost never bends in LowerCity.", "Try /skills combat unlocks before entering the ring."));
        addCast(cfg, "finn", "Finn", "Angler Finn", "rebellion", "fisherman", 1,
                "Bayou Dockmaster", "FISHING_ROD", "Fisherman House (West Swamp docks).",
                "PLAYER", List.of("Tides around the Swamp carry relics nobody claims.", "A patient cast beats rushing blind."));
        addCast(cfg, "thrum", "Thrum", "Foreman Thrum", "rebellion", "mines", 1,
                "Spruce Foothills Quarry Lead", "NETHERITE_PICKAXE", "Spruce Foothills Mines (South Spawn quarry mouth).",
                "PLAYER", List.of("Deep seams rattle before cave-ins.", "Refine crude ores before attempting Abyssal crystals."));
        addCast(cfg, "sylas", "Sylas", "Botanist Sylas", "rebellion", "farms", 1,
                "Terraced Farm Overseer", "WHEAT", "Terraced Farms (NE Spawn hillside fields).",
                "PLAYER", List.of("Clean soil heals faster than scarred basalt.", "Keep your /pass directives ticking while harvesting."));
        addCast(cfg, "elden", "Elden", "Hermit Elden", "rebellion", "ruins", 1,
                "Ancient Ruins Chronicler", "SOUL_LANTERN", "Dead Ruins (SW Spawn wasteland monuments).",
                "PLAYER", List.of("Chronos left fractures buried under the ash here.", "Keystones resonate twice as loud near broken obelisks."));
        addCast(cfg, "ronald", "Ronald", "Agent Ronald", "rebellion", "sanctuary", 1,
                "Field Dispatcher", "MAP", "Central Plaza courtyard side alcove.",
                "PLAYER", List.of("Routes to LowerCity close fast once alarms sound."));
        addCast(cfg, "vane", "Vane", "Quartermaster Vane", "rebellion", "sanctuary", 1,
                "Ration & Crate Supplier", "CHEST", "Central Plaza supply cart.",
                "PLAYER", List.of("Check DragonPass tiers inside /pass after missions."));
        addCast(cfg, "balthazar", "Balthazar", "Scholar Balthazar", "rebellion", "sanctuary", 1,
                "Clearance Inspector", "EXPERIENCE_BOTTLE", "Central Plaza clearance board.",
                "PLAYER", List.of("High Clearance opens velvet doors the Empire thought shut."));
        addCast(cfg, "jax", "Jax", "Courier Jax", "rebellion", "market", 1,
                "Bazaar Runner", "LEATHER_BOOTS", "Markets North crossing.",
                "PLAYER", List.of("Everyone in Spawn Plaza buys; nobody asks where cargo lands."));
        saveQuiet(cfg, file);
    }

    private static void seedSlumsBlackmarketCast(File file) {
        if (file.exists()) return;
        YamlConfiguration cfg = new YamlConfiguration();
        addCast(cfg, "prisoner404", "Prisoner 404", "Subject #404", "rebellion", "slums", 2,
                "Detention Block Breaker", "IRON_BARS", "Slums Entry Cell / Drain grates near /lc spawn.",
                "PLAYER", List.of("Watch the bunker sirens! Imperial patrols sweep every few minutes."));
        addCast(cfg, "nadia", "Nadia", "Signal Tech Nadia", "rebellion", "slums", 2,
                "Scanner & Door Splicer", "REPEATER", "Near the %dragoncote_slums_door_count% rotating doorway scanners in Slums.",
                "PLAYER", List.of("All %dragoncote_slums_door_count% hidden portal doors cycle silently — toss Aged Swiss Wedges to alley mice to reveal the live doorway."));
        addCast(cfg, "gideon", "Gideon", "Lookout Gideon", "rebellion", "slums", 2,
                "Alleyway Watchman", "SPYGLASS", "Slums scaffold overlooking main bunker lane.",
                "PLAYER", List.of("Ten bunkers hide below these pipes. Memorize the closest hatch."));
        addCast(cfg, "sorsha", "Sorsha", "Medic Sorsha", "rebellion", "slums", 2,
                "Safehouse Triage Nurse", "GOLDEN_APPLE", "Inside central Bunker shelter corner.",
                "PLAYER", List.of("Take a breath in the bunker until patrol boots pass overhead."));
        addCast(cfg, "rats", "Rats", "Scavenger Rats", "blackmarket", "slums", 2,
                "Dead Drop Runner", "BUNDLE", "Slums pipe junction beside Dead Drop crates.",
                "PLAYER", List.of("Dead Drops pop randomly across alleys — grab and vanish fast."));
        addCast(cfg, "twitch", "Twitch", "Tinkerer Twitch", "blackmarket", "slums", 2,
                "Scanner Jammer", "REDSTONE", "Shadowed archways past Bunker 3.",
                "PLAYER", List.of("High Smuggler Risk lures tougher sweeps — spend heat wisely."));
        addCast(cfg, "finch", "Finch", "Informant Finch", "blackmarket", "slums", 2,
                "Passage Courier", "PAPER", "Near the sealed tunnels leading across %dragoncote_slums_door_count% portal doors toward Room 1.",
                "PLAYER", List.of("Only one of the %dragoncote_slums_door_count% bay doors opens cleanly to Room 1 at a time — watch what the alley mice drag out for cheese."));
        addCast(cfg, "krux", "Krux", "Sapper Krux", "blackmarket", "port_blackmarket", 2,
                "EMP & Laser Breach Specialist", "TNT", "Facing the Slums/Port Holographic Laser Gate checkpoint.",
                "PLAYER", List.of("Lob an EMP Charge straight at the holographic emitters for a 30s window."));
        addCast(cfg, "shade", "Shade", "Broker Shade", "blackmarket", "port_blackmarket", 2,
                "Black Market Coordinator", "NETHERITE_SCRAP", "Black Market lower vault deck inside room1 structure (886, 115, -389).",
                "PLAYER", List.of("The core water elevator threads every Black Market & Port tier together."));
        addCast(cfg, "elevator_broker", "Riven", "Lift Operator Riven", "blackmarket", "port_blackmarket", 3,
                "Core Water Elevator Guide", "PRISMARINE_CRYSTALS", "Right beside the central water-elevator shaft inside Port/Blackmarket.",
                "PLAYER", List.of("Up takes you to Imperial customs manifests; down hides the Chop Shop."));
        addCast(cfg, "dockmaster_vance", "Vance", "Dockmaster Vance", "blackmarket", "port_blackmarket", 3,
                "Spaceport Landing Dispatcher", "BEACON", "Port first landing deck (room1, lowercity 886.58, 115.0, -389.64).",
                "PLAYER", List.of("Heavy crates lock down unless you lift 'em with a Gravity Gun."));
        addCast(cfg, "nyx", "Nyx", "Netrunner Nyx", "blackmarket", "port_blackmarket", 3,
                "Customs Ledger Decryptor", "AMETHYST_CLUSTER", "Chop Shop cyber-alcove off the lower water elevator floor.",
                "PLAYER", List.of("Senators skim dock tariffs straight into the VIP Lounge coffers."));
        addCast(cfg, "vector", "Vector", "Rigger Vector", "blackmarket", "port_blackmarket", 3,
                "Gravity Harness Engineer", "PISTON", "Cargo crane gantry on Port floor.",
                "PLAYER", List.of("Right-Click traps cargo in the beam; Left-Click punts it clear across the bay."));
        addCast(cfg, "roxy", "Roxy", "Quartermaster Roxy", "blackmarket", "port_blackmarket", 3,
                "Contraband Receiver", "CHEST_MINECART", "Smuggler drop chute behind Port pier 2.",
                "PLAYER", List.of("Launch the tagged freight here while Imperial guards sweep the outer jetty."));
        saveQuiet(cfg, file);
    }

    private static void seedCasinoClubCast(File file) {
        if (file.exists()) return;
        YamlConfiguration cfg = new YamlConfiguration();
        addCast(cfg, "valerio", "Valerio", "Director Valerio", "casino", "casino", 3,
                "Black Drift Pit Boss", "EMERALD", "Casino Main Drift Floor beside table games (Roulette / Blackjack / Poker).",
                "PLAYER", List.of("Never play empty-handed. Take a stack of starter chips on the house."));
        addCast(cfg, "slick", "Slick", "Dealer Slick", "casino", "casino", 3,
                "High-Roller Croupier", "GOLD_NUGGET", "Main Casino Roulette & Blackjack circle.",
                "PLAYER", List.of("Watch senators toss chips when they think nobody audits the felt."));
        addCast(cfg, "brutus", "Brutus", "Bouncer Brutus", "casino", "casino", 3,
                "Drift Security Chief", "IRON_CHESTPLATE", "Stairwell landing between Main Floor and Club corridor.",
                "PLAYER", List.of("Ring a service bell for a Butler or Club Girl — never disturb a performer mid-strut."));
        addCast(cfg, "garrick", "Garrick", "Auditor Garrick", "casino", "casino", 3,
                "House Chip Exchange", "SUNFLOWER", "Casino cashier counter near Drift doors.",
                "PLAYER", List.of("Senators wash Imperial kickbacks through high-denomination chips."));
        addCast(cfg, "velvet", "Velvet", "Mistress Velvet", "casino", "club_vip", 3,
                "Velvet Club & Catwalk Director", "AMETHYST_CLUSTER", "Club Floor near Bar (110.3, 131.0, 282.6) & Catwalk view (91..115, 131, 316).",
                "PLAYER", List.of("Tip our catwalk performers with respect, check the DJ booth, or summon a Butler from any bell."));
        addCast(cfg, "celeste", "Celeste", "Concierge Celeste", "casino", "casino_vip", 3,
                "VIP Lounge Greeter (#858)", "NETHER_STAR", "VIP Lounge threshold (lowercity 135.5, 138.0, 225.5).",
                "PLAYER", List.of("Velvet ropes lift only for operatives holding Clearance Lv.10+."));
        addCast(cfg, "darius", "Darius", "Host Darius", "casino", "club_vip", 3,
                "VIP Club Attendant (#934)", "ENDER_PEARL", "VIP Club entrance (lowercity 135.6, 138.0, 280.5).",
                "PLAYER", List.of("Privately rented booths upstairs hide half the Senate on any given night."));
        addCast(cfg, "senator_cassian", "Senator Cassian", "Sen. Cassian Vane", "empire", "casino_vip", 3,
                "Corrupt Senate Budget Chair", "GOLD_HELMET", "Upstairs VIP Lounge Table (lowercity ~114.0, 138.1, 196.5).",
                "PLAYER", List.of("Do you have a chip stack worthy of my ear, citizen, or an appointment?"));
        addCast(cfg, "senator_marcus", "Senator Marcus", "Sen. Marcus Thorne", "empire", "casino_vip", 3,
                "Imperial Tariff Whip", "GOLDEN_CARROT", "Adjacent VIP Lounge alcove beside Cassian.",
                "PLAYER", List.of("Every delayed dock inspection pays for another bottle of reserve champagne."));
        addCast(cfg, "senator_elena", "Senator Elena", "Sen. Elena Solis", "empire", "club_vip", 3,
                "Port Freight Magistrate", "WRITABLE_BOOK", "Inside VIP Club upstairs booth behind Darius (#934).",
                "PLAYER", List.of("Port cargo seals are fragile things — one leaked manifest sinks a career."));
        saveQuiet(cfg, file);
    }

    private static void seedCitadelCast(File file) {
        if (file.exists()) return;
        YamlConfiguration cfg = new YamlConfiguration();
        addCast(cfg, "kael", "Kael", "Commander Kael", "empire", "citadel", 4,
                "Defector Imperial Tactician", "NETHERITE_SWORD", "Citadel perimeter breach / Spire approach (ONLY Citadel/Port).",
                "PLAYER", List.of("Keep me far out of Slums patrols — my uniform draws fire if spotted."));
        addCast(cfg, "malakor", "Malakor", "Inquisitor Malakor", "empire", "citadel", 4,
                "Bastion Warden", "BLAZE_ROD", "Citadel courtyard checkpoint.",
                "PLAYER", List.of("Clearance is not an invitation."));
        addCast(cfg, "thorne", "Thorne", "Capt. Thorne", "empire", "citadel", 4,
                "Armory Prefect", "SHIELD", "Citadel lower bastion.",
                "PLAYER", List.of("Stand down at the barrier."));
        addCast(cfg, "vael", "Vael", "Arch-Scribe Vael", "empire", "citadel", 4,
                "Decree Keeper", "BOOK", "Citadel gallery hall.",
                "PLAYER", List.of("Every rift fluctuation is logged."));
        addCast(cfg, "ignis", "Ignis", "Pyre Captain Ignis", "empire", "citadel", 4,
                "Thermite Division", "MAGMA_CREAM", "Citadel inner rampart.",
                "PLAYER", List.of("Fire purges treason faster than steel."));
        addCast(cfg, "theta", "Theta", "Oracle Theta", "empire", "citadel", 4,
                "Temporal Array Monitor", "OBSIDIAN", "Before the Spire elevator.",
                "PLAYER", List.of("The Sovereign hears the Abyssal mirrors humming."));
        addCast(cfg, "emperor", "Sovereign", "The Temporal Sovereign", "empire", "spire", 4,
                "Lord of the Imperial Spire", "NETHERITE_HELMET", "Imperial Spire Throne Room.",
                "PLAYER", List.of("You fractured one drowning town to save a thousand."));
        saveQuiet(cfg, file);
    }

    private static void seedAbyssalCast(File file) {
        if (file.exists()) return;
        YamlConfiguration cfg = new YamlConfiguration();
        addCast(cfg, "kelvin", "Kelvin", "Quartermaster Kelvin", "abyssal", "abyssal", 4,
                "Abyssal Dive Outfitter", "TURTLE_HELMET", "Abyssal Sunken Town arrival dock (world: islands -49.4, 66.0, -27.5).",
                "PLAYER", List.of("Full Abyssal Diver Armor keeps lung pressure nominal; Jetpacks ride the low-G current."));
        addCast(cfg, "maren", "Maren", "Engineer Maren", "abyssal", "abyssal", 4,
                "Crystal & Refiner Specialist", "PRISMARINE_SHARD", "Beside 3-stage Toughness crystal shelves near Central Refiner in islands.",
                "PLAYER", List.of("Toughness crystals crack across three stages — let an Abyssal Magnet gather loose shards."));
        addCast(cfg, "archivist_solis", "Solis", "Mirror Keeper Solis", "abyssal", "abyssal", 4,
                "Refiner & Rift Transfer Warden", "END_CRYSTAL", "Beside the Central Refiner Monument & Rift Transfer Machine in islands.",
                "PLAYER", List.of("Refine ore at the Monument, then send clean loot home through the Transfer Stash."));
        addCast(cfg, "young_corvus_echo", "Corvus (Memory)", "Echo of Young Corvus", "abyssal", "abyssal", 4,
                "Sunken Town Childhood Memory", "AMETHYST_SHARD", "Placed beside Memory Mirrors inside islands Sunken Town ruins.",
                "PLAYER", List.of("The water rose faster than the bells could ring..."));
        saveQuiet(cfg, file);
    }

    // =========================================================================
    // STORY ARCS SEEDING (ACTS I - V + SIDE MENTORS)
    // =========================================================================

    private static void seedAct1Sanctuary(File file) {
        if (file.exists()) return;
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("arc.id", "act1_sanctuary_awakening");
        cfg.set("arc.title", "Act I: Fractured Sanctuary");
        cfg.set("arc.district", "sanctuary");
        cfg.set("arc.faction", "rebellion");
        cfg.set("arc.main_storyline", true);
        cfg.set("arc.sort_order", 10);
        cfg.set("arc.icon", "AMETHYST_SHARD");
        cfg.set("arc.summary", "Awaken in Sanctuary Plaza, master Keystones & Cryo Cooling at the Forge, train your Skills, and prepare to breach LowerCity.");

        int idx = 1;
        addStep(cfg, "a1_s1_echo_wake", idx++, "Signal Through Static", "echo", "echo_default",
                "", 0, "", 0,
                "Speak with Commander Corvus in Sanctuary Plaza.",
                "Check /lore anytime to track quests, districts, and memories.",
                "COMPASS",
                List.of(
                        "&fCryo stabilization complete. Welcome back to &bSanctuary&f, Operative.",
                        "&7Commander &3Corvus &7is waiting by the central dais. Use &b/lore &7whenever you want your mission dossier."
                ),
                List.of("&bRoute logged: &fCorvus is cleared to receive you at the Plaza dais."),
                "NONE", "none", 1, 16.0,
                250, 0, 100.0, "", 1, 30, "", 0.0, Map.of("rebellion", 2),
                "STAY", "", "corvus", "command");

        addStep(cfg, "a1_s2_corvus_briefing", idx++, "The Fractured World", "corvus", "corvus_default",
                "a1_s1_echo_wake", 0, "", 0,
                "Answer Corvus's briefing and claim the Resistance signal.",
                "Choose how your Operative introduces themselves to the Rebellion.",
                "AMETHYST_SHARD",
                List.of(
                        "&fHalf the Spire thinks the Rift collapsed cleanly. It didn't — LowerCity is crawling with sweeps.",
                        "&7How will you approach the coming campaign, Operative?"
                ),
                List.of("&aGood. &7Report to &6Forgemaster Kristoph &7at the Tech Forge (SE) and claim your first Keystone components."),
                "TALK_CHOICE", "none", 1, 16.0,
                500, 0, 100.0, "tesseract", 1, 45, "utility", 120.0, Map.of("rebellion", 5),
                "WALK_AND_ANCHOR", "corvus_forge_post", "kristoph", "forge");

        addChoice(cfg, "a1_s2_corvus_briefing", "tactical", "» [Tactical] Give me targets and forge specs.",
                "Signal discipline (+Rebellion Trust)",
                List.of("&fClean. Kristoph already cleared an anvil bay for you at the Forge."),
                List.of("stance_tactical"), List.of(), 0, "", false, 0, "", 0, 0, 0,
                Map.of("rebellion", 5), true, "Head SE to the Tech Forge and equip a Keystone.");
        addChoice(cfg, "a1_s2_corvus_briefing", "bold", "» [Bold] Tell the Sovereign we're already inside the wire.",
                "Aggressive bravado (+Underworld Clout, +Heat)",
                List.of("&eCareful. &7Bravado sells well in the Casino, less so near Citadel scanners."),
                List.of("stance_bold"), List.of(), 0, "", false, 0, "", 0, 0, 0,
                Map.of("underworld", 5, "imperial", 2), true, "Head SE to the Tech Forge and equip a Keystone.");

        addStep(cfg, "a1_s3_kristoph_keystone", idx++, "Attune The Matrix", "kristoph", "kristoph_default",
                "a1_s2_corvus_briefing", 0, "", 0,
                "Equip your Tesseract Keystone inside /profile and speak to Kristoph.",
                "Forgemaster Kristoph sits in the SE Tech Forge House.",
                "ANVIL",
                List.of(
                        "&fEvery weapon in the Citadel runs hot without a tuned Matrix.",
                        "&7Open &e/profile &7or &e/keystone&7, slot that &dTesseract Keystone&7, and inspect your open socket bays."
                ),
                List.of("&aNice fit. &7I slipped a &dTesseract Cube &7into your pack — Marion at the quenching basin needs to show you thermal venting."),
                "EQUIP_KEYSTONE", "any", 1, 24.0,
                600, 0, 100.0, "tesseract_cube", 1, 50, "crafting", 150.0, Map.of("rebellion", 4),
                "STAY", "", "marion", "forge");

        addStep(cfg, "a1_s4_marion_cryo", idx++, "Quench The Heat", "marion", "marion_default",
                "a1_s3_kristoph_keystone", 0, "", 0,
                "Submerge yourself in water or powder snow to vent Keystone Heat.",
                "Step into any Sanctuary pool, river, or powder snow patch.",
                "WATER_BUCKET",
                List.of(
                        "&fTriggering heavy Microcharge abilities spikes thermal load!",
                        "&7Step into &bwater or powder snow &7to practice emergency Cryo venting before heading north to Archives."
                ),
                List.of("&bThermal delta optimal! &7Take this &6Chrono Ember &7for later forging, and visit &dArchivist Lyra &7in the Library."),
                "SUBMERGE_CRYO", "water_or_snow", 1, 32.0,
                650, 0, 100.0, "chrono_ember", 1, 50, "seaborne", 150.0, Map.of("rebellion", 3),
                "STAY", "", "lyra", "archives");

        addStep(cfg, "a1_s5_lyra_skills", idx++, "Awaken Your Skills", "lyra", "lyra_default",
                "a1_s4_marion_cryo", 0, "", 0,
                "Open /skills and invest Skill XP until any Skill reaches Level 2+.",
                "Archivist Lyra studies in the North-Center Library.",
                "BOOKSHELF",
                List.of(
                        "&fHardware only carries half the fight — muscle memory does the rest.",
                        "&7Open &a/skills&7, train &eAgility, Mining, or Swords &7to at least &fLevel 2&7, and return with an &fInfusion Catalyst&f slot ready."
                ),
                List.of("&aPromising stride! &7Here is an &dInfusion Catalyst &7from the vault. Deliver it to &5Elden &7in the SW Dead Ruins next."),
                "SKILL_CHECK", "any:2", 2, 32.0,
                800, 0, 100.0, "infusion_catalyst", 1, 60, "agility", 220.0, Map.of("rebellion", 4),
                "STAY", "", "elden", "ruins");

        addStep(cfg, "a1_s6_elden_cube", idx++, "Charge The Rift Stone", "elden", "elden_default",
                "a1_s5_lyra_skills", 0, "", 0,
                "Infuse a Tesseract Cube into your Keystone Matrix (/keystone) near the Ruins.",
                "Hermit Elden meditates in the SW Dead Ruins.",
                "NETHER_STAR",
                List.of(
                        "&fFeel how thin the air tastes out past the broken obelisks?",
                        "&7Deposit a &dTesseract Cube &7into your &bKeystone Matrix &7(/keystone) so Microcharges flow cleanly."
                ),
                List.of("&5The resonance holds. &7Corvus wants you at &fClearance Lv.3+ &7and briefed on Slums access next."),
                "CHARGE_KEYSTONE", "tesseract_cube", 1, 32.0,
                950, 0, 100.0, "void_tempered_alloy", 1, 75, "rift", 250.0, Map.of("rebellion", 6),
                "STAY", "", "corvus", "command");

        addStep(cfg, "a1_s7_corvus_slums_gate", idx++, "Into LowerCity", "corvus", "corvus_forge_post",
                "a1_s6_elden_cube", 0, "", 0,
                "Inspect the Slums descent / reach LowerCity via /lc or the Sanctuary portal.",
                "Take the LowerCity portal or /lc to reach Prisoner 404.",
                "IRON_DOOR",
                List.of(
                        "&fYour Keystone hums clean and your forge basics are solid.",
                        "&7Head down into &eLowerCity Slums &7(/lc). &cPrisoner 404 &7was cut off near the drainage cells during last night's sweep."
                ),
                List.of("&aLowerCity vector confirmed. &7Locate &cPrisoner 404 &7and dive straight into Act II."),
                "REACH_SPOT", "world:lowercity", 1, 60.0,
                1200, 0, 100.0, "", 1, 100, "stealth", 260.0, Map.of("rebellion", 8),
                "STAY", "", "prisoner404", "slums");

        saveQuiet(cfg, file);
    }

    private static void seedSideSanctuaryMentors(File file) {
        if (file.exists()) return;
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("arc.id", "side_sanctuary_mentors");
        cfg.set("arc.title", "Side: Sanctuary Specialists");
        cfg.set("arc.district", "sanctuary");
        cfg.set("arc.faction", "rebellion");
        cfg.set("arc.main_storyline", false);
        cfg.set("arc.sort_order", 15);
        cfg.set("arc.icon", "BOOK");
        cfg.set("arc.summary", "Optional workshops around Sanctuary: Drop RNG & Pity, Wardrobe Couture, Auction House, Companions, and Colosseum.");

        int idx = 1;
        addStep(cfg, "side_hesper_rng", idx++, "Reading The Odds", "hesper", "hesper_default",
                "", 0, "", 0,
                "Learn about /rng, /pity, and lucky milestones from Hesper.",
                "Speak with Hesper at the Observatory above Spawn Plaza.",
                "ENDER_EYE",
                List.of(
                        "&fEvery drop on Dragoncote runs on transparent math — open &b/rng &fto inspect real odds and &d/pity &fto track guaranteed safety tracks.",
                        "&7Want to log an anomaly sighting in your Observatory ledger?"
                ),
                List.of("&bLogged. &7Remember: &d/pity &7never forgets an unlucky streak."),
                "TALK_CHOICE", "none", 1, 16.0,
                400, 0, 100.0, "", 1, 35, "", 0.0, Map.of("rebellion", 3),
                "STAY", "", "vivienne", "observatory");
        addChoice(cfg, "side_hesper_rng", "ack_rng", "» Tell me when my Pity guarantee pops.",
                "Unlock RNG/Pity tip & XP",
                List.of("&7Once a track fills, claim your guaranteed drop straight from &d/pity&7!"),
                List.of("learned_rng_pity"), List.of(), 0, "", false, 0, "", 0, 0, 0,
                Map.of("rebellion", 2), true, "Speak with Vivienne at the North Markets Salon next.");

        addStep(cfg, "side_vivienne_wardrobe", idx++, "Sanctuary Couture", "vivienne", "vivienne_default",
                "side_hesper_rng", 0, "", 0,
                "Review Wardrobe cosmetics & Grand Auction House etiquette with Vivienne & Valen.",
                "Markets & Auction House sit side-by-side at North Spawn.",
                "PINK_DYE",
                List.of(
                        "&fUnlock chat colors, player tags, and particle trails inside &d/wardrobe&f.",
                        "&7And next door, Auctioneer Valen runs the &eGrand Auction House &f(/ah) — never confuse forged rares with counterfeits!"
                ),
                List.of("&dFabulous. &7Looking sharp raises morale across the whole Sanctuary."),
                "TALK_CHOICE", "none", 1, 16.0,
                450, 0, 100.0, "", 1, 35, "barter", 120.0, Map.of("rebellion", 2),
                "STAY", "", "valerius", "stylist");
        addChoice(cfg, "side_vivienne_wardrobe", "style_check", "» Style noted — where do we claim DragonPass & Companions?",
                "Learn /pass and /pets",
                List.of("&7DragonPass lives under &6/pass &7for seasonal progression, and loyal Companions await inside &b/pets&7!"),
                List.of("learned_wardrobe_pass"), List.of(), 0, "", false, 0, "", 0, 0, 0,
                Map.of("rebellion", 2), true, "Visit Champion Valerius in the NW Snow Colosseum.");

        addStep(cfg, "side_valerius_sparring", idx++, "Colosseum Readiness", "valerius", "valerius_default",
                "side_vivienne_wardrobe", 0, "", 0,
                "Slay 4 hostile mobs to prove Sanctuary combat readiness.",
                "Champion Valerius guards the NW Snow Colosseum gates.",
                "DIAMOND_SWORD",
                List.of(
                        "&fKeystones mean nothing if you freeze when swords swing!",
                        "&7Drop &c4 hostiles &7outside the walls and bring back clean blade telemetry."
                ),
                List.of("&aCrisp footwork. &7You are ready for LowerCity heat."),
                "SLAY_MOB", "any", 4, 64.0,
                900, 2, 100.0, "", 1, 60, "sword", 260.0, Map.of("rebellion", 5),
                "STAY", "", "", "colosseum");

        saveQuiet(cfg, file);
    }

    private static void seedAct2SlumsBlackmarket(File file) {
        if (file.exists()) return;
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("arc.id", "act2_slums_blackmarket");
        cfg.set("arc.title", "Act II: Shadows of LowerCity");
        cfg.set("arc.district", "slums");
        cfg.set("arc.faction", "blackmarket");
        cfg.set("arc.main_storyline", true);
        cfg.set("arc.sort_order", 20);
        cfg.set("arc.icon", "REDSTONE_TORCH");
        cfg.set("arc.summary", "Survive Imperial bunker sweeps, track the live Black Market portal across %dragoncote_slums_door_count% rotating doors with Slums alley mice, scavenge Dead Drops, EMP a Laser Gate, and uncover the Water Elevator.");

        int idx = 1;
        addStep(cfg, "a2_s1_prisoner_bunkers", idx++, "Beneath The Sweeps", "prisoner404", "prisoner404_default",
                "a1_s7_corvus_slums_gate", 0, "", 0,
                "Meet Prisoner 404 in Slums & locate Nadia by the rotating door scanners.",
                "Prisoner 404 hides near the LowerCity Slums arrival grates.",
                "IRON_BARS",
                List.of(
                        "&fKeep your head low — Imperial Patrols sweep the main Slums alleys regularly.",
                        "&7When sirens flare, duck into a bunker and keep calm. Signal Tech &bNadia &7is mapping the &c%dragoncote_slums_door_count% rotating doorway &7scanners nearby."
                ),
                List.of("&eCipher shared. &7Make your way to Nadia before the scanner cycle locks."),
                "NONE", "none", 1, 18.0,
                1100, 0, 100.0, "", 1, 60, "stealth", 220.0, Map.of("rebellion", 4),
                "STAY", "", "nadia", "slums");

        addStep(cfg, "a2_s2_nadia_scanners", idx++, "Breach Room One", "nadia", "nadia_default",
                "a2_s1_prisoner_bunkers", 0, "", 0,
                "Track the active doorway among %dragoncote_slums_door_count% rotating scanners and reach the Room 1 Black Market deck.",
                "Toss an Aged Swiss Wedge to Slums alley mice to pinpoint the live doorway, or scan the %dragoncote_slums_door_count% hidden bays to reach Room 1.",
                "REPEATER",
                List.of(
                        "&fThe Black Market portal shifts secretly between &e%dragoncote_slums_door_count% hidden doors &f— feed an &eAged Swiss Wedge &fto the alley mice to sniff out the live doorway, then step onto its scanner to breach &bRoom 1&f.",
                        "&7Ride the unlocked hover-bike straight into the &6Spaceport & Black Market &7structure at &eRoom 1&7!"
                ),
                List.of("&aScanner tricked! &7Talk to &6Scavenger Rats &7near the crates to sniff out Dead Drops."),
                "REACH_SPOT", "room1", 1, 16.0,
                1350, 0, 100.0, "", 1, 70, "agility", 260.0, Map.of("underworld", 5, "rebellion", 3),
                "STAY", "", "rats", "slums");

        addStep(cfg, "a2_s3_rats_deaddrops", idx++, "Dead Drop Hustle", "rats", "rats_default",
                "a2_s2_nadia_scanners", 0, "", 0,
                "Check in with Sapper Krux before the Holographic Laser Gate checkpoint.",
                "Dead Drops (drop_1..15) spawn across Slums; high Risk draws heat.",
                "BUNDLE",
                List.of(
                        "&fSmugglers stash timed &eDead Drops &fall through these tunnels — watch your Smuggler Risk percentage or patrols double up!",
                        "&7Tell &cKrux &7by the Holographic Laser Gate you're clearing his path."
                ),
                List.of("&eHeh. Krux has been itching to test his new toy on Imperial optics."),
                "TALK_CHOICE", "none", 1, 18.0,
                1200, 0, 100.0, "emp_charge", 2, 75, "", 0.0, Map.of("underworld", 6),
                "STAY", "", "krux", "port_blackmarket");
        addChoice(cfg, "a2_s3_rats_deaddrops", "grab_emp", "» Hand over those EMP Charges — I'll kill the Laser Gate myself.",
                "Receive 2x EMP Charge",
                List.of("&aCatch! Two live &eEMP Charges&a. Aim right at the Laser Gate emitters when Krux gives the mark."),
                List.of("received_emp_pack"), List.of(), 0, "", false, 0, "", 0, 0, 0,
                Map.of("underworld", 4), true, "Speak with Sapper Krux and fire an EMP Charge at a Laser Gate!");

        addStep(cfg, "a2_s4_krux_emp_gate", idx++, "Silence The Beams", "krux", "krux_default",
                "a2_s3_rats_deaddrops", 0, "", 0,
                "Hit any Holographic Laser Gate with an EMP Charge to trigger a 30s shutdown.",
                "Right-click / throw your EMP Charge at an active Laser Gate.",
                "REDSTONE_TORCH",
                List.of(
                        "&fThose holographic beams will slice clear through light armor AND alert Imperial Enforcers!",
                        "&7Detonate an &eEMP Charge &7at the gate — it buys &b30 seconds &7of dark wire before guards swarm!"
                ),
                List.of("&cBoom — grid flatlined! &7Get inside before backup seals the shaft. Broker &5Shade &7wants words by the elevator."),
                "FIRE_EMP", "any", 1, 24.0,
                1800, 0, 100.0, "", 1, 100, "stealth", 340.0, Map.of("underworld", 8, "rebellion", 4),
                "STAY", "", "shade", "port_blackmarket");

        addStep(cfg, "a2_s5_shade_water_elevator", idx++, "The Water Core", "shade", "shade_default",
                "a2_s4_krux_emp_gate", 0, "", 0,
                "Ride the central Water Elevator inside the Port/Blackmarket structure & meet Lift Operator Riven.",
                "Anchor inside room1 structure (lowercity 886.6, 115.0, -389.6) center water column.",
                "PRISMARINE_CRYSTALS",
                List.of(
                        "&fWelcome to the real spine of LowerCity: Port freight on the landing deck, Chop Shop below, all threaded by one &bWater Elevator&f.",
                        "&7Speak with &dRiven &7beside the water core, grab these forged Senate freight ledgers, and take a &6Casino VIP Pass &7for Act III!"
                ),
                List.of("&dDeal inked. &7Slip out to &eThe Black Drift Casino &7and find Pit Boss &6Valerio&7."),
                "TALK_CHOICE", "none", 1, 20.0,
                2200, 3, 100.0, "casino_vip_pass", 1, 110, "agility", 280.0, Map.of("underworld", 10, "rebellion", 4),
                "STAY", "", "valerio", "casino");
        addChoice(cfg, "a2_s5_shade_water_elevator", "take_ledger", "» Take the leaked Port Freight Ledger & Casino Pass.",
                "Unlocks Senate Blackmail proof in Act III",
                List.of("&bLedger stashed! &7Those numbers prove Imperial Senators are laundering cargo fees right inside the VIP Lounge."),
                List.of("bm_freight_ledger", "casino_vip_lead"), List.of(), 0, "", false, 0, "", 0, 0, 0,
                Map.of("rebellion", 5, "underworld", 5), true, "Take Valerio's VIP Pass to The Black Drift Casino!");

        saveQuiet(cfg, file);
    }

    private static void seedAct3CasinoClubSenators(File file) {
        if (file.exists()) return;
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("arc.id", "act3_casino_club_senators");
        cfg.set("arc.title", "Act III: Velvet, Chips & Treason");
        cfg.set("arc.district", "casino_club");
        cfg.set("arc.faction", "casino");
        cfg.set("arc.main_storyline", true);
        cfg.set("arc.sort_order", 30);
        cfg.set("arc.icon", "EMERALD");
        cfg.set("arc.summary", "Play The Black Drift with starter chips, tour Velvet Club & Catwalk performers, pass VIP Lounge Clearance checks, and squeeze corrupt Imperial Senators.");

        int idx = 1;
        addStep(cfg, "a3_s1_valerio_starter_chips", idx++, "House Credit", "valerio", "valerio_default",
                "a2_s5_shade_water_elevator", 0, "", 0,
                "Accept starter Casino Chips from Valerio and try a floor interaction or Butler bell.",
                "Valerio oversees the main Drift tables in LowerCity.",
                "EMERALD",
                List.of(
                        "&fNew face with clean shoes? Take &a5x $100 Starter Chips &fon the house — try Roulette, Poker, Stairs, or Crash.",
                        "&7Or press a &eDesk Bell &7to summon a Butler! Once warmed up, check &dMistress Velvet &7inside the &dVelvet Club&7."
                ),
                List.of("&6Smart money moves quietly. &7Take another $500 Chip into Velvet Club and learn who owns the politicians upstairs."),
                "CASINO_TIP_OR_PLAY", "any", 1, 30.0,
                1500, 1, 500.0, "", 1, 90, "barter", 260.0, Map.of("underworld", 6),
                "STAY", "", "velvet", "casino_club");

        addStep(cfg, "a3_s2_velvet_club_guide", idx++, "Velvet & Spotlight", "velvet", "velvet_default",
                "a3_s1_valerio_starter_chips", 0, "", 0,
                "Listen to Velvet's Club & Catwalk guide and tip a performer or ring a VIP bell.",
                "Velvet stands near Club Bar (110.3, 131.0, 282.6) & Catwalk poles (X=96/103/110, Z=317).",
                "AMETHYST_CLUSTER",
                List.of(
                        "&dWelcome to the Velvet Club, darling. &7Look down the runway: &dAbbie, Kira, Bianca, Sasha, Minty, Camila, Landon, and Dante &7work those three poles night and day.",
                        "&7Want a private drink or chips? Ring any &6Desk Bell &7for our Club Girls & Butlers, drop by the &bDJ Booth&7, and tip a performer cleanly — &cBouncer Brutus &7hates handsy amateurs!"
                ),
                List.of("&dSmooth operator. &7Word is &eSenator Cassian &7is sweating bourbon upstairs behind &eConcierge Celeste (#858)&7."),
                "CASINO_TIP_OR_PLAY", "club_performer_or_bell", 1, 35.0,
                1800, 2, 500.0, "", 1, 100, "", 0.0, Map.of("underworld", 5),
                "STAY", "", "celeste", "casino_club");

        addStep(cfg, "a3_s3_celeste_vip_clearance", idx++, "Behind Velvet Ropes", "celeste", "celeste_default",
                "a3_s2_velvet_club_guide", 10, "", 0,
                "Meet Concierge Celeste (VIP Lounge 135.5, 138.0, 225.5) with Clearance Lv.10+.",
                "Clearance Lv.10+ unlocks the upstairs VIP Lounge without bouncer kickback.",
                "NETHER_STAR",
                List.of(
                        "&fEvening, Guest. Only operatives of &eClearance Lv.10+ &fclear the VIP Lounge stairs.",
                        "&7Let me scan your dossier... &aCleared. &fSenator Cassian Vane is seated at the corner mahogany table (&e114, 138.1, 196&f)."
                ),
                List.of("&6Mind the champagne glasses. &7Cassian folds quick if you hit where his pockets hurt."),
                "CLEARANCE_GATE", "10", 10, 12.0,
                1000, 0, 100.0, "", 1, 80, "", 0.0, Map.of("underworld", 3),
                "STAY", "", "senator_cassian", "casino_club");

        addStep(cfg, "a3_s4_senator_cassian", idx++, "Buying The Budget", "senator_cassian", "senator_cassian_default",
                "a3_s3_celeste_vip_clearance", 10, "", 0,
                "Choose how to extract the Spaceport Cargo Codes from Corrupt Senator Cassian.",
                "Bribe with $500+ Chips, Blackmail with Shade's Freight Ledger, or Threat-Leak.",
                "GOLD_HELMET",
                List.of(
                        "&eWho let riffraff past Celeste?! Wait — lower your voice, do you know how much tonight's Senate vote costs me?",
                        "&7State your price or step away from my table."
                ),
                List.of("&cFine... take the encrypted manifest key. &7If &eSenator Elena &7in the VIP Club asks, we never shared a glass."),
                "TALK_CHOICE", "none", 1, 16.0,
                2500, 0, 100.0, "", 1, 140, "", 0.0, Map.of(),
                "STAY", "", "senator_elena", "casino_club");
        addChoice(cfg, "a3_s4_senator_cassian", "bribe_chips", "» [Bribe: $500 Chips] Slide a velvet chip stack across the felt for the Port manifest.",
                "Requires $500+ Casino Chip item (Consumed) | +Underworld Clout, -Imperial Heat",
                List.of("&eHah! Someone who speaks fluent currency. &7The Spaceport landing codes are yours, friend."),
                List.of("cassian_bribed", "port_manifest_code"), List.of(), 500.0, "", true, 0, "", 0, 0, 0,
                Map.of("underworld", 10, "imperial", -5), true, "Take Host Darius's hall (#934) into VIP Club to meet Senator Elena.");
        addChoice(cfg, "a3_s4_senator_cassian", "blackmail_ledger", "» [Blackmail: Port Ledger] Mention Shade's dock kickback numbers on page four.",
                "Requires Shade's Port Freight Ledger flag (Act II) | Massive Rebellion Trust!",
                List.of("&cW-where did you scrape those customs totals?! Keep them out of the archives — take the Port bypass code!"),
                List.of("cassian_blackmailed", "port_manifest_code"), List.of("bm_freight_ledger"), 0, "", false, 0, "", 0, 0, 0,
                Map.of("rebellion", 14, "imperial", 4), true, "Confront Senator Elena inside the VIP Club next.");
        addChoice(cfg, "a3_s4_senator_cassian", "leak_rebellion", "» [Rebellion Leak] Pocket his cipher publicly & transmit straight to Corvus.",
                "High Rebellion Trust, +Imperial Heat (Security Alert)",
                List.of("&cGuard! Stop that— no, too late, the relay already pinged Sanctuary!"),
                List.of("cassian_leaked", "port_manifest_code"), List.of(), 0, "", false, 0, "", 0, 0, 0,
                Map.of("rebellion", 12, "imperial", 10, "underworld", -3), true, "Slip into VIP Club past Darius (#934) before alerts reach the dock!");

        addStep(cfg, "a3_s5_elena_vip_club", idx++, "The Senator's Ledger", "senator_elena", "senator_elena_default",
                "a3_s4_senator_cassian", 10, "", 0,
                "Confront Senator Elena behind Darius's VIP Club threshold (135.6, 138.0, 280.5).",
                "VIP Club entrance sits at lowercity 135.6, 138.0, 280.5 (#934).",
                "WRITABLE_BOOK",
                List.of(
                        "&fCassian folded faster than dry parchment. You want to know where those Citadel cargo containers actually fly?",
                        "&7Take the route back to &bRoom 1 — Spaceport & Blackmarket Docks&f. Tell Dockmaster &6Vance &7Elena cancelled tonight's inspection."
                ),
                List.of("&aSigned & sealed. &7Head back to the &6Spaceport first landing deck (room1)&7 for Act IV!"),
                "NONE", "none", 1, 20.0,
                2800, 0, 100.0, "", 1, 150, "barter", 300.0, Map.of("rebellion", 6, "underworld", 5),
                "STAY", "", "dockmaster_vance", "port_blackmarket");

        saveQuiet(cfg, file);
    }

    private static void seedAct4PortGravityHeist(File file) {
        if (file.exists()) return;
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("arc.id", "act4_port_gravity_heist");
        cfg.set("arc.title", "Act IV: Spaceport Gravity Heist");
        cfg.set("arc.district", "port_blackmarket");
        cfg.set("arc.faction", "blackmarket");
        cfg.set("arc.main_storyline", true);
        cfg.set("arc.sort_order", 40);
        cfg.set("arc.icon", "BEACON");
        cfg.set("arc.summary", "Infiltrate the unified Spaceport & Blackmarket tower at room1, evade Imperial cargo guards, and hijack freight with the Gravity Gun.");

        int idx = 1;
        addStep(cfg, "a4_s1_vance_dock_brief", idx++, "First Landing", "dockmaster_vance", "dockmaster_vance_default",
                "a3_s5_elena_vip_club", 10, "", 0,
                "Take the Gravity Gun from Dockmaster Vance at room1 (886.6, 115.0, -389.6).",
                "Dockmaster Vance awaits at the Port/Blackmarket first landing section.",
                "BEACON",
                List.of(
                        "&fImperial Cargo Guards march along every pier right outside this bulkhead, and the Black Market water elevator hums behind us.",
                        "&7Take this &dGravity Gun &7(&bRight-Click &7Tractor Beam locks objects/freight, &cLeft-Click &7kinetic-launches them!)."
                ),
                List.of("&bLocked & armed. &7Go see Rigger &6Vector &7on the gantry and test your launch trajectory!"),
                "NONE", "none", 1, 18.0,
                2500, 0, 100.0, "gravity_gun", 1, 120, "", 0.0, Map.of("underworld", 8),
                "STAY", "", "vector", "port_blackmarket");

        addStep(cfg, "a4_s2_vector_gravity_heist", idx++, "Kinetic Contraband", "vector", "vector_default",
                "a4_s1_vance_dock_brief", 10, "", 0,
                "Use the Gravity Gun (Right-Click grab + Left-Click launch) at the Port piers.",
                "Lock & launch 3 loads/targets using the Gravity Gun.",
                "PISTON",
                List.of(
                        "&fHold &bRight-Click &fon the &dGravity Gun &fto suspend Imperial crates or stray patrols in zero-G tether —",
                        "&7then snap &cLeft-Click &7to hurl them toward &6Roxy's &7smuggler pier chute!"
                ),
                List.of("&aClean ballistic curve! &7Look who slipped up the Black Market water elevator — Commander &cKael&7!"),
                "PORT_GRAVITY_HEIST", "gravity_gun", 3, 40.0,
                3500, 0, 100.0, "", 1, 160, "utility", 400.0, Map.of("underworld", 10, "rebellion", 6),
                "STAY", "", "kael", "citadel");

        addStep(cfg, "a4_s3_kael_citadel_turn", idx++, "Echoes Beneath Steel", "kael", "kael_default",
                "a4_s2_vector_gravity_heist", 12, "", 0,
                "Parley with Commander Kael near Citadel / upper freight relay & set course for Abyssal.",
                "Kael operates Strictly outside Slums patrols (Citadel / Port border).",
                "NETHERITE_SWORD",
                List.of(
                        "&fLower your weapon. Half those manifests you stole weren't weapons — they were dive gear Bound for the &bAbyssal Sunken Town&f.",
                        "&7Corvus's childhood home lies submerged in &bworld 'islands'&7. Dive there before the Sovereign purges the last Memory Mirror!"
                ),
                List.of("&bAbyssal coordinates transferred! &7Meet Dive Quartermaster &9Kelvin &7in the Sunken Town (Act V)."),
                "TALK_CHOICE", "none", 1, 20.0,
                4000, 0, 100.0, "abyssal_magnet", 1, 180, "", 0.0, Map.of("rebellion", 8, "imperial", -5),
                "STAY", "", "kelvin", "abyssal");
        addChoice(cfg, "a4_s3_kael_citadel_turn", "trust_kael", "» Why warn us now, Commander? Who flooded the Sunken Town?",
                "Unlock Act V Abyssal Dive briefing + Abyssal Magnet",
                List.of("&fAsk the water itself. Take this &bAbyssal Magnet &fand see what Corvus left behind down in the mirrors."),
                List.of("kael_allied", "abyssal_access"), List.of(), 0, "", false, 0, "", 0, 0, 0,
                Map.of("rebellion", 6), true, "Enter Abyssal Sunken Town (/warp abyssal) to meet Kelvin.");

        saveQuiet(cfg, file);
    }

    private static void seedAct5AbyssalMemories(File file) {
        if (file.exists()) return;
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("arc.id", "act5_abyssal_memories");
        cfg.set("arc.title", "Act V: Sunken Memories & Reckoning");
        cfg.set("arc.district", "abyssal");
        cfg.set("arc.faction", "abyssal");
        cfg.set("arc.main_storyline", true);
        cfg.set("arc.sort_order", 50);
        cfg.set("arc.icon", "AMETHYST_CLUSTER");
        cfg.set("arc.summary", "Master Abyssal Diver Armor & Jetpack flight in world 'islands', shatter 3-Stage Toughness Crystals, refine & extract via Rift Transfer, unlock Corvus's 8 Childhood Memory Mirrors, and confront the Temporal Sovereign.");

        int idx = 1;
        addStep(cfg, "a5_s1_kelvin_diver_gear", idx++, "Low-Gravity Plunge", "kelvin", "kelvin_default",
                "a4_s3_kael_citadel_turn", 12, "", 0,
                "Speak with Kelvin in Abyssal Sunken Town (world: islands) & equip Abyssal dive hardware.",
                "Kelvin awaits on the Sunken Town arrival platform (-49.4, 66.0, -27.5).",
                "TURTLE_HELMET",
                List.of(
                        "&bWelcome to the Sunken Town, Operative. &7Down here you'll need a &9Full Abyssal Diver Armor Set &7to survive the trench —",
                        "&7and an &bAbyssal Jetpack &7to vault cleanly across sunken roofs in low gravity! Hold your &eAbyssal Magnet &7while mining."
                ),
                List.of("&bPressure sealed. &7Find Engineer &3Maren &7among the glowing crystal reefs."),
                "REACH_SPOT", "world:islands", 1, 80.0,
                3000, 0, 100.0, "", 1, 140, "seaborne", 350.0, Map.of("rebellion", 5),
                "STAY", "", "maren", "abyssal");

        addStep(cfg, "a5_s2_maren_crystals", idx++, "Three-Stage Fracture", "maren", "maren_default",
                "a5_s1_kelvin_diver_gear", 12, "", 0,
                "Shatter 4 Abyssal Crystal Nodes across their 3 Toughness Stages in Sunken Town.",
                "Mine Carmine, Viridian, Mushroom, Zircon, Cerulite, or Umbrite crystal formations.",
                "PRISMARINE_CRYSTALS",
                List.of(
                        "&fAbyssal crystals (&cCarmine, &aViridian, &5Mushroom, &6Zircon, &bCerulite, &8Umbrite&f) fracture in &e3 Toughness Stages&f!",
                        "&7Each stage cracks deeper — keep an &bAbyssal Magnet &7close to pull loose shards straight out of the current!"
                ),
                List.of("&aShards secured! &7Carry those raw crystal veins to &dArchivist Solis &7at the &bCentral Refiner Monument&7."),
                "ABYSSAL_MINE_CRYSTAL", "any", 4, 150.0,
                4500, 0, 100.0, "abyssal_alloy", 2, 180, "pickaxe", 450.0, Map.of("rebellion", 6),
                "STAY", "", "archivist_solis", "abyssal");

        addStep(cfg, "a5_s3_solis_refine_transfer", idx++, "Monument & Transfer", "archivist_solis", "archivist_solis_default",
                "a5_s2_maren_crystals", 12, "", 0,
                "Use the Central Refiner Monument & Transfer Stash to process/send Abyssal materials home.",
                "Activate the Central Refiner & Rift Transfer Machine in Sunken Town.",
                "NETHER_STAR",
                List.of(
                        "&fRaw Abyssal shards won't survive a blind jump to Spawn unless processed.",
                        "&7Feed crystals into the &bCentral Refiner Monument &7to forge &9Abyssal Alloy, Core Tesseracts & Mnemic Cores&f — then extract them through the &dRift Transfer Stash&f!"
                ),
                List.of("&dTransfer verified! &7Now look into the ruins around you... the &5Memory Mirrors &7remember &bCorvus&f as a child."),
                "ABYSSAL_REFINE_TRANSFER", "any", 1, 150.0,
                5000, 0, 100.0, "core_tesseract", 1, 200, "crafting", 450.0, Map.of("rebellion", 8),
                "STAY", "", "young_corvus_echo", "abyssal");

        addStep(cfg, "a5_s4_abyssal_memories_mirrors", idx++, "Drowned Childhood", "young_corvus_echo", "young_corvus_echo_default",
                "a5_s3_solis_refine_transfer", 12, "", 0,
                "Recover at least 4 of Corvus's 8 Childhood Memory Shards from Abyssal Memory Mirrors in islands.",
                "Inspect Memory Mirrors around Sunken Town (unlocks permanent Memory buffs & lore).",
                "AMETHYST_CLUSTER",
                List.of(
                        "&5\"The bells under the waves aren't alarms... they were our school chimes before the Spire sealed the sluice gates.\"",
                        "&7Inspect the glowing &dMemory Mirrors &7hidden across Sunken Town to recover &bCorvus's childhood memories&f!"
                ),
                List.of("&dYou heard everything he buried. &7Bring the recovered &5Mnemic Core &7back to &3Corvus &7or ascend straight into the &cSpire Throne Room&7!"),
                "ABYSSAL_MEMORY_MIRROR", "min:4", 4, 250.0,
                6500, 0, 100.0, "mnemic_core", 1, 250, "rift", 600.0, Map.of("rebellion", 15),
                "STAY", "", "corvus", "abyssal");

        addStep(cfg, "a5_s5_corvus_reckoning", idx++, "Ashes Before Dawn", "corvus", "corvus_forge_post",
                "a5_s4_abyssal_memories_mirrors", 15, "", 0,
                "Speak with Corvus once you have seen the Sunken Town memories, then enter the Imperial Spire.",
                "Unlocking all 8 Memory Shards in /lore grants full Sovereign insight!",
                "NETHERITE_HELMET",
                List.of(
                        "&3Corvus falls silent as the Mnemic Core hums between you.",
                        "&f\"I never told anyone in Sanctuary why the Abyssal water tastes like frost. The Sovereign flooded my home to build his first Anchor.\"",
                        "&7Ascend the &cImperial Spire &7(/warp spire) and shatter the Temporal Sovereign's Crown."
                ),
                List.of("&cTo the Throne Room, Operative. May Sanctuary stand unbroken."),
                "TALK_CHOICE", "none", 1, 25.0,
                7500, 0, 100.0, "sovereign_seal_fragment", 1, 250, "", 0.0, Map.of("rebellion", 15),
                "STAY", "", "emperor", "spire");
        addChoice(cfg, "a5_s5_corvus_reckoning", "vow_sanctuary", "» For Sunken Town — we end the Temporal Sovereign today.",
                "Unlock Sovereign Confrontation in Imperial Spire",
                List.of("&bTogether then. &7Step through to &cThe Temporal Sovereign&7."),
                List.of("corvus_truth_witnessed"), List.of(), 0, "", false, 0, "", 0, 0, 0,
                Map.of("rebellion", 10), true, "Defeat the Temporal Sovereign at the Imperial Spire!");

        // Final boss step: deliberately keeps custom endgame items open/extensible via YAML rewards
        addStep(cfg, "a5_s6_emperor_finale", idx++, "Crown of Paradox", "emperor", "emperor_default",
                "a5_s5_corvus_reckoning", 15, "", 0,
                "Confront and defeat the Temporal Sovereign in the Imperial Spire.",
                "Defeat Emperor Boss to complete the Dragoncote Campaign!",
                "DRAGON_HEAD",
                List.of(
                        "&c\"Every Senator, every cargo barge, every drowned brick below islands bought this timeline stability.\"",
                        "&7\"Draw your weapon, Operative. Let us weigh your Rebellion against eternity.\""
                ),
                List.of("&aParadox broken. &7The Sovereign collapses beneath fracturing light — Sanctuary & LowerCity stand free. Check &e/lore &7for any remaining Sunken Town Memory Mirrors!"),
                "SLAY_MOB", "emperor_boss", 1, 48.0,
                15000, 5, 1000.0, "", 1, 500, "all", 500.0, Map.of("rebellion", 25, "imperial", -25),
                "STAY", "", "", "spire");

        saveQuiet(cfg, file);
    }

    // =========================================================================
    // YAML WRITER HELPERS
    // =========================================================================

    private static void addCast(
            YamlConfiguration cfg,
            String id,
            String shortName,
            String fullName,
            String faction,
            String district,
            int sector,
            String role,
            String icon,
            String situation,
            String engine,
            List<String> ambientLines
    ) {
        String p = "cast." + id;
        cfg.set(p + ".short_name", shortName);
        cfg.set(p + ".full_name", fullName);
        cfg.set(p + ".faction", faction);
        cfg.set(p + ".district", district);
        cfg.set(p + ".zone_id", district);
        cfg.set(p + ".sector", sector);
        cfg.set(p + ".role", role);
        cfg.set(p + ".icon", icon);
        cfg.set(p + ".situation", situation);
        cfg.set(p + ".engine", engine);
        cfg.set(p + ".ambient_lines", ambientLines);
    }

    private static void addStep(
            YamlConfiguration cfg,
            String id,
            int index,
            String title,
            String speaker,
            String anchor,
            String requires,
            int minClearance,
            String reqSkill,
            int reqSkillLevel,
            String objective,
            String hint,
            String icon,
            List<String> dialogue,
            List<String> completion,
            String actionType,
            String actionTarget,
            int actionCount,
            double actionRadius,
            double cash,
            int chipsCount,
            double chipDenom,
            String dceItemId,
            int dceItemAmt,
            int clearanceXp,
            String skillTarget,
            double skillXp,
            Map<String, Integer> repDeltas,
            String postAction,
            String nextAnchor,
            String nextNpc,
            String warpZone
    ) {
        String p = "steps." + id;
        cfg.set(p + ".id", id);
        cfg.set(p + ".index", index);
        cfg.set(p + ".title", title);
        cfg.set(p + ".speaker", speaker);
        cfg.set(p + ".anchor", anchor);
        if (requires != null && !requires.isBlank()) cfg.set(p + ".requires", requires);
        if (minClearance > 0) cfg.set(p + ".min_clearance", minClearance);
        if (reqSkill != null && !reqSkill.isBlank()) {
            cfg.set(p + ".required_skill", reqSkill);
            cfg.set(p + ".required_skill_level", reqSkillLevel);
        }
        cfg.set(p + ".objective", objective);
        cfg.set(p + ".hint", hint);
        cfg.set(p + ".icon", icon);
        cfg.set(p + ".dialogue", dialogue);
        cfg.set(p + ".completion", completion);
        cfg.set(p + ".action.type", actionType);
        cfg.set(p + ".action.target", actionTarget);
        cfg.set(p + ".action.count", actionCount);
        cfg.set(p + ".action.radius", actionRadius);
        cfg.set(p + ".rewards.cash", cash);
        if (chipsCount > 0) {
            cfg.set(p + ".rewards.chips_count", chipsCount);
            cfg.set(p + ".rewards.chip_denomination", chipDenom);
        }
        if (dceItemId != null && !dceItemId.isBlank()) {
            cfg.set(p + ".rewards.dce_item", dceItemId);
            cfg.set(p + ".rewards.dce_item_amount", dceItemAmt);
        }
        cfg.set(p + ".rewards.clearance_xp", clearanceXp);
        if (skillTarget != null && !skillTarget.isBlank() && skillXp > 0) {
            cfg.set(p + ".rewards.skill_target", skillTarget);
            cfg.set(p + ".rewards.skill_xp", skillXp);
        }
        if (repDeltas != null && !repDeltas.isEmpty()) {
            for (var e : repDeltas.entrySet()) {
                cfg.set(p + ".rewards.reputation." + e.getKey(), e.getValue());
            }
        }
        cfg.set(p + ".post_action", postAction);
        if (nextAnchor != null && !nextAnchor.isBlank()) cfg.set(p + ".next_anchor", nextAnchor);
        if (nextNpc != null && !nextNpc.isBlank()) cfg.set(p + ".next_npc", nextNpc);
        if (warpZone != null && !warpZone.isBlank()) cfg.set(p + ".warp_zone", warpZone);
    }

    private static void addChoice(
            YamlConfiguration cfg,
            String stepId,
            String choiceId,
            String label,
            String tooltip,
            List<String> reply,
            List<String> setFlags,
            List<String> requireFlags,
            double reqChipsValue,
            String reqDceItem,
            boolean consumeItem,
            int reqMinClearance,
            String reqSkill,
            int reqSkillLevel,
            double cashDelta,
            int chipsDelta,
            Map<String, Integer> repDeltas,
            boolean completesStep,
            String followUpHint
    ) {
        String p = "steps." + stepId + ".choices." + choiceId;
        cfg.set(p + ".label", label);
        cfg.set(p + ".tooltip", tooltip);
        cfg.set(p + ".reply", reply);
        if (!setFlags.isEmpty()) cfg.set(p + ".set_flags", setFlags);
        if (!requireFlags.isEmpty()) cfg.set(p + ".require_flags", requireFlags);
        if (reqChipsValue > 0) cfg.set(p + ".require_chips_value", reqChipsValue);
        if (reqDceItem != null && !reqDceItem.isBlank()) cfg.set(p + ".require_dce_item", reqDceItem);
        if (consumeItem) cfg.set(p + ".consume_item", true);
        if (reqMinClearance > 0) cfg.set(p + ".require_min_clearance", reqMinClearance);
        if (reqSkill != null && !reqSkill.isBlank()) {
            cfg.set(p + ".require_skill", reqSkill);
            cfg.set(p + ".require_skill_level", reqSkillLevel);
        }
        if (cashDelta != 0) cfg.set(p + ".cash_delta", cashDelta);
        if (chipsDelta != 0) cfg.set(p + ".chips_delta", chipsDelta);
        if (repDeltas != null && !repDeltas.isEmpty()) {
            for (var e : repDeltas.entrySet()) {
                cfg.set(p + ".reputation." + e.getKey(), e.getValue());
            }
        }
        cfg.set(p + ".completes_step", completesStep);
        if (followUpHint != null && !followUpHint.isBlank()) cfg.set(p + ".follow_up_hint", followUpHint);
    }

    private static void saveQuiet(YamlConfiguration cfg, File file) {
        try {
            cfg.save(file);
        } catch (IOException e) {
            DCCosmetics.getInstance().getLogger().warning("[DefaultStoryContentSeeder] Failed writing " + file.getName() + ": " + e.getMessage());
        }
    }
}

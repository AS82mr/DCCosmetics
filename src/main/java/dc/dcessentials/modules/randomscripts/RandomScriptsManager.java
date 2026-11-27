package dc.dcessentials.modules.randomscripts;

import dc.dccosmetics.DCCosmetics;
import org.jetbrains.annotations.Nullable;

/**
 * Coordinates Dragoncote's modular Casino, Venue & World Security mechanics
 * ({@code dc.dcessentials.modules.randomscripts}), keeping {@code EventManager}
 * dedicated strictly to server-wide World Cycles and scheduled events.
 */
public class RandomScriptsManager {

    private final DCCosmetics plugin;

    private CasinoVipService casinoVipService;
    private CasinoButlerService casinoButlerService;
    private CasinoDancerService casinoDancerService;
    private CasinoDanceFloorService casinoDanceFloorService;
    private CasinoClubAiService casinoClubAiService;
    private CasinoCatwalkService casinoCatwalkService;
    private LaserGateService laserGateService;

    public RandomScriptsManager(DCCosmetics plugin) {
        this.plugin = plugin;
    }

    public void init() {
        this.casinoVipService = new CasinoVipService(plugin);
        this.casinoVipService.init();

        this.casinoDancerService = new CasinoDancerService(plugin, this.casinoVipService);
        this.casinoButlerService = new CasinoButlerService(plugin, this.casinoVipService);
        this.casinoButlerService.setDancerService(this.casinoDancerService);
        this.casinoDancerService.setButlerService(this.casinoButlerService);
        this.casinoButlerService.init();
        this.casinoDancerService.init();

        this.casinoDanceFloorService = new CasinoDanceFloorService(plugin);
        this.casinoDanceFloorService.init();

        this.casinoClubAiService = new CasinoClubAiService(plugin, this.casinoDanceFloorService, this.casinoButlerService);
        this.casinoClubAiService.init();

        this.casinoCatwalkService = new CasinoCatwalkService(plugin, this.casinoButlerService);
        this.casinoCatwalkService.init();

        this.laserGateService = new LaserGateService(plugin);
        this.laserGateService.init();
    }

    public void loadConfigs() {
        if (casinoVipService != null) casinoVipService.loadConfig();
        if (casinoButlerService != null) casinoButlerService.loadConfig();
        if (casinoDancerService != null) casinoDancerService.loadConfig();
        if (casinoDanceFloorService != null) casinoDanceFloorService.loadConfig();
        if (casinoClubAiService != null) casinoClubAiService.loadConfig();
        if (casinoCatwalkService != null) casinoCatwalkService.loadConfig();
        if (laserGateService != null) laserGateService.loadConfig();
    }

    public void shutdown() {
        if (laserGateService != null) laserGateService.shutdown();
        if (casinoCatwalkService != null) casinoCatwalkService.shutdown();
        if (casinoClubAiService != null) casinoClubAiService.shutdown();
        if (casinoDanceFloorService != null) casinoDanceFloorService.shutdown();
        if (casinoDancerService != null) casinoDancerService.shutdown();
        if (casinoButlerService != null) casinoButlerService.shutdown();
        if (casinoVipService != null) casinoVipService.shutdown();
    }

    public @Nullable CasinoVipService getCasinoVipService() { return casinoVipService; }
    public @Nullable CasinoButlerService getCasinoButlerService() { return casinoButlerService; }
    public @Nullable CasinoDancerService getCasinoDancerService() { return casinoDancerService; }
    public @Nullable CasinoDanceFloorService getCasinoDanceFloorService() { return casinoDanceFloorService; }
    public @Nullable CasinoClubAiService getCasinoClubAiService() { return casinoClubAiService; }
    public @Nullable CasinoCatwalkService getCasinoCatwalkService() { return casinoCatwalkService; }
    public @Nullable LaserGateService getLaserGateService() { return laserGateService; }
}

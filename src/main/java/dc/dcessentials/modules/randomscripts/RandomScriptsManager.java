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
    private RandomAdminToolsService adminToolsService;
    private SlumsWorldService slumsWorldService;
    private SlumsAiService slumsAiService;
    private SlumsOperationsService slumsOperationsService;
    private SlumsEnvironmentService slumsEnvironmentService;
    private PortAiService portAiService;
    private HighlandsWildlifeService highlandsWildlifeService;
    private WorldSplashListener worldSplashListener;
    private ShipThrusterService shipThrusterService;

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

        this.adminToolsService = new RandomAdminToolsService(plugin);
        this.adminToolsService.init();

        this.slumsWorldService = new SlumsWorldService(plugin);
        this.slumsWorldService.init();

        this.slumsAiService = new SlumsAiService(plugin, this.slumsWorldService);
        this.slumsAiService.init();

        this.slumsOperationsService = new SlumsOperationsService(plugin, this.slumsWorldService, this.slumsAiService.getTrustStore());
        this.slumsEnvironmentService = new SlumsEnvironmentService(plugin);
        this.slumsOperationsService.setEnvironmentService(this.slumsEnvironmentService);
        this.slumsOperationsService.init();
        this.slumsEnvironmentService.init();
        this.slumsWorldService.setOperationsService(this.slumsOperationsService);
        this.slumsWorldService.setEnvironmentService(this.slumsEnvironmentService);

        this.portAiService = new PortAiService(plugin, this.slumsWorldService, this.slumsOperationsService);
        this.portAiService.init();

        this.highlandsWildlifeService = new HighlandsWildlifeService(plugin);
        this.highlandsWildlifeService.init();

        this.worldSplashListener = new WorldSplashListener(plugin);
        this.worldSplashListener.init();

        this.shipThrusterService = new ShipThrusterService(plugin);
        this.shipThrusterService.init();
    }

    public void loadConfigs() {
        if (casinoVipService != null) casinoVipService.loadConfig();
        if (casinoButlerService != null) casinoButlerService.loadConfig();
        if (casinoDancerService != null) casinoDancerService.loadConfig();
        if (casinoDanceFloorService != null) casinoDanceFloorService.loadConfig();
        if (casinoClubAiService != null) casinoClubAiService.loadConfig();
        if (casinoCatwalkService != null) casinoCatwalkService.loadConfig();
        if (laserGateService != null) laserGateService.loadConfig();
        if (slumsWorldService != null) slumsWorldService.loadConfig();
        if (slumsAiService != null) slumsAiService.loadConfig();
        if (slumsOperationsService != null) slumsOperationsService.loadConfig();
        if (slumsEnvironmentService != null) slumsEnvironmentService.loadConfig();
        if (portAiService != null) portAiService.loadConfig();
        if (highlandsWildlifeService != null) highlandsWildlifeService.loadConfig();
    }

    public void shutdown() {
        if (shipThrusterService != null) shipThrusterService.shutdown();
        if (worldSplashListener != null) worldSplashListener.shutdown();
        if (highlandsWildlifeService != null) highlandsWildlifeService.shutdown();
        if (portAiService != null) portAiService.shutdown();
        if (slumsEnvironmentService != null) slumsEnvironmentService.shutdown();
        if (slumsOperationsService != null) slumsOperationsService.shutdown();
        if (slumsAiService != null) slumsAiService.shutdown();
        if (slumsWorldService != null) slumsWorldService.shutdown();
        if (adminToolsService != null) adminToolsService.shutdown();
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
    public @Nullable RandomAdminToolsService getAdminToolsService() { return adminToolsService; }
    public @Nullable SlumsWorldService getSlumsWorldService() { return slumsWorldService; }
    public @Nullable SlumsAiService getSlumsAiService() { return slumsAiService; }
    public @Nullable SlumsOperationsService getSlumsOperationsService() { return slumsOperationsService; }
    public @Nullable SlumsEnvironmentService getSlumsEnvironmentService() { return slumsEnvironmentService; }
    public @Nullable PortAiService getPortAiService() { return portAiService; }
    public @Nullable HighlandsWildlifeService getHighlandsWildlifeService() { return highlandsWildlifeService; }
    public @Nullable WorldSplashListener getWorldSplashListener() { return worldSplashListener; }
}

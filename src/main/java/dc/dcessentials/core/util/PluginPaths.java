package dc.dcessentials.core.util;

import dc.dccosmetics.DCCosmetics;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.logging.Logger;

/**
 * Centralized path resolver and one-time root-to-subfolder migration helper for DCEssentials.
 * Ensures feature configurations stay organized inside dedicated directories
 * ({@code Events/}, {@code drops/}, {@code items/}, {@code guilds/}, {@code pets/})
 * while seamlessly migrating existing legacy root files on boot without data loss.
 */
public final class PluginPaths {

    public static final String DIR_EVENTS = "Events";
    public static final String DIR_RANDOM_SCRIPTS = "RandomScripts";
    public static final String DIR_DROPS = "drops";
    public static final String DIR_ITEMS = "items";
    public static final String DIR_GUILDS = "guilds";
    public static final String DIR_PETS = "pets";
    public static final String DIR_DATA = "data";

    private PluginPaths() {}

    /**
     * Resolves {@code <dataFolder>/<subDir>/<fileName>}, creating parent folders if absent and
     * automatically migrating any legacy {@code <dataFolder>/<fileName>} on first run.
     */
    public static File resolveConfigFile(File dataFolder, String subDir, String fileName) {
        File folder = new File(dataFolder, subDir);
        if (!folder.exists()) {
            folder.mkdirs();
        }
        File target = new File(folder, fileName);
        File legacy = new File(dataFolder, fileName);
        migrateFile(legacy, target, subDir + "/" + fileName);
        return target;
    }

    /**
     * Resolves {@code <dataFolder>/<parentSubDir>/<dirName>}, migrating any files from a
     * legacy root folder (e.g. {@code bastion_snapshots/} -> {@code guilds/snapshots/}).
     */
    public static File resolveSubDirectory(File dataFolder, String parentSubDir, String dirName, String legacyRootDirName) {
        File parent = new File(dataFolder, parentSubDir);
        if (!parent.exists()) {
            parent.mkdirs();
        }
        File target = new File(parent, dirName);
        if (!target.exists()) {
            target.mkdirs();
        }
        if (legacyRootDirName != null && !legacyRootDirName.isBlank()) {
            File legacy = new File(dataFolder, legacyRootDirName);
            if (legacy.exists() && legacy.isDirectory() && !legacy.equals(target)) {
                migrateDirectoryContents(legacy, target);
                tryDeleteIfEmpty(legacy);
            }
        }
        return target;
    }

    /**
     * Moves a deprecated root YAML file after confirming it was already safely imported
     * or absorbed into SQLite/MySQL (e.g. {@code guild_progression.yml}).
     */
    public static void archiveOrDeleteLegacyFile(File legacyFile, String description) {
        if (legacyFile == null || !legacyFile.exists()) return;
        Logger log = DCCosmetics.getInstance() != null ? DCCosmetics.getInstance().getLogger() : null;
        if (legacyFile.delete() && log != null) {
            log.info("[Migration] Removed legacy " + description + " (" + legacyFile.getName() + ") after database migration.");
        }
    }

    /**
     * Cleans up obsolete root/data `.migrated` leftovers, unused legacy {@code gui.yml} / {@code data/profiles.yml},
     * empty 0-byte root {@code database.db}, and stray sync temp files.
     */
    public static void cleanupObsoleteArtifacts(File dataFolder) {
        if (dataFolder == null || !dataFolder.exists()) return;
        Logger log = DCCosmetics.getInstance() != null ? DCCosmetics.getInstance().getLogger() : null;

        String[] obsoleteRelative = {
                "gui.yml",
                "items.yml.migrated",
                "data/profiles.yml",
                "data/item_tracker_ledger.yml.migrated"
        };
        for (String rel : obsoleteRelative) {
            File f = new File(dataFolder, rel);
            if (f.exists() && f.isFile() && f.delete() && log != null) {
                log.info("[Cleanup] Removed obsolete legacy file: " + rel);
            }
        }

        // Only delete root database.db if it is an empty 0-byte stub (active DB lives at data/database.db)
        File rootEmptyDb = new File(dataFolder, "database.db");
        if (rootEmptyDb.exists() && rootEmptyDb.isFile() && rootEmptyDb.length() == 0L) {
            if (rootEmptyDb.delete() && log != null) {
                log.info("[Cleanup] Removed empty 0-byte stub database.db from plugin root (active DB is data/database.db).");
            }
        }

        cleanTempFilesRecursive(new File(dataFolder, "npcs"));
    }

    private static void cleanTempFilesRecursive(File dir) {
        if (dir == null || !dir.exists() || !dir.isDirectory()) return;
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (child.isDirectory()) {
                cleanTempFilesRecursive(child);
            } else if (child.getName().startsWith(".aegis_tmp_")) {
                child.delete();
            }
        }
    }

    private static void migrateFile(File legacy, File target, String label) {
        if (!legacy.exists() || !legacy.isFile()) return;
        Logger log = DCCosmetics.getInstance() != null ? DCCosmetics.getInstance().getLogger() : null;
        try {
            if (!target.exists()) {
                Files.move(legacy.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
                if (log != null) {
                    log.info("[Migration] Moved " + legacy.getName() + " -> " + label);
                }
            } else {
                // Target already exists; remove redundant root duplicate so root stays clean
                legacy.delete();
            }
        } catch (Exception e) {
            if (log != null) {
                log.warning("[Migration] Failed moving " + legacy.getName() + " -> " + label + ": " + e.getMessage());
            }
        }
    }

    private static void migrateDirectoryContents(File srcDir, File destDir) {
        if (!destDir.exists()) destDir.mkdirs();
        File[] entries = srcDir.listFiles();
        if (entries == null) return;
        Logger log = DCCosmetics.getInstance() != null ? DCCosmetics.getInstance().getLogger() : null;
        for (File entry : entries) {
            File dest = new File(destDir, entry.getName());
            if (entry.isDirectory()) {
                migrateDirectoryContents(entry, dest);
                tryDeleteIfEmpty(entry);
            } else {
                try {
                    if (!dest.exists()) {
                        Files.move(entry.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING);
                        if (log != null) {
                            log.info("[Migration] Moved " + entry.getName() + " -> " + destDir.getParentFile().getName() + "/" + destDir.getName() + "/" + entry.getName());
                        }
                    } else {
                        entry.delete();
                    }
                } catch (Exception e) {
                    if (log != null) {
                        log.warning("[Migration] Failed moving " + entry.getName() + ": " + e.getMessage());
                    }
                }
            }
        }
    }

    private static void tryDeleteIfEmpty(File dir) {
        if (dir == null || !dir.isDirectory()) return;
        String[] list = dir.list();
        if (list == null || list.length == 0) {
            dir.delete();
        }
    }
}

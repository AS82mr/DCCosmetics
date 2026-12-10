package dc.dccosmetics.manager;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dc.dccosmetics.DCCosmetics;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.joml.Vector3f;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class BlockbenchImporter {

    private static final String[] BB_PALETTE = {
            "#5e81ac", "#22c55e", "#ef4444", "#f97316", "#eab308",
            "#8b5cf6", "#14b8a6", "#64748b", "#e2e8f0", "#3b82f6"
    };

    private final DCCosmetics plugin = DCCosmetics.getInstance();

    public void importModel(String filename, String typeArg, CommandSender sender) {
        importModel(filename, typeArg, sender, null);
    }

    /**
     * @param engineArg "modelengine" copies the .bbmodel into ModelEngine/blueprints/dce/ and renders the real model;
     *                  "dccosmetics" keeps the holographic engine only. null = modelengine when ModelEngine is installed.
     */
    public void importModel(String filename, String typeArg, CommandSender sender, String engineArg) {
        File importsFolder = new File(plugin.getDataFolder(), "imports");
        if (!importsFolder.exists()) importsFolder.mkdirs();

        File file = new File(importsFolder, filename);
        if (!file.exists()) {
            if (!filename.endsWith(".bbmodel")) {
                file = new File(importsFolder, filename + ".bbmodel");
            }
            if (!file.exists()) {
                sender.sendMessage(ChatColor.RED + "Could not find '" + filename + "' in the plugins/DCCosmetics/imports/ folder!");
                sender.sendMessage(ChatColor.GRAY + "Please drop your .bbmodel file there and try again.");
                return;
            }
        }

        try (FileReader reader = new FileReader(file)) {
            JsonObject bbmodel = JsonParser.parseReader(reader).getAsJsonObject();

            if (!bbmodel.has("elements")) {
                sender.sendMessage(ChatColor.RED + "This Blockbench model has no elements (cubes)!");
                return;
            }

            JsonArray elements = bbmodel.getAsJsonArray("elements");
            YamlConfiguration config = new YamlConfiguration();
            String id = file.getName().replace(".bbmodel", "").replace(".json", "").toLowerCase();
            
            config.set("id", id);
            config.set("type", typeArg.toLowerCase());
            config.set("rarity", "epic");
            config.set("blockbench", true);
            config.set("global-offset", Arrays.asList(0.0, 0.0, 0.0));
            config.set("global-rotation", Arrays.asList(0.0, 0.0, 0.0));
            config.set("global-scale", Arrays.asList(1.0, 1.0, 1.0));

            // THE FIX: Automatically extract Hand Placement physics from Blockbench!
            if (bbmodel.has("display")) {
                JsonObject display = bbmodel.getAsJsonObject("display");
                if (display.has("thirdperson_righthand")) {
                    JsonObject tr = display.getAsJsonObject("thirdperson_righthand");
                    if (tr.has("translation")) {
                        JsonArray t = tr.getAsJsonArray("translation");
                        // Blockbench scales translations differently, converting pixels to standard block space
                        config.set("global-offset", Arrays.asList(t.get(0).getAsDouble() / 16.0, t.get(1).getAsDouble() / 16.0, t.get(2).getAsDouble() / 16.0));
                    }
                    if (tr.has("rotation")) {
                        JsonArray r = tr.getAsJsonArray("rotation");
                        config.set("global-rotation", Arrays.asList(r.get(0).getAsDouble(), r.get(1).getAsDouble(), r.get(2).getAsDouble()));
                    }
                    if (tr.has("scale")) {
                        JsonArray s = tr.getAsJsonArray("scale");
                        config.set("global-scale", Arrays.asList(s.get(0).getAsDouble(), s.get(1).getAsDouble(), s.get(2).getAsDouble()));
                    }
                }
            }

            int count = 0;
            Map<String, Integer> nameCounter = new HashMap<>();

            for (JsonElement el : elements) {
                JsonObject element = el.getAsJsonObject();
                
                String baseName = element.has("name") ? element.get("name").getAsString().replaceAll("[^a-zA-Z0-9]", "_").toLowerCase() : "node";
                nameCounter.put(baseName, nameCounter.getOrDefault(baseName, 0) + 1);
                String name = baseName + "_" + nameCounter.get(baseName);

                JsonArray from = element.getAsJsonArray("from");
                JsonArray to = element.getAsJsonArray("to");

                float fx = from.get(0).getAsFloat(); float fy = from.get(1).getAsFloat(); float fz = from.get(2).getAsFloat();
                float tx = to.get(0).getAsFloat(); float ty = to.get(1).getAsFloat(); float tz = to.get(2).getAsFloat();

                // 1. Global Scale: Make imported models 2.5x larger so they aren't microscopic!
                float globalScale = 2.5f;

                float cx = (fx + tx) / 2.0f;
                float cy = (fy + ty) / 2.0f;
                float cz = (fz + tz) / 2.0f;

                float sx = Math.abs(tx - fx);
                float sy = Math.abs(ty - fy);
                float sz = Math.abs(tz - fz);

                // Calculate true mathematical center and apply Pivot offsets
                Vector3f origin = new Vector3f(cx, cy, cz);
                if (element.has("origin")) {
                    JsonArray orig = element.getAsJsonArray("origin");
                    origin.set(orig.get(0).getAsFloat(), orig.get(1).getAsFloat(), orig.get(2).getAsFloat());
                }

                float rotX = 0, rotY = 0, rotZ = 0;
                if (element.has("rotation")) {
                    JsonArray rot = element.getAsJsonArray("rotation");
                    rotX = rot.get(0).getAsFloat(); rotY = rot.get(1).getAsFloat(); rotZ = rot.get(2).getAsFloat();
                }

                String hexColor = resolveElementHexColor(element);

                String compName = name;
                String path = "components." + compName;

                float originX = ((origin.x - 8.0f) / 16.0f) * globalScale;
                float originY = ((origin.y - 8.0f) / 16.0f) * globalScale;
                float originZ = ((origin.z - 8.0f) / 16.0f) * globalScale;

                float pivotOffsetX = ((cx - origin.x) / 16.0f) * globalScale;
                float pivotOffsetY = ((cy - origin.y) / 16.0f) * globalScale;
                float pivotOffsetZ = ((cz - origin.z) / 16.0f) * globalScale;

                float width = (sx / 16.0f) * globalScale;
                float height = (sy / 16.0f) * globalScale;
                float depth = (sz / 16.0f) * globalScale;

                config.set(path + ".type", "cube");
                config.set(path + ".width", width);
                config.set(path + ".height", height);
                config.set(path + ".depth", depth);

                // Invert X for Minecraft space mirroring
                config.set(path + ".local-offset", Arrays.asList(-originX, originY, originZ));
                config.set(path + ".pivot-offset", Arrays.asList(-pivotOffsetX, pivotOffsetY, pivotOffsetZ));
                config.set(path + ".rotation", Arrays.asList(rotX, -rotY, -rotZ));
                config.set(path + ".color", hexColor);

                count++;
            }

            String engine = (engineArg == null || engineArg.isBlank())
                    ? (org.bukkit.Bukkit.getPluginManager().isPluginEnabled("ModelEngine") ? "modelengine" : "dccosmetics")
                    : (engineArg.equalsIgnoreCase("modelengine") || engineArg.equalsIgnoreCase("me") ? "modelengine" : "dccosmetics");
            config.set("engine", engine);
            if (engine.equals("modelengine")) {
                File megDir = new File(plugin.getDataFolder().getParentFile(), "ModelEngine" + File.separator + "blueprints" + File.separator + "dce");
                if (!megDir.exists() && !megDir.mkdirs()) {
                    sender.sendMessage(ChatColor.RED + "Failed to create ModelEngine folder: " + megDir.getAbsolutePath());
                    return;
                }
                try {
                    exportToModelEngineBlueprint(file, new File(megDir, id + ".bbmodel"), id);
                } catch (Exception copyEx) {
                    sender.sendMessage(ChatColor.RED + "Could not export model into ModelEngine/blueprints/dce/: " + copyEx.getMessage());
                    return;
                }
                config.set("model-id", id);
                config.set("model-scale", 1.0);
            }

            File outputDir = new File(plugin.getDataFolder(), "cosmetics" + File.separator + typeArg.toLowerCase());
            if (!outputDir.exists() && !outputDir.mkdirs()) {
                sender.sendMessage(ChatColor.RED + "Failed to create directory: " + outputDir.getAbsolutePath());
                return;
            }
            
            // Aggressively force the directory to be writable by the OS
            outputDir.setWritable(true, false);

            File outputFile = new File(outputDir, id + ".yml");
            if (outputFile.exists()) {
                // If the file already exists, force it to be writable so we can overwrite it
                outputFile.setWritable(true, false);
            }
            
            try {
                config.save(outputFile);
            } catch (Exception e) {
                sender.sendMessage(ChatColor.RED + "Permission Denied: Could not save to " + outputFile.getPath() + ". Check your OS folder permissions!");
                e.printStackTrace();
                return;
            }

            sender.sendMessage(ChatColor.GREEN + "Successfully imported " + count + " elements from " + file.getName() + "!");
            sender.sendMessage(ChatColor.AQUA + "Saved to: " + outputFile.getPath());
            sender.sendMessage(ChatColor.YELLOW + "Use /cosmetics sculpt " + id + " to preview it!");
            if (engine.equals("modelengine")) {
                sender.sendMessage(ChatColor.LIGHT_PURPLE + "Engine: modelengine " + ChatColor.GRAY + "- exported valid ModelEngine blueprint -> blueprints/dce/" + id + ".bbmodel");
                sender.sendMessage(ChatColor.GRAY + "Run /meg reload then /iazip so the real model loads (holograms are used until then).");
            }
            
            // Auto-reload to immediately load the file!
            plugin.reloadConfigs();

        } catch (Exception e) {
            sender.sendMessage(ChatColor.RED + "Failed to parse Blockbench model: " + e.getMessage());
            e.printStackTrace();
        }
    }

    private static String resolveElementHexColor(JsonObject element) {
        if (element == null || !element.has("color")) return "#FFFFFF";
        JsonElement colorEl = element.get("color");
        if (colorEl.isJsonPrimitive() && colorEl.getAsJsonPrimitive().isString()) {
            String hex = colorEl.getAsString().trim();
            return hex.startsWith("#") ? hex : "#" + hex;
        }
        if (colorEl.isJsonPrimitive() && colorEl.getAsJsonPrimitive().isNumber()) {
            int idx = colorEl.getAsInt();
            if (idx >= 0 && idx < BB_PALETTE.length) return BB_PALETTE[idx];
        }
        return "#FFFFFF";
    }

    /** Returns true when a .bbmodel uses java_block, v5.0 schema, empty outliner groups, or empty textures. */
    public static boolean needsModelEngineNormalization(File file) {
        if (file == null || !file.exists()) return true;
        try (FileReader reader = new FileReader(file, StandardCharsets.UTF_8)) {
            return needsModelEngineNormalization(JsonParser.parseReader(reader).getAsJsonObject());
        } catch (Exception ignored) {
            return true;
        }
    }

    private static boolean needsModelEngineNormalization(JsonObject root) {
        if (root == null) return true;
        JsonObject meta = root.has("meta") && root.get("meta").isJsonObject() ? root.getAsJsonObject("meta") : null;
        if (meta == null) return true;
        String format = meta.has("model_format") ? meta.get("model_format").getAsString() : "";
        String version = meta.has("format_version") ? meta.get("format_version").getAsString() : "";
        if ("java_block".equalsIgnoreCase(format) || version.startsWith("5.")) return true;
        if (!root.has("textures") || !root.get("textures").isJsonArray() || root.getAsJsonArray("textures").isEmpty()) return true;
        if (!root.has("outliner") || !root.get("outliner").isJsonArray()) return true;
        for (JsonElement el : root.getAsJsonArray("outliner")) {
            if (el.isJsonObject()) return false;
        }
        return true;
    }

    /**
     * Copies a .bbmodel into ModelEngine/blueprints/dce/, converting java_block/v5.0/untextured models
     * into Blockbench 4.10 'free' format with a bone hierarchy and generated PNG palette texture.
     */
    public static void exportToModelEngineBlueprint(File sourceBbmodel, File targetBbmodel, String modelId) throws Exception {
        if (targetBbmodel.getParentFile() != null) targetBbmodel.getParentFile().mkdirs();
        JsonObject src;
        try (FileReader reader = new FileReader(sourceBbmodel, StandardCharsets.UTF_8)) {
            src = JsonParser.parseReader(reader).getAsJsonObject();
        }
        if (!needsModelEngineNormalization(src)) {
            Files.copy(sourceBbmodel.toPath(), targetBbmodel.toPath(), StandardCopyOption.REPLACE_EXISTING);
            return;
        }

        JsonObject out = src.deepCopy();
        JsonObject srcMeta = out.has("meta") && out.get("meta").isJsonObject() ? out.getAsJsonObject("meta") : new JsonObject();
        boolean wasJavaBlock = srcMeta.has("model_format") && "java_block".equalsIgnoreCase(srcMeta.get("model_format").getAsString());

        JsonObject meta = new JsonObject();
        meta.addProperty("format_version", "4.10");
        meta.addProperty("model_format", "free");
        meta.addProperty("box_uv", false);
        out.add("meta", meta);
        out.addProperty("name", modelId);
        if (!out.has("model_identifier")) out.addProperty("model_identifier", "");
        if (!out.has("animations")) out.add("animations", new JsonArray());

        JsonArray elements = out.has("elements") && out.get("elements").isJsonArray() ? out.getAsJsonArray("elements") : new JsonArray();
        List<String> elementUuids = new ArrayList<>();
        Map<String, Integer> colorPaletteMap = new LinkedHashMap<>();

        for (JsonElement el : elements) {
            if (!el.isJsonObject()) continue;
            JsonObject obj = el.getAsJsonObject();
            String uuid = obj.has("uuid") ? obj.get("uuid").getAsString() : UUID.randomUUID().toString();
            obj.addProperty("uuid", uuid);
            elementUuids.add(uuid);
            colorPaletteMap.putIfAbsent(resolveElementHexColor(obj).toUpperCase(), colorPaletteMap.size());
            if (wasJavaBlock) {
                shiftVec3(obj, "from", -8.0, -8.0, -8.0);
                shiftVec3(obj, "to", -8.0, -8.0, -8.0);
                if (obj.has("origin")) shiftVec3(obj, "origin", -8.0, -8.0, -8.0);
            }
        }

        JsonArray textures = out.has("textures") && out.get("textures").isJsonArray() ? out.getAsJsonArray("textures") : new JsonArray();
        if (textures.isEmpty()) {
            int atlasSize = colorPaletteMap.size() <= 64 ? 16 : 32;
            int cols = atlasSize / 2;
            BufferedImage img = new BufferedImage(atlasSize, atlasSize, BufferedImage.TYPE_INT_ARGB);
            for (Map.Entry<String, Integer> entry : colorPaletteMap.entrySet()) {
                int idx = entry.getValue();
                int px = (idx % cols) * 2;
                int py = (idx / cols) * 2;
                int argb = parseHexArgb(entry.getKey());
                for (int dx = 0; dx < 2; dx++) {
                    for (int dy = 0; dy < 2; dy++) {
                        if (px + dx < atlasSize && py + dy < atlasSize) img.setRGB(px + dx, py + dy, argb);
                    }
                }
            }
            ByteArrayOutputStream pngOut = new ByteArrayOutputStream();
            ImageIO.write(img, "PNG", pngOut);
            String dataUri = "data:image/png;base64," + Base64.getEncoder().encodeToString(pngOut.toByteArray());

            JsonObject res = new JsonObject();
            res.addProperty("width", atlasSize);
            res.addProperty("height", atlasSize);
            out.add("resolution", res);

            JsonObject tex = new JsonObject();
            tex.addProperty("path", "");
            tex.addProperty("name", modelId + "_palette");
            tex.addProperty("folder", "block");
            tex.addProperty("namespace", "");
            tex.addProperty("id", "0");
            tex.addProperty("group", "");
            tex.addProperty("width", atlasSize);
            tex.addProperty("height", atlasSize);
            tex.addProperty("uv_width", atlasSize);
            tex.addProperty("uv_height", atlasSize);
            tex.addProperty("particle", false);
            tex.addProperty("use_as_default", false);
            tex.addProperty("layers_enabled", false);
            tex.addProperty("sync_to_project", "");
            tex.addProperty("render_mode", "default");
            tex.addProperty("render_sides", "auto");
            tex.addProperty("pbr_channel", "color");
            tex.addProperty("frame_time", 1);
            tex.addProperty("frame_order_type", "loop");
            tex.addProperty("frame_order", "");
            tex.addProperty("frame_interpolate", false);
            tex.addProperty("visible", true);
            tex.addProperty("internal", true);
            tex.addProperty("saved", false);
            tex.addProperty("uuid", UUID.randomUUID().toString());
            tex.addProperty("source", dataUri);
            tex.addProperty("relative_path", "");
            JsonArray newTex = new JsonArray();
            newTex.add(tex);
            out.add("textures", newTex);

            String[] faceNames = {"north", "east", "south", "west", "up", "down"};
            for (JsonElement el : elements) {
                if (!el.isJsonObject()) continue;
                JsonObject obj = el.getAsJsonObject();
                int idx = colorPaletteMap.getOrDefault(resolveElementHexColor(obj).toUpperCase(), 0);
                double u0 = (idx % cols) * 2.0 + 0.25;
                double v0 = (idx / cols) * 2.0 + 0.25;
                JsonObject faces = obj.has("faces") && obj.get("faces").isJsonObject() ? obj.getAsJsonObject("faces") : new JsonObject();
                for (String faceName : faceNames) {
                    JsonObject face = faces.has(faceName) && faces.get(faceName).isJsonObject() ? faces.getAsJsonObject(faceName) : new JsonObject();
                    JsonArray uv = new JsonArray();
                    uv.add(u0); uv.add(v0); uv.add(u0 + 1.5); uv.add(v0 + 1.5);
                    face.add("uv", uv);
                    face.addProperty("texture", 0);
                    faces.add(faceName, face);
                }
                obj.add("faces", faces);
            }
        } else {
            int resW = out.has("resolution") && out.getAsJsonObject("resolution").has("width") ? out.getAsJsonObject("resolution").get("width").getAsInt() : 16;
            int resH = out.has("resolution") && out.getAsJsonObject("resolution").has("height") ? out.getAsJsonObject("resolution").get("height").getAsInt() : 16;
            for (int i = 0; i < textures.size(); i++) {
                JsonObject tex = textures.get(i).getAsJsonObject();
                if (!tex.has("path")) tex.addProperty("path", "");
                if (!tex.has("folder")) tex.addProperty("folder", "block");
                if (!tex.has("namespace")) tex.addProperty("namespace", "");
                if (!tex.has("id")) tex.addProperty("id", String.valueOf(i));
                if (!tex.has("frame_time")) tex.addProperty("frame_time", 1);
                if (!tex.has("frame_order_type")) tex.addProperty("frame_order_type", "loop");
                if (!tex.has("frame_order")) tex.addProperty("frame_order", "");
                if (!tex.has("frame_interpolate")) tex.addProperty("frame_interpolate", false);
                if (!tex.has("uuid")) tex.addProperty("uuid", UUID.randomUUID().toString());
                if (!tex.has("visible")) tex.addProperty("visible", true);
                if (!tex.has("internal")) tex.addProperty("internal", true);
                if (!tex.has("uv_width")) tex.addProperty("uv_width", resW);
                if (!tex.has("uv_height")) tex.addProperty("uv_height", resH);
            }
            for (JsonElement el : elements) {
                if (!el.isJsonObject()) continue;
                JsonObject faces = el.getAsJsonObject().getAsJsonObject("faces");
                if (faces == null) continue;
                for (String fn : faces.keySet()) {
                    JsonObject f = faces.getAsJsonObject(fn);
                    if (f != null && !f.has("texture")) f.addProperty("texture", 0);
                }
            }
        }

        // Convert Blockbench 5.0 root 'groups' + 'outliner' into inline 4.10 bone hierarchy
        Map<String, JsonObject> v5Groups = new HashMap<>();
        if (out.has("groups") && out.get("groups").isJsonArray()) {
            for (JsonElement ge : out.getAsJsonArray("groups")) {
                if (ge.isJsonObject() && ge.getAsJsonObject().has("uuid")) {
                    v5Groups.put(ge.getAsJsonObject().get("uuid").getAsString(), ge.getAsJsonObject());
                }
            }
            out.remove("groups");
        }

        JsonArray rawOutliner = out.has("outliner") && out.get("outliner").isJsonArray() ? out.getAsJsonArray("outliner") : new JsonArray();
        JsonArray convertedOutliner = new JsonArray();
        JsonArray looseUuids = new JsonArray();
        for (JsonElement node : rawOutliner) {
            if (node.isJsonObject()) {
                convertedOutliner.add(normalizeGroupNode(node.getAsJsonObject(), v5Groups, wasJavaBlock));
            } else if (node.isJsonPrimitive()) {
                looseUuids.add(node.getAsString());
            }
        }
        if (convertedOutliner.isEmpty() || !looseUuids.isEmpty()) {
            JsonObject rootBone = createBoneGroup("root");
            JsonArray children = looseUuids.isEmpty() ? new JsonArray() : looseUuids;
            if (children.isEmpty() && convertedOutliner.isEmpty()) {
                for (String u : elementUuids) children.add(u);
            }
            rootBone.add("children", children);
            convertedOutliner.add(rootBone);
        }
        out.add("outliner", convertedOutliner);

        Files.writeString(targetBbmodel.toPath(), new GsonBuilder().create().toJson(out), StandardCharsets.UTF_8);
    }

    private static JsonObject createBoneGroup(String name) {
        JsonObject bone = new JsonObject();
        bone.addProperty("name", name);
        JsonArray origin = new JsonArray();
        origin.add(0); origin.add(0); origin.add(0);
        bone.add("origin", origin);
        bone.addProperty("color", 0);
        bone.addProperty("uuid", UUID.randomUUID().toString());
        bone.addProperty("export", true);
        bone.addProperty("mirror_uv", false);
        bone.addProperty("isOpen", true);
        bone.addProperty("locked", false);
        bone.addProperty("visibility", true);
        bone.addProperty("autouv", 0);
        return bone;
    }

    private static JsonObject normalizeGroupNode(JsonObject node, Map<String, JsonObject> v5Groups, boolean shiftOrigin) {
        String uuid = node.has("uuid") ? node.get("uuid").getAsString() : UUID.randomUUID().toString();
        JsonObject base = v5Groups.containsKey(uuid) ? v5Groups.get(uuid).deepCopy() : node.deepCopy();
        if (!base.has("name")) base.addProperty("name", "bone");
        if (!base.has("origin")) {
            JsonArray o = new JsonArray(); o.add(0); o.add(0); o.add(0);
            base.add("origin", o);
        } else if (shiftOrigin) {
            shiftVec3(base, "origin", -8.0, -8.0, -8.0);
        }
        if (!base.has("export")) base.addProperty("export", true);
        if (!base.has("visibility")) base.addProperty("visibility", true);
        JsonArray children = new JsonArray();
        if (node.has("children") && node.get("children").isJsonArray()) {
            for (JsonElement c : node.getAsJsonArray("children")) {
                children.add(c.isJsonObject() ? normalizeGroupNode(c.getAsJsonObject(), v5Groups, shiftOrigin) : c);
            }
        }
        base.add("children", children);
        return base;
    }

    private static void shiftVec3(JsonObject obj, String key, double dx, double dy, double dz) {
        if (!obj.has(key) || !obj.get(key).isJsonArray()) return;
        JsonArray arr = obj.getAsJsonArray(key);
        if (arr.size() < 3) return;
        JsonArray shifted = new JsonArray();
        shifted.add(arr.get(0).getAsDouble() + dx);
        shifted.add(arr.get(1).getAsDouble() + dy);
        shifted.add(arr.get(2).getAsDouble() + dz);
        obj.add(key, shifted);
    }

    private static int parseHexArgb(String hex) {
        try {
            int rgb = Integer.parseInt(hex.replace("#", ""), 16);
            return 0xFF000000 | (rgb & 0x00FFFFFF);
        } catch (NumberFormatException ignored) {
            return 0xFFFFFFFF;
        }
    }
}
package org.gsn.quickshop.shop;

import com.google.gson.*;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.LevelResource;
import org.gsn.quickshop.Quickshop;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/**
 * Per-dimension shop storage backed by a JSON file at:
 *   &lt;world&gt;/quickshop/&lt;namespace&gt;/&lt;path&gt;/shops.json
 *
 * e.g. for the overworld:  saves/New World/quickshop/minecraft/overworld/shops.json
 *      for the nether:     saves/New World/quickshop/minecraft/the_nether/shops.json
 */
public class ShopWorldData {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String FILE_NAME = "shops.json";

    /** Live cache: dimension string → data instance. Cleared on server stop. */
    private static final Map<String, ShopWorldData> CACHE = new HashMap<>();

    private final Map<Long, ShopData> shops = new HashMap<>();
    private final Path filePath;

    private ShopWorldData(Path filePath) {
        this.filePath = filePath;
    }

    // -------------------------------------------------------------------------
    // Access
    // -------------------------------------------------------------------------

    public static ShopWorldData getOrCreate(ServerLevel level) {
        String dimKey = level.dimension().location().toString();
        return CACHE.computeIfAbsent(dimKey, k -> {
            Path file = resolveFilePath(level);
            ShopWorldData data = new ShopWorldData(file);
            if (Files.exists(file)) {
                data.loadFromDisk();
            }
            return data;
        });
    }

    /** Call on server stop to prevent stale cache across world re-loads. */
    public static void clearCache() {
        CACHE.clear();
    }

    // -------------------------------------------------------------------------
    // File path
    // -------------------------------------------------------------------------

    private static Path resolveFilePath(ServerLevel level) {
        ResourceLocation dimLoc = level.dimension().location();
        return level.getServer()
                .getWorldPath(LevelResource.ROOT)
                .resolve("quickshop")
                .resolve(dimLoc.getNamespace())
                .resolve(dimLoc.getPath())
                .resolve(FILE_NAME);
    }

    // -------------------------------------------------------------------------
    // I/O
    // -------------------------------------------------------------------------

    private void loadFromDisk() {
        try {
            String json = Files.readString(filePath);
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            JsonArray arr = root.getAsJsonArray("shops");
            for (JsonElement el : arr) {
                try {
                    ShopData shop = ShopData.fromJson(el.getAsJsonObject());
                    shops.put(shop.getChestPos().asLong(), shop);
                } catch (Exception e) {
                    Quickshop.LOGGER.error("[QuickShop] Skipping corrupt shop entry: {}", e.getMessage());
                }
            }
            Quickshop.LOGGER.info("[QuickShop] Loaded {} shop(s) from {}", shops.size(), filePath);
        } catch (IOException e) {
            Quickshop.LOGGER.error("[QuickShop] Could not read {}: {}", filePath, e.getMessage());
        }
    }

    public void save() {
        try {
            Files.createDirectories(filePath.getParent());
            JsonObject root = new JsonObject();
            JsonArray arr = new JsonArray();
            for (ShopData shop : shops.values()) {
                arr.add(shop.toJson());
            }
            root.add("shops", arr);
            Files.writeString(filePath, GSON.toJson(root));
        } catch (IOException e) {
            Quickshop.LOGGER.error("[QuickShop] Could not save {}: {}", filePath, e.getMessage());
        }
    }

    // -------------------------------------------------------------------------
    // Mutation
    // -------------------------------------------------------------------------

    public void addShop(ShopData data) {
        shops.put(data.getChestPos().asLong(), data);
        save();
    }

    public void removeShop(BlockPos pos) {
        shops.remove(pos.asLong());
        save();
    }

    /** Mark data as changed and persist immediately. */
    public void markDirty() {
        save();
    }

    // -------------------------------------------------------------------------
    // Queries
    // -------------------------------------------------------------------------

    public ShopData getShop(BlockPos pos) {
        return shops.get(pos.asLong());
    }

    public Collection<ShopData> getAllShops() {
        return shops.values();
    }
}

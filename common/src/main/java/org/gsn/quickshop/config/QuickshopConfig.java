package org.gsn.quickshop.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.architectury.platform.Platform;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import org.gsn.quickshop.Quickshop;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Simple JSON config stored at {@code config/quickshop.json}.
 *
 * <pre>
 * {
 *   "admin_break_item": "minecraft:netherite_axe"
 * }
 * </pre>
 *
 * {@code admin_break_item} — item ID of the tool that allows any player to
 * forcibly remove a shop chest (items & currency drop at the chest position).
 * Defaults to the netherite axe.  Set to {@code ""} to disable.
 */
public final class QuickshopConfig {

    // -----------------------------------------------------------------------
    // Serialised fields  (Gson maps JSON keys to these by name)
    // -----------------------------------------------------------------------

    /** Registry ID of the item that bypasses shop-chest protection. */
    public String admin_break_item = "minecraft:netherite_axe";

    // -----------------------------------------------------------------------
    // Singleton
    // -----------------------------------------------------------------------

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String FILE_NAME = Quickshop.MOD_ID + ".json";

    private static QuickshopConfig INSTANCE = new QuickshopConfig();

    /** Load (or create) the config file.  Called once during mod init. */
    public static void load() {
        Path file = configPath();
        if (Files.exists(file)) {
            try {
                String raw = Files.readString(file);
                QuickshopConfig parsed = GSON.fromJson(raw, QuickshopConfig.class);
                if (parsed != null) INSTANCE = parsed;
            } catch (IOException | com.google.gson.JsonParseException e) {
                // Keep defaults if the file is corrupt
            }
        }
        save(); // always (re)write so missing keys get added
    }

    private static void save() {
        try {
            Path file = configPath();
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(INSTANCE));
        } catch (IOException ignored) {}
    }

    // -----------------------------------------------------------------------
    // API
    // -----------------------------------------------------------------------

    /**
     * Returns {@code true} when the player is holding the configured admin-break
     * item in their main hand and the feature is not disabled.
     */
    public static boolean isAdminBreakItem(ItemStack stack) {
        String cfg = INSTANCE.admin_break_item;
        if (cfg == null || cfg.isBlank() || stack.isEmpty()) return false;
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        return id.equals(cfg.trim());
    }

    public static String getAdminBreakItemId() {
        return INSTANCE.admin_break_item;
    }

    // -----------------------------------------------------------------------

    private static Path configPath() {
        return Platform.getConfigFolder().resolve(FILE_NAME);
    }
}

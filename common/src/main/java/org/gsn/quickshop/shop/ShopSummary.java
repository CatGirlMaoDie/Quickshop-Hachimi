package org.gsn.quickshop.shop;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;

/**
 * Lightweight, client-safe snapshot of a single shop used by the admin GUI.
 * Contains no server-only fields (no owner UUID, no SavedData reference).
 */
public record ShopSummary(
        String ownerName,
        String dimension,
        BlockPos pos,
        ItemStack saleItem,
        int remaining,
        int pricePerItem,
        int earnedCurrency
) {}

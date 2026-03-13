package org.gsn.quickshop.fabric;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import org.gsn.quickshop.Quickshop;
import org.gsn.quickshop.config.QuickshopConfig;
import org.gsn.quickshop.shop.ShopManager;

public final class QuickshopFabric implements ModInitializer {

    @Override
    public void onInitialize() {
        Quickshop.init();

        // Shop chest interaction (open creation / management GUI)
        UseBlockCallback.EVENT.register(QuickshopFabric::onUseBlock);

        // Chest break protection
        PlayerBlockBreakEvents.BEFORE.register(QuickshopFabric::onBlockBreak);

        // Keep display ItemEntities alive + stationary each tick
        ServerTickEvents.END_WORLD_TICK.register(ShopManager::tickDisplayEntities);
    }

    // ------------------------------------------------------------------
    // UseBlock: open shop creation / management GUI
    // ------------------------------------------------------------------

    private static InteractionResult onUseBlock(Player player, Level world,
                                                InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!(world instanceof ServerLevel serverLevel)) return InteractionResult.PASS;
        if (!(player instanceof ServerPlayer serverPlayer)) return InteractionResult.PASS;

        boolean handled = Quickshop.handleChestInteraction(
                serverPlayer, serverLevel, hit.getBlockPos());

        return handled ? InteractionResult.SUCCESS : InteractionResult.PASS;
    }

    // ------------------------------------------------------------------
    // Block break: protect shop chests from non-creative players
    // ------------------------------------------------------------------

    private static boolean onBlockBreak(Level world, Player player,
                                        net.minecraft.core.BlockPos pos,
                                        net.minecraft.world.level.block.state.BlockState state,
                                        net.minecraft.world.level.block.entity.BlockEntity blockEntity) {
        if (!(world instanceof ServerLevel serverLevel)) return true;
        net.minecraft.core.BlockPos canonical = ShopManager.getCanonicalPos(serverLevel, pos);
        if (ShopManager.getShop(serverLevel, canonical) == null) return true; // not a shop chest

        boolean isCreative = player.isCreative();
        boolean hasAdminTool = QuickshopConfig.isAdminBreakItem(player.getMainHandItem());

        if (isCreative || hasAdminTool) {
            // Allow break — clean up shop data and drop goods at chest position
            ShopManager.forceRemoveShop(serverLevel, canonical);
            if (hasAdminTool && !isCreative) {
                player.sendSystemMessage(Component.literal(
                        "[QuickShop] 已使用管理工具强制移除商店，物品已就地掉落"));
            }
            return true;
        }

        // Survival without admin tool: deny break
        player.sendSystemMessage(Component.literal(
                "[QuickShop] 无法破坏商店箱子！请先在管理菜单中移除商店（管理员可使用 "
                + QuickshopConfig.getAdminBreakItemId() + "）"));
        return false;
    }
}

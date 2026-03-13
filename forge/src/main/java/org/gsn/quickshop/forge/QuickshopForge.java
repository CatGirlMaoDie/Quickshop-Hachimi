package org.gsn.quickshop.forge;

import dev.architectury.platform.forge.EventBuses;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.gsn.quickshop.Quickshop;
import org.gsn.quickshop.config.QuickshopConfig;
import org.gsn.quickshop.shop.ShopManager;

@Mod(Quickshop.MOD_ID)
public final class QuickshopForge {

    public QuickshopForge() {
        EventBuses.registerModEventBus(Quickshop.MOD_ID, FMLJavaModLoadingContext.get().getModEventBus());
        Quickshop.init();

        MinecraftForge.EVENT_BUS.addListener(QuickshopForge::onRightClickBlock);
        MinecraftForge.EVENT_BUS.addListener(QuickshopForge::onBlockBreak);
        MinecraftForge.EVENT_BUS.addListener(QuickshopForge::onLevelTick);
    }

    // ------------------------------------------------------------------
    // Shop chest interaction (open creation / management GUI)
    // ------------------------------------------------------------------

    private static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) return;
        if (!(event.getEntity() instanceof ServerPlayer serverPlayer)) return;
        if (!(event.getLevel() instanceof ServerLevel serverLevel)) return;

        boolean handled = Quickshop.handleChestInteraction(
                serverPlayer, serverLevel, event.getPos());

        if (handled) {
            event.setCanceled(true);
            event.setUseBlock(Event.Result.DENY);
            event.setUseItem(Event.Result.DENY);
        }
    }

    // ------------------------------------------------------------------
    // Chest break protection
    // ------------------------------------------------------------------

    private static void onBlockBreak(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel serverLevel)) return;

        // 大箱子归一化（LEFT→RIGHT）；IronChests 等单格容器直接返回原坐标
        BlockPos canonical = ShopManager.getCanonicalPos(serverLevel, event.getPos());
        if (ShopManager.getShop(serverLevel, canonical) == null) return; // not a shop chest

        boolean isCreative = event.getPlayer().isCreative();
        boolean hasAdminTool = QuickshopConfig.isAdminBreakItem(
                event.getPlayer().getMainHandItem());

        if (isCreative || hasAdminTool) {
            // Allow break — clean up shop data and drop goods at chest position
            ShopManager.forceRemoveShop(serverLevel, canonical);
            if (hasAdminTool && !isCreative) {
                event.getPlayer().sendSystemMessage(
                        net.minecraft.network.chat.Component.literal(
                                "[QuickShop] 已使用管理工具强制移除商店，物品已就地掉落"));
            }
        } else {
            // Survival without admin tool: deny break
            event.setCanceled(true);
            event.getPlayer().sendSystemMessage(
                    net.minecraft.network.chat.Component.literal(
                            "[QuickShop] 无法破坏商店箱子！请先在管理菜单中移除商店（管理员可使用 "
                            + QuickshopConfig.getAdminBreakItemId() + "）"));
        }
    }

    // ------------------------------------------------------------------
    // Keep display ItemEntities alive + stationary each tick
    // ------------------------------------------------------------------

    private static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (!(event.level instanceof ServerLevel serverLevel)) return;
        ShopManager.tickDisplayEntities(serverLevel);
    }
}

package org.gsn.quickshop;

import dev.architectury.event.events.common.CommandRegistrationEvent;
import dev.architectury.event.events.common.LifecycleEvent;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.TrappedChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.gsn.quickshop.config.QuickshopConfig;
import org.gsn.quickshop.network.ModNetwork;
import org.gsn.quickshop.shop.ShopData;
import org.gsn.quickshop.shop.ShopManager;
import org.gsn.quickshop.shop.ShopSummary;
import org.gsn.quickshop.shop.ShopWorldData;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

public final class Quickshop {
    public static final String MOD_ID = "quickshop";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static void init() {
        QuickshopConfig.load();
        ModNetwork.registerServerReceivers();
        registerCommands();
        LifecycleEvent.SERVER_STOPPING.register(server -> ShopWorldData.clearCache());
        // Block interaction events are registered per-platform:
        //   Forge → QuickshopForge.java (PlayerInteractEvent.RightClickBlock)
        //   Fabric → QuickshopFabric.java (UseBlockCallback)
    }

    // -------------------------------------------------------------------------
    // /quickshop admin  (requires OP level 2)
    // -------------------------------------------------------------------------

    private static void registerCommands() {
        CommandRegistrationEvent.EVENT.register((dispatcher, registry, selection) ->
            dispatcher.register(
                Commands.literal("quickshop")
                    .then(Commands.literal("admin")
                        .requires(src -> src.hasPermission(2))
                        .executes(ctx -> {
                            if (!(ctx.getSource().getEntity() instanceof ServerPlayer player)) {
                                ctx.getSource().sendFailure(
                                        Component.literal("[QuickShop] 此命令只能由玩家执行"));
                                return 0;
                            }

                            List<ShopSummary> all = new ArrayList<>();
                            for (ServerLevel level : ctx.getSource().getServer().getAllLevels()) {
                                String dimId = level.dimension().location().toString();
                                for (ShopData shop : ShopWorldData.getOrCreate(level).getAllShops()) {
                                    all.add(new ShopSummary(
                                            shop.getOwnerName(), dimId, shop.getChestPos(),
                                            shop.getSaleItem(), shop.getRemainingQuantity(),
                                            shop.getPricePerItem(), shop.getEarnedCurrency()
                                    ));
                                }
                            }

                            ModNetwork.sendOpenAdminScreen(player, all);
                            return 1;
                        })
                    )
            )
        );
    }

    // -------------------------------------------------------------------------
    // Shared chest interaction logic
    // -------------------------------------------------------------------------

    /**
     * Called by platform-specific right-click handlers.
     *
     * @return true  → event handled, cancel vanilla chest opening
     *         false → not handled, let vanilla proceed
     */
    public static boolean handleChestInteraction(ServerPlayer player,
                                                 ServerLevel level,
                                                 BlockPos pos) {
        if (player.isSpectator()) return false;

        BlockState state = level.getBlockState(pos);
        boolean isChest = state.getBlock() instanceof ChestBlock   // 原版箱子 + 陷阱箱
                || isCompatibleContainer(level, pos, state);
        if (!isChest) return false;

        // 大箱子归一化：无论右键哪半，统一使用玩家视角右半（ChestType.LEFT）的坐标
        BlockPos canonicalPos = ShopManager.getCanonicalPos(level, pos);
        ShopData shop = ShopManager.getShop(level, canonicalPos);

        if (shop == null) {
            // No shop — open creation GUI if holding something
            ItemStack handItem = player.getItemInHand(InteractionHand.MAIN_HAND);
            if (handItem.isEmpty()) return false;

            ShopManager.setPendingCreation(player.getUUID(), canonicalPos, handItem.copy());
            ModNetwork.sendOpenCreationScreen(player, handItem, canonicalPos);
            return true;
        } else {
            // Creative mode players and admin-tool holders bypass the shop and
            // open the chest directly (vanilla behaviour).
            if (player.isCreative()
                    || QuickshopConfig.isAdminBreakItem(player.getMainHandItem())) {
                return false;
            }

            if (shop.getOwnerUUID().equals(player.getUUID())) {
                ModNetwork.sendOpenManagementScreen(player, shop);
            } else {
                ShopManager.handlePurchase(player, shop, level);
            }
            return true;
        }
    }

    /**
     * 检测方块是否为可用于箱子商店的容器（兼容 IronChests 等第三方模组）。
     * 排除原版加工型容器（熔炉、漏斗、发射器），避免误触发。
     * ChestBlock 本身已由上层 instanceof 判断处理，此处不重复。
     */
    private static boolean isCompatibleContainer(ServerLevel level, BlockPos pos, BlockState state) {
        Block block = state.getBlock();
        if (block instanceof ChestBlock          // 原版已处理
                || block instanceof AbstractFurnaceBlock
                || block instanceof HopperBlock
                || block instanceof DispenserBlock) {
            return false;
        }
        return level.getBlockEntity(pos) instanceof Container;
    }
}

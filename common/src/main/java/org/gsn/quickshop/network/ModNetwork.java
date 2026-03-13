package org.gsn.quickshop.network;

import dev.architectury.networking.NetworkManager;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.gsn.quickshop.Quickshop;
import org.gsn.quickshop.shop.ShopData;
import org.gsn.quickshop.shop.ShopManager;
import org.gsn.quickshop.shop.ShopSummary;

import java.util.ArrayList;
import java.util.List;

public class ModNetwork {

    // S2C: tell client to open the shop creation screen
    public static final ResourceLocation OPEN_CREATION_SCREEN =
            new ResourceLocation(Quickshop.MOD_ID, "open_creation_screen");

    // C2S: client sends creation parameters to server
    public static final ResourceLocation CREATE_SHOP =
            new ResourceLocation(Quickshop.MOD_ID, "create_shop");

    // S2C: tell client to open the management screen
    public static final ResourceLocation OPEN_MANAGEMENT_SCREEN =
            new ResourceLocation(Quickshop.MOD_ID, "open_management_screen");

    // C2S: owner collects earnings
    public static final ResourceLocation COLLECT_EARNINGS =
            new ResourceLocation(Quickshop.MOD_ID, "collect_earnings");

    // C2S: owner removes the shop
    public static final ResourceLocation REMOVE_SHOP =
            new ResourceLocation(Quickshop.MOD_ID, "remove_shop");

    // C2S: owner opens the chest's physical inventory
    public static final ResourceLocation OPEN_CHEST_INVENTORY =
            new ResourceLocation(Quickshop.MOD_ID, "open_chest_inventory");

    // C2S: owner cancels the shop (drops items at chest position)
    public static final ResourceLocation CANCEL_SHOP =
            new ResourceLocation(Quickshop.MOD_ID, "cancel_shop");

    // S2C: open the admin panel (sent by /quickshop admin)
    public static final ResourceLocation OPEN_ADMIN_SCREEN =
            new ResourceLocation(Quickshop.MOD_ID, "open_admin_screen");

    // C2S: admin teleports to a shop chest
    public static final ResourceLocation TELEPORT_TO_SHOP =
            new ResourceLocation(Quickshop.MOD_ID, "teleport_to_shop");

    /**
     * Register server-side (C2S) receivers. Called from common init.
     */
    public static void registerServerReceivers() {
        // CREATE_SHOP: pricePerItem, currencyItem (quantity is read from player's main hand)
        NetworkManager.registerReceiver(NetworkManager.Side.C2S, CREATE_SHOP, (buf, context) -> {
            int price = buf.readInt();
            ItemStack currency = buf.readItem();
            context.queue(() -> {
                ServerPlayer player = (ServerPlayer) context.getPlayer();
                ShopManager.createShop(player, price, currency);
            });
        });

        // COLLECT_EARNINGS: chestPos
        NetworkManager.registerReceiver(NetworkManager.Side.C2S, COLLECT_EARNINGS, (buf, context) -> {
            BlockPos pos = buf.readBlockPos();
            context.queue(() -> {
                ServerPlayer player = (ServerPlayer) context.getPlayer();
                ShopManager.collectEarnings(player, pos);
            });
        });

        // REMOVE_SHOP: chestPos
        NetworkManager.registerReceiver(NetworkManager.Side.C2S, REMOVE_SHOP, (buf, context) -> {
            BlockPos pos = buf.readBlockPos();
            context.queue(() -> {
                ServerPlayer player = (ServerPlayer) context.getPlayer();
                ShopManager.removeShop(player, pos);
            });
        });

        // CANCEL_SHOP: chestPos — drops remaining items + currency at chest
        NetworkManager.registerReceiver(NetworkManager.Side.C2S, CANCEL_SHOP, (buf, context) -> {
            BlockPos pos = buf.readBlockPos();
            context.queue(() -> {
                ServerPlayer player = (ServerPlayer) context.getPlayer();
                ShopManager.cancelShop(player, pos);
            });
        });

        // TELEPORT_TO_SHOP: chestPos, dimension — OP teleports to a shop chest
        NetworkManager.registerReceiver(NetworkManager.Side.C2S, TELEPORT_TO_SHOP, (buf, context) -> {
            BlockPos pos = buf.readBlockPos();
            String dim  = buf.readUtf();
            context.queue(() -> {
                ServerPlayer player = (ServerPlayer) context.getPlayer();
                if (!player.hasPermissions(2)) return;
                ResourceKey<Level> dimKey = ResourceKey.create(
                        Registries.DIMENSION, new ResourceLocation(dim));
                ServerLevel target = player.getServer().getLevel(dimKey);
                if (target == null) {
                    player.sendSystemMessage(Component.literal(
                            "[QuickShop] 无法找到维度：" + dim));
                    return;
                }
                player.teleportTo(target,
                        pos.getX() + 0.5, pos.getY() + 1.5, pos.getZ() + 0.5,
                        player.getYRot(), player.getXRot());
                player.sendSystemMessage(Component.literal(
                        "[QuickShop] 已传送至商店 " + pos.toShortString()));
            });
        });

        // OPEN_CHEST_INVENTORY: chestPos — owner opens the chest's physical block
        NetworkManager.registerReceiver(NetworkManager.Side.C2S, OPEN_CHEST_INVENTORY, (buf, context) -> {
            BlockPos pos = buf.readBlockPos();
            context.queue(() -> {
                ServerPlayer player = (ServerPlayer) context.getPlayer();
                ServerLevel level = (ServerLevel) player.level();
                ShopData shop = ShopManager.getShop(level, pos);
                if (shop == null || !shop.getOwnerUUID().equals(player.getUUID())) return;

                BlockState state = level.getBlockState(pos);
                if (!(state.getBlock() instanceof ChestBlock chestBlock)) return;

                Container container = ChestBlock.getContainer(chestBlock, state, level, pos, true);
                if (container == null) return;

                int rows = container.getContainerSize() / 9;
                player.openMenu(new SimpleMenuProvider(
                        (id, inv, p) -> rows == 6
                                ? ChestMenu.sixRows(id, inv, container)
                                : ChestMenu.threeRows(id, inv, container),
                        Component.translatable("container.chest")
                ));
            });
        });
    }

    /**
     * Register client-side (S2C) receivers. Called from client init.
     */
    public static void registerClientReceivers() {
        // OPEN_CREATION_SCREEN: saleItem, chestPos
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, OPEN_CREATION_SCREEN, (buf, context) -> {
            ItemStack saleItem = buf.readItem();
            BlockPos chestPos = buf.readBlockPos();
            context.queue(() -> {
                net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
                mc.setScreen(new org.gsn.quickshop.client.screen.ShopCreationScreen(saleItem, chestPos));
            });
        });

        // OPEN_MANAGEMENT_SCREEN: full shop data
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, OPEN_MANAGEMENT_SCREEN, (buf, context) -> {
            ShopData shop = readShopData(buf);
            context.queue(() -> {
                net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
                mc.setScreen(new org.gsn.quickshop.client.screen.ShopManagementScreen(shop));
            });
        });

        // OPEN_ADMIN_SCREEN: list of all shop summaries
        NetworkManager.registerReceiver(NetworkManager.Side.S2C, OPEN_ADMIN_SCREEN, (buf, context) -> {
            int count = buf.readInt();
            List<ShopSummary> list = new ArrayList<>(count);
            for (int i = 0; i < count; i++) list.add(readShopSummary(buf));
            context.queue(() -> {
                net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
                mc.setScreen(new org.gsn.quickshop.client.screen.ShopAdminScreen(list));
            });
        });
    }

    // --- Send helpers (called from server) ---

    public static void sendOpenCreationScreen(ServerPlayer player, ItemStack saleItem, BlockPos chestPos) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeItem(saleItem);
        buf.writeBlockPos(chestPos);
        NetworkManager.sendToPlayer(player, OPEN_CREATION_SCREEN, buf);
    }

    public static void sendOpenManagementScreen(ServerPlayer player, ShopData shop) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        writeShopData(buf, shop);
        NetworkManager.sendToPlayer(player, OPEN_MANAGEMENT_SCREEN, buf);
    }

    // --- Send helpers (called from client) ---

    public static void sendCreateShop(int price, ItemStack currency) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeInt(price);
        buf.writeItem(currency);
        NetworkManager.sendToServer(CREATE_SHOP, buf);
    }

    public static void sendCollectEarnings(BlockPos chestPos) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeBlockPos(chestPos);
        NetworkManager.sendToServer(COLLECT_EARNINGS, buf);
    }

    public static void sendRemoveShop(BlockPos chestPos) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeBlockPos(chestPos);
        NetworkManager.sendToServer(REMOVE_SHOP, buf);
    }

    public static void sendOpenChestInventory(BlockPos chestPos) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeBlockPos(chestPos);
        NetworkManager.sendToServer(OPEN_CHEST_INVENTORY, buf);
    }

    public static void sendCancelShop(BlockPos chestPos) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeBlockPos(chestPos);
        NetworkManager.sendToServer(CANCEL_SHOP, buf);
    }

    public static void sendTeleportToShop(BlockPos chestPos, String dimension) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeBlockPos(chestPos);
        buf.writeUtf(dimension);
        NetworkManager.sendToServer(TELEPORT_TO_SHOP, buf);
    }

    public static void sendOpenAdminScreen(ServerPlayer player, List<ShopSummary> shops) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeInt(shops.size());
        for (ShopSummary s : shops) writeShopSummary(buf, s);
        NetworkManager.sendToPlayer(player, OPEN_ADMIN_SCREEN, buf);
    }

    // --- Serialization helpers ---

    public static void writeShopData(FriendlyByteBuf buf, ShopData shop) {
        buf.writeBlockPos(shop.getChestPos());
        buf.writeItem(shop.getSaleItem());
        buf.writeInt(shop.getRemainingQuantity());
        buf.writeItem(shop.getCurrencyItem());
        buf.writeInt(shop.getPricePerItem());
        buf.writeInt(shop.getEarnedCurrency());
        buf.writeUtf(shop.getOwnerName());
    }

    public static ShopData readShopData(FriendlyByteBuf buf) {
        BlockPos chestPos = buf.readBlockPos();
        ItemStack saleItem = buf.readItem();
        int remaining = buf.readInt();
        ItemStack currency = buf.readItem();
        int price = buf.readInt();
        int earned = buf.readInt();
        String ownerName = buf.readUtf();

        ShopData shop = new ShopData();
        // Use internal field population via a temporary constructor
        ShopData dummy = new ShopData(null, ownerName, chestPos, "",
                saleItem, remaining, currency, price);
        // Re-build properly: set earned currency by reflective means
        // We use a dedicated static factory instead:
        return ShopDataClientView.of(chestPos, saleItem, remaining, currency, price, earned, ownerName);
    }

    private static void writeShopSummary(FriendlyByteBuf buf, ShopSummary s) {
        buf.writeUtf(s.ownerName());
        buf.writeUtf(s.dimension());
        buf.writeBlockPos(s.pos());
        buf.writeItem(s.saleItem());
        buf.writeInt(s.remaining());
        buf.writeInt(s.pricePerItem());
        buf.writeInt(s.earnedCurrency());
    }

    private static ShopSummary readShopSummary(FriendlyByteBuf buf) {
        return new ShopSummary(
                buf.readUtf(),
                buf.readUtf(),
                buf.readBlockPos(),
                buf.readItem(),
                buf.readInt(),
                buf.readInt(),
                buf.readInt()
        );
    }

    /**
     * Lightweight client-side view of shop data (no owner UUID / dimension needed).
     */
    public static class ShopDataClientView {
        public static ShopData of(BlockPos pos, ItemStack saleItem, int remaining,
                                  ItemStack currency, int price, int earned, String ownerName) {
            ShopData d = new ShopData(
                    java.util.UUID.randomUUID(), ownerName, pos, "",
                    saleItem, remaining, currency, price
            );
            // remaining is set in constructor as saleQuantity == remainingQuantity,
            // but we pass the actual remaining here and need to restore earned.
            // Adjust remaining quantity to the real value:
            d.setRemainingQuantity(remaining);
            for (int i = 0; i < earned; i++) d.addEarnedCurrency(1);
            return d;
        }
    }
}

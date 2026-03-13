package org.gsn.quickshop.shop;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import org.gsn.quickshop.mixin.ItemEntityAccessor;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class ShopManager {

    private static final Map<UUID, PendingCreation> pendingCreations = new HashMap<>();

    public static ShopData getShop(ServerLevel level, BlockPos pos) {
        return ShopWorldData.getOrCreate(level).getShop(pos);
    }

    /**
     * 大箱子由两格方块组成，归一化为 ChestType.LEFT 那半的坐标。
     * 注意：Minecraft 的 ChestType 命名基于箱子内部视角，与玩家正视时的左右相反：
     *   ChestType.LEFT  = 玩家正视时的【右】半 → 作为规范坐标（牌子放其前方）
     *   ChestType.RIGHT = 玩家正视时的【左】半
     * 单箱子直接返回原坐标。
     */
    public static BlockPos getCanonicalPos(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof ChestBlock)) return pos;
        ChestType type = state.getValue(ChestBlock.TYPE);
        if (type != ChestType.RIGHT) return pos; // SINGLE 或 LEFT 本身即正则位置
        // RIGHT（玩家视角左半）→ 向 facing.getCounterClockWise() 找到 LEFT（玩家视角右半）
        Direction facing = state.getValue(ChestBlock.FACING);
        return pos.relative(facing.getCounterClockWise());
    }

    public static void setPendingCreation(UUID playerUUID, BlockPos chestPos, ItemStack item) {
        pendingCreations.put(playerUUID, new PendingCreation(chestPos, item));
    }

    public static PendingCreation getPendingCreation(UUID playerUUID) {
        return pendingCreations.get(playerUUID);
    }

    public static void clearPendingCreation(UUID playerUUID) {
        pendingCreations.remove(playerUUID);
    }

    // -------------------------------------------------------------------------
    // Shop lifecycle
    // -------------------------------------------------------------------------

    /**
     * Creates the shop.
     * 初始库存 = 创建时玩家主手物品栏的实际数量（忽略 GUI 中填写的数量）。
     * 物品从主手槽取走后放入箱子，箱子是库存的真实来源。
     */
    public static boolean createShop(ServerPlayer player, int pricePerItem, ItemStack currencyItem) {
        PendingCreation pending = getPendingCreation(player.getUUID());
        if (pending == null) {
            player.sendSystemMessage(Component.literal("[QuickShop] 创建超时，请重新右键箱子"));
            return false;
        }

        ServerLevel level = (ServerLevel) player.level();
        BlockPos chestPos = pending.chestPos();
        ItemStack saleItem = pending.item();

        BlockState state = level.getBlockState(chestPos);
        // Allow vanilla chests and any compatible container (IronChests, etc.)
        Container container = getChestContainer(level, chestPos, state);
        if (container == null) {
            player.sendSystemMessage(Component.literal("[QuickShop] 箱子已消失，无法创建商店"));
            clearPendingCreation(player.getUUID());
            return false;
        }

        // 读取主手当前实际数量作为初始库存
        ItemStack mainHand = player.getMainHandItem();
        int quantity = ItemStack.isSameItem(mainHand, saleItem) ? mainHand.getCount() : 0;
        if (quantity <= 0) {
            player.sendSystemMessage(Component.literal("[QuickShop] 主手没有可出售的物品"));
            clearPendingCreation(player.getUUID());
            return false;
        }
        int space = availableSpace(container, saleItem);
        if (space < quantity) {
            player.sendSystemMessage(Component.literal(
                    "[QuickShop] 箱子空间不足！还需要 " + (quantity - space) + " 格空间"));
            clearPendingCreation(player.getUUID());
            return false;
        }

        // 从主手取走 → 放入箱子
        takeItems(player, saleItem, quantity);
        addItemsToContainer(container, saleItem, quantity);

        String dimKey = level.dimension().location().toString();
        ShopData shop = new ShopData(
                player.getUUID(), player.getName().getString(),
                chestPos, dimKey,
                saleItem, quantity,
                currencyItem, pricePerItem
        );

        spawnDisplayEntity(level, chestPos, saleItem, shop);
        placeSign(level, chestPos, state, shop);

        ShopWorldData.getOrCreate(level).addShop(shop);
        clearPendingCreation(player.getUUID());

        player.sendSystemMessage(Component.literal(
                "[QuickShop] 商店已创建！出售 " + quantity + " 个 " +
                saleItem.getHoverName().getString() +
                "，单价 " + pricePerItem + " 个 " +
                currencyItem.getHoverName().getString()));
        return true;
    }

    /** Owner collects earned currency. */
    public static void collectEarnings(ServerPlayer player, BlockPos chestPos) {
        ServerLevel level = (ServerLevel) player.level();
        ShopData shop = getShop(level, chestPos);
        if (shop == null || !shop.getOwnerUUID().equals(player.getUUID())) return;

        int earned = shop.getEarnedCurrency();
        if (earned <= 0) {
            player.sendSystemMessage(Component.literal("[QuickShop] 暂无收益可领取"));
            return;
        }

        giveItems(player, shop.getCurrencyItem(), earned, null);
        shop.resetEarnedCurrency();
        ShopWorldData.getOrCreate(level).markDirty();
        player.sendSystemMessage(Component.literal("[QuickShop] 已领取 " + earned + " 个 " +
                shop.getCurrencyItem().getHoverName().getString()));
    }

    /**
     * Owner removes the shop.  Remaining items are taken from the chest and
     * returned to the owner's inventory; earned currency is also returned.
     */
    public static void removeShop(ServerPlayer player, BlockPos chestPos) {
        ServerLevel level = (ServerLevel) player.level();
        ShopWorldData worldData = ShopWorldData.getOrCreate(level);
        ShopData shop = worldData.getShop(chestPos);
        if (shop == null || !shop.getOwnerUUID().equals(player.getUUID())) return;

        // Return items from chest to player
        Container container = getChestContainer(level, chestPos);
        if (container != null) {
            returnItemsToPlayer(container, shop.getSaleItem(), player);
        }

        // Return earned currency to player
        int earned = shop.getEarnedCurrency();
        if (earned > 0) {
            giveItems(player, shop.getCurrencyItem(), earned, null);
        }

        cleanupShopEntities(level, shop);
        worldData.removeShop(chestPos);
        player.sendSystemMessage(Component.literal("[QuickShop] 商店已移除，物品已返还"));
    }

    /**
     * Owner cancels the shop.  All items in the chest and earned currency are
     * dropped at the chest's position.
     */
    public static void cancelShop(ServerPlayer player, BlockPos chestPos) {
        ServerLevel level = (ServerLevel) player.level();
        ShopWorldData worldData = ShopWorldData.getOrCreate(level);
        ShopData shop = worldData.getShop(chestPos);
        if (shop == null || !shop.getOwnerUUID().equals(player.getUUID())) return;

        // Drop items from chest at chest position
        Container container = getChestContainer(level, chestPos);
        if (container != null) {
            dropItemsFromContainer(container, shop.getSaleItem(), level, chestPos);
        }

        // Drop earned currency
        int earned = shop.getEarnedCurrency();
        if (earned > 0) {
            giveItems(player, shop.getCurrencyItem(), earned, chestPos);
        }

        cleanupShopEntities(level, shop);
        worldData.removeShop(chestPos);
        player.sendSystemMessage(Component.literal("[QuickShop] 商店已取消，物品已就地掉落"));
    }

    /**
     * Called when the chest is broken externally (creative mode or admin tool).
     * Sale items are already in the chest — they will drop naturally when the
     * block breaks.  We only drop earned currency and clean up attached entities.
     */
    public static void forceRemoveShop(ServerLevel level, BlockPos pos) {
        ShopWorldData worldData = ShopWorldData.getOrCreate(level);
        ShopData shop = worldData.getShop(pos);
        if (shop == null) return;

        // Sale items: already inside the chest — they'll drop when it breaks.
        // Only drop the virtual earned currency.
        int earned = shop.getEarnedCurrency();
        if (earned > 0) {
            ItemStack currency = shop.getCurrencyItem().copy();
            int rem = earned;
            while (rem > 0) {
                int drop = Math.min(rem, currency.getMaxStackSize());
                ItemStack stack = currency.copy();
                stack.setCount(drop);
                Block.popResource(level, pos, stack);
                rem -= drop;
            }
        }

        cleanupShopEntities(level, shop);
        worldData.removeShop(pos);
    }

    /** Non-owner buys one item from the shop. */
    public static void handlePurchase(ServerPlayer buyer, ShopData shop, ServerLevel level) {
        BlockPos chestPos = shop.getChestPos();
        BlockState chestState = level.getBlockState(chestPos);

        // Read actual stock from the chest
        Container container = getChestContainer(level, chestPos, chestState);
        if (container == null) {
            buyer.sendSystemMessage(Component.literal("[QuickShop] 无法访问商店库存"));
            return;
        }

        int actualStock = countItemsInContainer(container, shop.getSaleItem());
        if (actualStock <= 0) {
            buyer.sendSystemMessage(Component.literal("[QuickShop] 该商店已售罄"));
            // Sync cached counter and sign
            shop.setRemainingQuantity(0);
            removeDisplayEntity(level, shop);
            updateSign(level, shop);
            ShopWorldData.getOrCreate(level).markDirty();
            return;
        }

        int price = shop.getPricePerItem();
        int buyerCurrency = countItems(buyer, shop.getCurrencyItem());
        if (buyerCurrency < price) {
            buyer.sendSystemMessage(Component.literal(
                    "[QuickShop] 货币不足！需要 " + price + " 个 " +
                    shop.getCurrencyItem().getHoverName().getString() +
                    "，你只有 " + buyerCurrency + " 个"));
            return;
        }

        // Take currency, take item from chest, give item to buyer
        takeItems(buyer, shop.getCurrencyItem(), price);
        takeOneItemFromContainer(container, shop.getSaleItem());

        ItemStack item = shop.getSaleItem().copy();
        item.setCount(1);
        if (!buyer.getInventory().add(item)) {
            buyer.drop(item, false);
        }

        // Update cached counter from actual chest contents
        int newStock = actualStock - 1;
        shop.setRemainingQuantity(newStock);
        shop.addEarnedCurrency(price);
        ShopWorldData.getOrCreate(level).markDirty();

        updateSign(level, shop);

        buyer.sendSystemMessage(Component.literal(
                "[QuickShop] 购买成功！花费 " + price + " 个 " +
                shop.getCurrencyItem().getHoverName().getString() +
                "，获得 1 个 " + shop.getSaleItem().getHoverName().getString()));

        if (newStock <= 0) {
            removeDisplayEntity(level, shop);
            updateSign(level, shop);
        }
    }

    // -------------------------------------------------------------------------
    // Server tick
    // -------------------------------------------------------------------------

    public static void tickDisplayEntities(ServerLevel level) {
        long time = level.getGameTime();

        // 每 40 tick（2 秒）：将箱子真实库存同步到 ShopData 并刷新牌子
        if (time % 40 == 0) {
            syncAllShopStocks(level);
        }

        // 每 100 tick：重置悬浮物品实体年龄 & 速度，防止自然消失
        if (time % 100 == 0) {
            for (ShopData shop : ShopWorldData.getOrCreate(level).getAllShops()) {
                UUID uuid = shop.getDisplayEntityUUID();
                if (uuid == null) continue;
                Entity entity = level.getEntity(uuid);
                if (entity instanceof ItemEntity itemEntity) {
                    ((ItemEntityAccessor)(Object)itemEntity).setAge(Integer.MIN_VALUE);
                    itemEntity.setDeltaMovement(0, 0, 0);
                }
            }
        }
    }

    /**
     * 遍历本维度所有商店，对比箱子真实物品数与 ShopData 中记录的数量。
     * 有差异时更新记录、刷新牌子；库存从无到有时重新生成悬浮实体。
     */
    private static void syncAllShopStocks(ServerLevel level) {
        boolean anyChanged = false;
        for (ShopData shop : ShopWorldData.getOrCreate(level).getAllShops()) {
            Container container = getChestContainer(level, shop.getChestPos());
            if (container == null) continue;

            int actual = countItemsInContainer(container, shop.getSaleItem());
            if (actual == shop.getRemainingQuantity()) continue;

            int prev = shop.getRemainingQuantity();
            shop.setRemainingQuantity(actual);
            updateSign(level, shop);

            // 库存从 0 恢复：重新生成悬浮展示实体
            if (prev <= 0 && actual > 0) {
                spawnDisplayEntity(level, shop.getChestPos(), shop.getSaleItem(), shop);
            }
            // 库存归零：移除悬浮展示实体
            if (actual <= 0 && shop.getDisplayEntityUUID() != null) {
                removeDisplayEntity(level, shop);
            }

            anyChanged = true;
        }
        if (anyChanged) {
            ShopWorldData.getOrCreate(level).markDirty();
        }
    }

    // -------------------------------------------------------------------------
    // Display entity
    // -------------------------------------------------------------------------

    /**
     * Spawns an ItemEntity (count = 1) above the chest.
     * Vanilla client rendering gives it free Y-axis rotation and bobbing.
     */
    private static void spawnDisplayEntity(ServerLevel level, BlockPos chestPos, ItemStack item, ShopData shop) {
        double x = chestPos.getX() + 0.5;
        double y = chestPos.getY() + 1.0;
        double z = chestPos.getZ() + 0.5;

        // Always display as a single item regardless of shop quantity
        ItemStack display = item.copy();
        display.setCount(1);

        ItemEntity entity = new ItemEntity(level, x, y, z, display);
        entity.setNoGravity(true);
        entity.setDeltaMovement(0, 0, 0);
        entity.setNeverPickUp();
        ((ItemEntityAccessor)(Object)entity).setAge(Integer.MIN_VALUE);

        level.addFreshEntity(entity);
        shop.setDisplayEntityUUID(entity.getUUID());
    }

    private static void removeDisplayEntity(ServerLevel level, ShopData shop) {
        UUID uuid = shop.getDisplayEntityUUID();
        if (uuid == null) return;
        Entity entity = level.getEntity(uuid);
        if (entity != null) entity.remove(Entity.RemovalReason.DISCARDED);
        shop.setDisplayEntityUUID(null);
    }

    private static void cleanupShopEntities(ServerLevel level, ShopData shop) {
        removeDisplayEntity(level, shop);

        if (shop.isHasSign()) {
            BlockPos chestPos = shop.getChestPos();
            BlockState chestState = level.getBlockState(chestPos);
            Direction facing = getBlockFacing(chestState);
            if (facing != null) {
                BlockPos signPos = chestPos.relative(facing);
                if (level.getBlockState(signPos).getBlock() instanceof WallSignBlock) {
                    level.removeBlock(signPos, false);
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Sign
    // -------------------------------------------------------------------------

    private static void placeSign(ServerLevel level, BlockPos chestPos, BlockState chestState, ShopData shop) {
        Direction facing = getBlockFacing(chestState);
        if (facing == null) return;
        BlockPos signPos = chestPos.relative(facing);
        if (!level.getBlockState(signPos).isAir()) return;

        level.setBlockAndUpdate(signPos,
                Blocks.OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, facing));

        if (level.getBlockEntity(signPos) instanceof SignBlockEntity signBE) {
            Component[] lines = buildSignLines(shop);
            signBE.setText(new SignText(lines, lines, DyeColor.BLACK, false), true);
            signBE.setChanged();
        }
        shop.setHasSign(true);
    }

    public static void updateSign(ServerLevel level, ShopData shop) {
        if (!shop.isHasSign()) return;
        BlockState chestState = level.getBlockState(shop.getChestPos());
        Direction facing = getBlockFacing(chestState);
        if (facing == null) return;
        BlockPos signPos = shop.getChestPos().relative(facing);

        if (level.getBlockEntity(signPos) instanceof SignBlockEntity signBE) {
            Component[] lines = buildSignLines(shop);
            signBE.setText(new SignText(lines, lines, DyeColor.BLACK, false), true);
            signBE.setChanged();
        }
    }

    private static Component[] buildSignLines(ShopData shop) {
        Component stockLine = shop.getRemainingQuantity() > 0
                ? Component.literal("剩余:" + shop.getRemainingQuantity()).withStyle(ChatFormatting.GREEN)
                : Component.literal("已售罄").withStyle(ChatFormatting.RED);
        Component nameLine  = Component.empty().append(shop.getSaleItem().getHoverName()).withStyle(ChatFormatting.AQUA);
        Component ownerLine = Component.literal(shop.getOwnerName()).withStyle(ChatFormatting.YELLOW);
        Component priceLine = Component.literal("¥" + shop.getPricePerItem()).withStyle(ChatFormatting.GOLD);
        return new Component[]{stockLine, nameLine, ownerLine, priceLine};
    }

    // -------------------------------------------------------------------------
    // Block-facing helpers
    // -------------------------------------------------------------------------

    /**
     * Returns the horizontal facing direction for any block that supports it.
     * Handles vanilla ChestBlock (and Forge IronChests whose FACING is the same
     * static field instance) via the fast hasProperty path, and falls back to a
     * name-based scan for Fabric IronChests and other third-party mods that
     * declare their own DirectionProperty named "facing".
     *
     * @return the facing Direction, or {@code null} if the block has no FACING.
     */
    private static Direction getBlockFacing(BlockState state) {
        // Fast path: covers vanilla ChestBlock AND Forge IronChests
        // (AbstractIronChestBlock.FACING == HorizontalDirectionalBlock.FACING)
        if (state.hasProperty(ChestBlock.FACING)) {
            return state.getValue(ChestBlock.FACING);
        }
        // Generic fallback: any DirectionProperty named "facing" with a horizontal value
        for (Property<?> prop : state.getProperties()) {
            if (prop instanceof DirectionProperty dirProp
                    && "facing".equals(dirProp.getName())) {
                Direction dir = state.getValue(dirProp);
                if (dir.getAxis().isHorizontal()) return dir;
            }
        }
        return null;
    }

    // -------------------------------------------------------------------------
    // Chest container helpers
    // -------------------------------------------------------------------------

    private static Container getChestContainer(ServerLevel level, BlockPos pos) {
        return getChestContainer(level, pos, level.getBlockState(pos));
    }

    private static Container getChestContainer(ServerLevel level, BlockPos pos, BlockState state) {
        // 原版箱子：通过 ChestBlock 静态方法获取（正确处理大箱子合并容器）
        if (state.getBlock() instanceof ChestBlock chestBlock) {
            return ChestBlock.getContainer(chestBlock, state, level, pos, true);
        }
        // 第三方模组箱子（IronChests 等）：直接读取方块实体的 Container 接口
        if (level.getBlockEntity(pos) instanceof Container container) {
            return container;
        }
        return null;
    }

    /** How many more of {@code item} can fit into {@code container}. */
    private static int availableSpace(Container container, ItemStack item) {
        int space = 0;
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack slot = container.getItem(i);
            if (slot.isEmpty()) {
                space += item.getMaxStackSize();
            } else if (ItemStack.isSameItemSameTags(slot, item)) {
                space += slot.getMaxStackSize() - slot.getCount();
            }
        }
        return space;
    }

    /** Adds {@code amount} copies of {@code item} into {@code container}. */
    private static void addItemsToContainer(Container container, ItemStack item, int amount) {
        int rem = amount;
        // Fill existing partial stacks first
        for (int i = 0; i < container.getContainerSize() && rem > 0; i++) {
            ItemStack slot = container.getItem(i);
            if (!slot.isEmpty() && ItemStack.isSameItemSameTags(slot, item) && slot.getCount() < slot.getMaxStackSize()) {
                int put = Math.min(rem, slot.getMaxStackSize() - slot.getCount());
                slot.grow(put);
                rem -= put;
            }
        }
        // Then fill empty slots
        for (int i = 0; i < container.getContainerSize() && rem > 0; i++) {
            if (container.getItem(i).isEmpty()) {
                int put = Math.min(rem, item.getMaxStackSize());
                ItemStack newStack = item.copy();
                newStack.setCount(put);
                container.setItem(i, newStack);
                rem -= put;
            }
        }
    }

    /** Counts how many of {@code target} are in {@code container}. */
    private static int countItemsInContainer(Container container, ItemStack target) {
        int count = 0;
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack slot = container.getItem(i);
            if (ItemStack.isSameItem(slot, target)) count += slot.getCount();
        }
        return count;
    }

    /** Removes exactly one of {@code target} from {@code container}. */
    private static void takeOneItemFromContainer(Container container, ItemStack target) {
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack slot = container.getItem(i);
            if (ItemStack.isSameItem(slot, target) && slot.getCount() > 0) {
                slot.shrink(1);
                container.setItem(i, slot.isEmpty() ? ItemStack.EMPTY : slot);
                return;
            }
        }
    }

    /** Removes all matching items from {@code container} and gives them to {@code player}. */
    private static void returnItemsToPlayer(Container container, ItemStack target, ServerPlayer player) {
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack slot = container.getItem(i);
            if (ItemStack.isSameItem(slot, target)) {
                if (!player.getInventory().add(slot.copy())) {
                    player.drop(slot.copy(), false);
                }
                container.setItem(i, ItemStack.EMPTY);
            }
        }
    }

    /** Removes all matching items from {@code container} and drops them at {@code pos}. */
    private static void dropItemsFromContainer(Container container, ItemStack target, ServerLevel level, BlockPos pos) {
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack slot = container.getItem(i);
            if (ItemStack.isSameItem(slot, target)) {
                Block.popResource(level, pos, slot.copy());
                container.setItem(i, ItemStack.EMPTY);
            }
        }
    }

    // -------------------------------------------------------------------------
    // Player inventory helpers
    // -------------------------------------------------------------------------

    private static int countItems(ServerPlayer player, ItemStack target) {
        int count = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (ItemStack.isSameItem(stack, target)) count += stack.getCount();
        }
        return count;
    }

    private static void takeItems(ServerPlayer player, ItemStack target, int amount) {
        int rem = amount;
        for (int i = 0; i < player.getInventory().getContainerSize() && rem > 0; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (ItemStack.isSameItem(stack, target)) {
                int take = Math.min(rem, stack.getCount());
                stack.shrink(take);
                rem -= take;
            }
        }
    }

    /**
     * Gives {@code amount} of {@code template} to {@code player}.
     * If {@code dropPos} is non-null, items that don't fit in the inventory are
     * dropped there; otherwise they are thrown from the player.
     */
    private static void giveItems(ServerPlayer player, ItemStack template, int amount, BlockPos dropPos) {
        int rem = amount;
        while (rem > 0) {
            int give = Math.min(rem, template.getMaxStackSize());
            ItemStack stack = template.copy();
            stack.setCount(give);
            if (!player.getInventory().add(stack)) {
                if (dropPos != null) {
                    Block.popResource((ServerLevel) player.level(), dropPos, stack);
                } else {
                    player.drop(stack, false);
                }
            }
            rem -= give;
        }
    }

    // -------------------------------------------------------------------------

    public record PendingCreation(BlockPos chestPos, ItemStack item) {}
}

package org.gsn.quickshop.client.screen;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.gsn.quickshop.network.ModNetwork;
import org.gsn.quickshop.shop.ShopData;

@Environment(EnvType.CLIENT)
public class ShopManagementScreen extends Screen {

    private final ShopData shop;

    private static final int GUI_WIDTH = 220;
    private static final int GUI_HEIGHT = 252;

    public ShopManagementScreen(ShopData shop) {
        super(Component.literal("商店管理"));
        this.shop = shop;
    }

    @Override
    protected void init() {
        int x = (width - GUI_WIDTH) / 2;
        int y = (height - GUI_HEIGHT) / 2;

        // Open chest inventory button (full width)
        addRenderableWidget(Button.builder(
                Component.literal("打开商店库存"),
                btn -> onOpenInventory())
                .pos(x + 16, y + 148)
                .size(188, 20)
                .build());

        // Collect earnings button
        addRenderableWidget(Button.builder(
                Component.literal("领取收益 (" + shop.getEarnedCurrency() + ")"),
                btn -> onCollect())
                .pos(x + 16, y + 172)
                .size(88, 20)
                .build());

        // Remove shop button (returns items to inventory)
        addRenderableWidget(Button.builder(
                Component.literal("移除商店"),
                btn -> onRemove())
                .pos(x + 116, y + 172)
                .size(88, 20)
                .build());

        // Cancel shop button (drops items at chest position)
        addRenderableWidget(Button.builder(
                Component.literal("取消商店 (就地掉落)"),
                btn -> onCancel())
                .pos(x + 16, y + 196)
                .size(188, 20)
                .build());

        // Close button
        addRenderableWidget(Button.builder(
                Component.literal("关闭"),
                btn -> onClose())
                .pos(x + 76, y + 224)
                .size(68, 20)
                .build());
    }

    private void onOpenInventory() {
        ModNetwork.sendOpenChestInventory(shop.getChestPos());
        onClose();
    }

    private void onCollect() {
        ModNetwork.sendCollectEarnings(shop.getChestPos());
        onClose();
    }

    private void onRemove() {
        ModNetwork.sendRemoveShop(shop.getChestPos());
        onClose();
    }

    private void onCancel() {
        ModNetwork.sendCancelShop(shop.getChestPos());
        onClose();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);

        int x = (width - GUI_WIDTH) / 2;
        int y = (height - GUI_HEIGHT) / 2;

        // Panel background
        graphics.fill(x, y, x + GUI_WIDTH, y + GUI_HEIGHT, 0xCC1A1A2E);
        graphics.fill(x + 1, y + 1, x + GUI_WIDTH - 1, y + 3, 0xFF5B86CE);
        graphics.fill(x + 1, y + GUI_HEIGHT - 3, x + GUI_WIDTH - 1, y + GUI_HEIGHT - 1, 0xFF5B86CE);

        // Title
        graphics.drawCenteredString(font,
                Component.literal("商店管理"),
                x + GUI_WIDTH / 2, y + 10, 0xFFE0E0E0);

        // Divider
        graphics.fill(x + 10, y + 22, x + GUI_WIDTH - 10, y + 23, 0x665B86CE);

        // Sale item icon + name
        graphics.renderItem(shop.getSaleItem(), x + 14, y + 30);
        graphics.drawString(font,
                shop.getSaleItem().getHoverName(),
                x + 36, y + 34, 0xFFFFFF);

        // Owner
        graphics.drawString(font,
                Component.literal("店主: " + shop.getOwnerName()),
                x + 14, y + 56, 0xAAAAAA);

        // Remaining stock
        String stockColor = shop.getRemainingQuantity() > 0 ? "§a" : "§c";
        graphics.drawString(font,
                Component.literal("剩余库存: " + stockColor + shop.getRemainingQuantity()),
                x + 14, y + 72, 0xFFFFFF);

        // Price info
        graphics.drawString(font,
                Component.literal("单价: " + shop.getPricePerItem()),
                x + 14, y + 88, 0xFFFFFF);
        graphics.renderItem(shop.getCurrencyItem(), x + 80, y + 84);
        graphics.drawString(font,
                shop.getCurrencyItem().getHoverName(),
                x + 100, y + 88, 0xFFFFFF);

        // Earnings
        graphics.drawString(font,
                Component.literal("待领收益:"),
                x + 14, y + 108, 0xAAAAAA);
        graphics.drawString(font,
                Component.literal("§e" + shop.getEarnedCurrency()),
                x + 80, y + 108, 0xFFFFFF);
        graphics.renderItem(shop.getCurrencyItem(), x + 104, y + 104);

        // Divider above buttons
        graphics.fill(x + 10, y + 140, x + GUI_WIDTH - 10, y + 141, 0x665B86CE);

        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

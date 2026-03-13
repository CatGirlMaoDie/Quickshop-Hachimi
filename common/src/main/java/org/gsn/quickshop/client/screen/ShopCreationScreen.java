package org.gsn.quickshop.client.screen;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.gsn.quickshop.network.ModNetwork;

import java.util.ArrayList;
import java.util.List;

@Environment(EnvType.CLIENT)
public class ShopCreationScreen extends Screen {

    private final ItemStack saleItem;
    private final BlockPos chestPos;

    private EditBox priceBox;

    private final List<ItemStack> currencyPresets = new ArrayList<>();
    private int selectedCurrencyIndex = 0;

    // Layout constants
    private static final int W = 240;
    private static final int H = 196;
    // Colour palette
    private static final int COL_BG       = 0xEA1B1B2E; // dark navy, near-opaque
    private static final int COL_PANEL    = 0xFF252540; // slightly lighter section bg
    private static final int COL_ACCENT   = 0xFF5B86CE; // blue accent line
    private static final int COL_BORDER   = 0xFF3A3A60; // subtle border
    private static final int COL_TEXT     = 0xFFE0E0E0;
    private static final int COL_LABEL    = 0xFFAAAAAA;
    private static final int COL_GREEN    = 0xFF55FF55;
    private static final int COL_SEL_TINT = 0x6055FF55; // green overlay on selected slot

    public ShopCreationScreen(ItemStack saleItem, BlockPos chestPos) {
        super(Component.literal("创建箱子商店"));
        this.saleItem = saleItem;
        this.chestPos = chestPos;
        currencyPresets.add(new ItemStack(Items.DIAMOND));
        currencyPresets.add(new ItemStack(Items.EMERALD));
        currencyPresets.add(new ItemStack(Items.GOLD_INGOT));
        currencyPresets.add(new ItemStack(Items.IRON_INGOT));
    }

    @Override
    protected void init() {
        int ox = (width - W) / 2;
        int oy = (height - H) / 2;

        // ── Price input box (居中) ────────────────────────────────────────────
        priceBox = new EditBox(font, ox + W / 2 - 55, oy + 76, 110, 18, Component.literal("价格"));
        priceBox.setMaxLength(7);
        priceBox.setValue("1");
        priceBox.setFilter(s -> s.isEmpty() || s.matches("\\d+"));
        addRenderableWidget(priceBox);

        // ── Currency preset slots (4 × 24px, top-left of currency section) ────
        int slotY = oy + 114;
        for (int i = 0; i < currencyPresets.size(); i++) {
            final int idx = i;
            addRenderableWidget(Button.builder(Component.empty(), btn -> {
                selectedCurrencyIndex = idx;
            }).pos(ox + 12 + i * 28, slotY).size(24, 24).build());
        }

        // "Use hand item" button
        addRenderableWidget(Button.builder(Component.literal("手持物品作为货币"),
                btn -> useHandItemAsCurrency())
                .pos(ox + 12, slotY + 28)
                .size(140, 18)
                .build());

        // ── Action buttons ────────────────────────────────────────────────────
        addRenderableWidget(Button.builder(Component.literal("✔ 创建商店"), btn -> onConfirm())
                .pos(ox + 12, oy + H - 30)
                .size(124, 20)
                .build());

        addRenderableWidget(Button.builder(Component.literal("✘ 取消"), btn -> onClose())
                .pos(ox + 144, oy + H - 30)
                .size(84, 20)
                .build());
    }

    private void useHandItemAsCurrency() {
        if (minecraft == null || minecraft.player == null) return;
        ItemStack hand = minecraft.player.getMainHandItem();
        if (hand.isEmpty()) return;
        // Replace last custom entry or append
        if (currencyPresets.size() > 4) {
            currencyPresets.set(4, hand.copy());
        } else {
            currencyPresets.add(hand.copy());
        }
        selectedCurrencyIndex = currencyPresets.size() - 1;
        // Re-register the 5th slot button if just added
        rebuildWidgets();
    }

    private void onConfirm() {
        String pStr = priceBox.getValue().trim();
        if (pStr.isEmpty()) return;
        int price;
        try {
            price = Integer.parseInt(pStr);
        } catch (NumberFormatException e) {
            return;
        }
        if (price <= 0) return;
        ItemStack currency = currencyPresets.get(selectedCurrencyIndex).copy();
        currency.setCount(1);
        ModNetwork.sendCreateShop(price, currency);
        onClose();
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Rendering
    // ─────────────────────────────────────────────────────────────────────────

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);

        int ox = (width - W) / 2;
        int oy = (height - H) / 2;

        // ── Outer panel ───────────────────────────────────────────────────────
        g.fill(ox, oy, ox + W, oy + H, COL_BG);
        // top accent bar
        g.fill(ox, oy, ox + W, oy + 2, COL_ACCENT);
        // bottom accent bar
        g.fill(ox, oy + H - 2, ox + W, oy + H, COL_ACCENT);
        // left/right borders
        g.fill(ox, oy, ox + 1, oy + H, COL_BORDER);
        g.fill(ox + W - 1, oy, ox + W, oy + H, COL_BORDER);

        // ── Title ─────────────────────────────────────────────────────────────
        g.drawCenteredString(font, "创建箱子商店", ox + W / 2, oy + 7, COL_TEXT);
        // divider under title
        g.fill(ox + 1, oy + 18, ox + W - 1, oy + 19, COL_BORDER);

        // ── Item info row ─────────────────────────────────────────────────────
        // Section bg
        g.fill(ox + 8, oy + 22, ox + W - 8, oy + 48, COL_PANEL);
        g.fill(ox + 8, oy + 22, ox + 9, oy + 48, COL_ACCENT);   // left accent stripe
        // Item icon centred vertically in the row
        g.renderItem(saleItem, ox + 13, oy + 26);
        g.drawString(font, Component.literal("出售: ").append(saleItem.getHoverName()),
                ox + 34, oy + 31, COL_TEXT);

        // ── Input section ─────────────────────────────────────────────────────
        // Section bg
        g.fill(ox + 8, oy + 53, ox + W - 8, oy + 96, COL_PANEL);

        // 库存提示（左对齐，上行）
        g.drawString(font, "§7库存：自动取自主手物品栏全部", ox + 14, oy + 57, COL_LABEL);
        // 单价标签（居中，下行）
        g.drawCenteredString(font, "单价 (每件)", ox + W / 2, oy + 63, COL_LABEL);

        // Input box is a widget — drawn by super.render() below

        // ── Currency section ─────────────────────────────────────────────────
        g.fill(ox + 8, oy + 100, ox + W - 8, oy + H - 36, COL_PANEL);

        // "货币类型" label
        g.drawString(font, "货币类型:", ox + 13, oy + 103, COL_LABEL);

        // Currency slots (24 × 24 each, 4px gap)
        int slotY = oy + 114;
        int totalPresets = Math.min(currencyPresets.size(), 5); // show up to 5
        for (int i = 0; i < totalPresets; i++) {
            int sx = ox + 12 + i * 28;
            // Slot background
            g.fill(sx, slotY, sx + 24, slotY + 24, 0xFF3A3A5A);
            // Border
            g.fill(sx, slotY, sx + 24, slotY + 1, COL_BORDER);
            g.fill(sx, slotY + 23, sx + 24, slotY + 24, COL_BORDER);
            g.fill(sx, slotY, sx + 1, slotY + 24, COL_BORDER);
            g.fill(sx + 23, slotY, sx + 24, slotY + 24, COL_BORDER);
            // Item (centred in slot: 4px margin on each side)
            g.renderItem(currencyPresets.get(i), sx + 4, slotY + 4);
            // Selection highlight
            if (i == selectedCurrencyIndex) {
                g.fill(sx, slotY, sx + 24, slotY + 24, COL_SEL_TINT);
                g.fill(sx, slotY, sx + 24, slotY + 1, COL_GREEN);
                g.fill(sx, slotY + 23, sx + 24, slotY + 24, COL_GREEN);
                g.fill(sx, slotY, sx + 1, slotY + 24, COL_GREEN);
                g.fill(sx + 23, slotY, sx + 24, slotY + 24, COL_GREEN);
            }
        }

        // Selected currency label to the right of slots
        if (selectedCurrencyIndex < currencyPresets.size()) {
            ItemStack sel = currencyPresets.get(selectedCurrencyIndex);
            g.drawString(font,
                    Component.literal("§a").append(sel.getHoverName()),
                    ox + 12 + totalPresets * 28 + 6, slotY + 8, COL_TEXT);
        }

        // divider above action buttons
        g.fill(ox + 1, oy + H - 36, ox + W - 1, oy + H - 35, COL_BORDER);

        super.render(g, mx, my, pt);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}

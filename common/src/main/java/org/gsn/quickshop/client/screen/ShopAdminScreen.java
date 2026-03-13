package org.gsn.quickshop.client.screen;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.gsn.quickshop.shop.ShopSummary;

import java.util.List;

@Environment(EnvType.CLIENT)
public class ShopAdminScreen extends Screen {

    private final List<ShopSummary> shops;

    // Recomputed in init() and shared between render() and init()
    private int panelX, panelY, panelW, panelH;

    // X offset where each column starts, relative to the row's left edge
    private static final int COL_ICON  = 2;
    private static final int COL_ITEM  = 22;   // item name (top) + price (bottom)
    private static final int COL_OWNER = 128;  // owner name
    private static final int COL_LOC   = 215;  // dimension (top) + xyz (bottom)
    private static final int COL_STAT  = 305;  // stock (top) + earned (bottom)
    private static final int BTN_W     = 46;   // teleport button width
    private static final int BTN_H     = 16;   // teleport button height

    public ShopAdminScreen(List<ShopSummary> shops) {
        super(Component.literal("QuickShop 管理员面板"));
        this.shops = shops;
    }

    @Override
    protected void init() {
        panelX = 10;
        panelY = 15;
        panelW = this.width  - 20;
        panelH = this.height - 30;

        int listTop    = panelY + 40;
        int listBottom = panelY + panelH - 28;
        int listWidth  = panelW - 18;   // leave 9 px margin each side

        ShopList list = new ShopList(minecraft, listWidth, this.height, listTop, listBottom, 24);
        list.setLeftPos(panelX + 9);
        for (ShopSummary s : shops) list.addShop(s, font);
        addRenderableWidget(list);

        addRenderableWidget(Button.builder(
                Component.literal("关闭"), btn -> onClose())
                .pos(panelX + panelW / 2 - 40, panelY + panelH - 24)
                .size(80, 20)
                .build());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float pt) {
        renderBackground(g);

        int rx = panelX, ry = panelY, rw = panelW, rh = panelH;

        // ── Panel background ─────────────────────────────────────────────────
        g.fill(rx, ry, rx + rw, ry + rh, 0xD0101020);

        // Blue accent borders (top, bottom, left, right)
        int b = 0xFF3A7ED8;
        g.fill(rx + 1,      ry + 1,      rx + rw - 1, ry + 3,      b);
        g.fill(rx + 1,      ry + rh - 3, rx + rw - 1, ry + rh - 1, b);
        g.fill(rx + 1,      ry + 1,      rx + 3,      ry + rh - 1, b);
        g.fill(rx + rw - 3, ry + 1,      rx + rw - 1, ry + rh - 1, b);

        // ── Title ─────────────────────────────────────────────────────────────
        g.drawCenteredString(font,
                "§b§lQuickShop §r§7管理员面板   §f[§e" + shops.size() + "§f 个商店]",
                rx + rw / 2, ry + 8, 0xFFFFFF);

        // ── Column headers ────────────────────────────────────────────────────
        // hx aligns with getRowLeft() = listLeftPos + 3 ≈ panelX + 9 + 3 = panelX + 12
        int hx = rx + 12;
        int hy = ry + 28;
        g.fill(rx + 8, hy - 1, rx + rw - 8, hy + 10, 0x55263560);
        g.drawString(font, "§3物品 / 单价",  hx + COL_ITEM,  hy, 0xFFFFFF);
        g.drawString(font, "§3店主",          hx + COL_OWNER, hy, 0xFFFFFF);
        g.drawString(font, "§3维度 / 坐标",   hx + COL_LOC,   hy, 0xFFFFFF);
        g.drawString(font, "§3库存 / 收益",   hx + COL_STAT,  hy, 0xFFFFFF);

        // Thin separator below headers
        g.fill(rx + 8, hy + 10, rx + rw - 8, hy + 11, 0x553A7ED8);

        super.render(g, mouseX, mouseY, pt);

        // ── Empty state ───────────────────────────────────────────────────────
        if (shops.isEmpty()) {
            g.drawCenteredString(font, Component.literal("§7当前没有任何箱子商店"),
                    rx + rw / 2, ry + rh / 2 - 4, 0xFFFFFF);
        }
    }

    @Override
    public boolean isPauseScreen() { return false; }

    // ─────────────────────────────────────────────────────────────────────────
    // Scrollable list
    // ─────────────────────────────────────────────────────────────────────────

    static class ShopList extends ObjectSelectionList<ShopList.ShopEntry> {

        /** 缓存 setLeftPos 传入的左边界，用于 getScrollbarPosition。 */
        private int storedLeft = 0;

        ShopList(Minecraft mc, int width, int height, int top, int bottom, int rowH) {
            super(mc, width, height, top, bottom, rowH);
            setRenderBackground(false);
            setRenderTopAndBottom(false);
        }

        @Override
        public void setLeftPos(int left) {
            super.setLeftPos(left);
            this.storedLeft = left;
        }

        /** 公开包装 protected addEntry，供外部类添加条目。 */
        public void addShop(ShopSummary s, net.minecraft.client.gui.Font f) {
            addEntry(new ShopEntry(s, f));
        }

        @Override
        protected int getScrollbarPosition() { return storedLeft + width - 6; }

        @Override
        public int getRowWidth() { return width - 8; }

        // ── Single row ────────────────────────────────────────────────────────

        static class ShopEntry extends ObjectSelectionList.Entry<ShopEntry> {

            private final ShopSummary shop;
            private final net.minecraft.client.gui.Font font;

            // Cached button bounds from the last render call (absolute screen coords)
            private int lastBtnX, lastBtnY;

            ShopEntry(ShopSummary shop, net.minecraft.client.gui.Font font) {
                this.shop = shop;
                this.font = font;
            }

            @Override
            public Component getNarration() {
                return Component.literal(shop.ownerName() + " 出售 "
                        + shop.saleItem().getHoverName().getString());
            }

            @Override
            public void render(GuiGraphics g, int index, int top, int left, int width,
                               int height, int mouseX, int mouseY, boolean hovered, float pt) {
                // Alternating row tint
                if (hovered) {
                    g.fill(left, top, left + width, top + height, 0x33AADDFF);
                } else if (index % 2 == 0) {
                    g.fill(left, top, left + width, top + height, 0x11FFFFFF);
                }

                final int ly1 = top + 3;   // upper text line
                final int ly2 = top + 13;  // lower text line

                // ── Icon ─────────────────────────────────────────────────────
                g.renderItem(shop.saleItem(), left + COL_ICON, top + 4);

                // ── Item name (upper) + price (lower) ────────────────────────
                g.drawString(font,
                        cut(shop.saleItem().getHoverName().getString(), 13),
                        left + COL_ITEM, ly1, 0xFFFFFF);
                g.drawString(font, "§6¥" + shop.pricePerItem() + "/个",
                        left + COL_ITEM, ly2, 0xFFFFFF);

                // ── Owner name ───────────────────────────────────────────────
                g.drawString(font, "§e" + cut(shop.ownerName(), 11),
                        left + COL_OWNER, ly1, 0xFFFFFF);

                // ── Dimension (upper) + coordinates (lower) ──────────────────
                g.drawString(font, "§7" + dimShort(shop.dimension()),
                        left + COL_LOC, ly1, 0xFFFFFF);
                BlockPos p = shop.pos();
                g.drawString(font, "§8" + p.getX() + "," + p.getY() + "," + p.getZ(),
                        left + COL_LOC, ly2, 0xFFFFFF);

                // ── Stock (upper, green/red) + earned (lower, yellow) ─────────
                boolean inStock = shop.remaining() > 0;
                g.drawString(font, (inStock ? "§a" : "§c") + "剩:" + shop.remaining(),
                        left + COL_STAT, ly1, 0xFFFFFF);
                g.drawString(font, "§e赚:" + shop.earnedCurrency(),
                        left + COL_STAT, ly2, 0xFFFFFF);

                // ── Teleport button ──────────────────────────────────────────
                int btnX = left + width - BTN_W - 2;
                int btnY = top + (height - BTN_H) / 2;
                lastBtnX = btnX;
                lastBtnY = btnY;

                boolean btnHover = mouseX >= btnX && mouseX < btnX + BTN_W
                        && mouseY >= btnY && mouseY < btnY + BTN_H;

                // Button background: teal when idle, brighter on hover
                int bgColor  = btnHover ? 0xFF2AB8B8 : 0xFF1A7A7A;
                int rimColor = btnHover ? 0xFF5FFFFF : 0xFF2AB8B8;

                g.fill(btnX,     btnY,     btnX + BTN_W,     btnY + BTN_H,     bgColor);
                // 1-px border
                g.fill(btnX,     btnY,     btnX + BTN_W,     btnY + 1,         rimColor);
                g.fill(btnX,     btnY + BTN_H - 1, btnX + BTN_W, btnY + BTN_H, rimColor);
                g.fill(btnX,     btnY,     btnX + 1,         btnY + BTN_H,     rimColor);
                g.fill(btnX + BTN_W - 1, btnY, btnX + BTN_W, btnY + BTN_H,    rimColor);

                String label = btnHover ? "§f§l传送" : "§f传送";
                int labelW = font.width("传送");
                g.drawString(font, label,
                        btnX + (BTN_W - labelW) / 2,
                        btnY + (BTN_H - font.lineHeight) / 2,
                        0xFFFFFF, false);
            }

            @Override
            public boolean mouseClicked(double mouseX, double mouseY, int button) {
                if (button == 0
                        && mouseX >= lastBtnX && mouseX < lastBtnX + BTN_W
                        && mouseY >= lastBtnY && mouseY < lastBtnY + BTN_H) {
                    org.gsn.quickshop.network.ModNetwork.sendTeleportToShop(
                            shop.pos(), shop.dimension());
                    net.minecraft.client.Minecraft.getInstance().setScreen(null);
                    return true;
                }
                return false;
            }

            // ── Helpers ───────────────────────────────────────────────────────

            private static String cut(String s, int max) {
                return s.length() <= max ? s : s.substring(0, max - 1) + "…";
            }

            private static String dimShort(String dim) {
                return switch (dim) {
                    case "minecraft:overworld"  -> "主世界";
                    case "minecraft:the_nether" -> "下界";
                    case "minecraft:the_end"    -> "末地";
                    default -> {
                        int i = dim.indexOf(':');
                        yield i >= 0 ? dim.substring(i + 1) : dim;
                    }
                };
            }
        }
    }
}

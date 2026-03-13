package org.gsn.quickshop.shop;

import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;

public class ShopData {

    private UUID ownerUUID;
    private String ownerName;
    private ItemStack saleItem;
    private int remainingQuantity;
    private ItemStack currencyItem;
    private int pricePerItem;
    private int earnedCurrency;
    private BlockPos chestPos;
    private String dimension;
    private UUID displayEntityUUID;
    private boolean hasSign;

    public ShopData() {}

    public ShopData(UUID ownerUUID, String ownerName, BlockPos chestPos, String dimension,
                    ItemStack saleItem, int quantity, ItemStack currencyItem, int pricePerItem) {
        this.ownerUUID = ownerUUID;
        this.ownerName = ownerName;
        this.chestPos = chestPos;
        this.dimension = dimension;
        this.saleItem = saleItem.copy();
        this.remainingQuantity = quantity;
        this.currencyItem = currencyItem.copy();
        this.pricePerItem = pricePerItem;
        this.earnedCurrency = 0;
        this.hasSign = false;
    }

    // -------------------------------------------------------------------------
    // JSON serialization (stored in <world>/quickshop/<namespace>/<path>/shops.json)
    // -------------------------------------------------------------------------

    public JsonObject toJson() {
        JsonObject obj = new JsonObject();
        obj.addProperty("ownerUUID", ownerUUID.toString());
        obj.addProperty("ownerName", ownerName);
        obj.addProperty("chestX", chestPos.getX());
        obj.addProperty("chestY", chestPos.getY());
        obj.addProperty("chestZ", chestPos.getZ());
        obj.addProperty("dimension", dimension);
        obj.addProperty("saleItem", saleItem.save(new CompoundTag()).toString());
        obj.addProperty("remainingQuantity", remainingQuantity);
        obj.addProperty("currencyItem", currencyItem.save(new CompoundTag()).toString());
        obj.addProperty("pricePerItem", pricePerItem);
        obj.addProperty("earnedCurrency", earnedCurrency);
        if (displayEntityUUID != null) {
            obj.addProperty("displayEntityUUID", displayEntityUUID.toString());
        }
        obj.addProperty("hasSign", hasSign);
        return obj;
    }

    public static ShopData fromJson(JsonObject obj) throws Exception {
        ShopData data = new ShopData();
        data.ownerUUID       = UUID.fromString(obj.get("ownerUUID").getAsString());
        data.ownerName       = obj.get("ownerName").getAsString();
        data.chestPos        = new BlockPos(
                obj.get("chestX").getAsInt(),
                obj.get("chestY").getAsInt(),
                obj.get("chestZ").getAsInt());
        data.dimension       = obj.get("dimension").getAsString();
        data.saleItem        = ItemStack.of(TagParser.parseTag(obj.get("saleItem").getAsString()));
        data.remainingQuantity = obj.get("remainingQuantity").getAsInt();
        data.currencyItem    = ItemStack.of(TagParser.parseTag(obj.get("currencyItem").getAsString()));
        data.pricePerItem    = obj.get("pricePerItem").getAsInt();
        data.earnedCurrency  = obj.get("earnedCurrency").getAsInt();
        if (obj.has("displayEntityUUID")) {
            data.displayEntityUUID = UUID.fromString(obj.get("displayEntityUUID").getAsString());
        }
        data.hasSign = obj.has("hasSign") && obj.get("hasSign").getAsBoolean();
        return data;
    }

    // --- Getters & Setters ---
    public UUID getOwnerUUID() { return ownerUUID; }
    public String getOwnerName() { return ownerName; }
    public ItemStack getSaleItem() { return saleItem; }
    public int getRemainingQuantity() { return remainingQuantity; }
    public void setRemainingQuantity(int qty) { this.remainingQuantity = qty; }
    public ItemStack getCurrencyItem() { return currencyItem; }
    public int getPricePerItem() { return pricePerItem; }
    public int getEarnedCurrency() { return earnedCurrency; }
    public void addEarnedCurrency(int amount) { this.earnedCurrency += amount; }
    public void resetEarnedCurrency() { this.earnedCurrency = 0; }
    public BlockPos getChestPos() { return chestPos; }
    public String getDimension() { return dimension; }
    public UUID getDisplayEntityUUID() { return displayEntityUUID; }
    public void setDisplayEntityUUID(UUID uuid) { this.displayEntityUUID = uuid; }
    public boolean isHasSign() { return hasSign; }
    public void setHasSign(boolean hasSign) { this.hasSign = hasSign; }
}

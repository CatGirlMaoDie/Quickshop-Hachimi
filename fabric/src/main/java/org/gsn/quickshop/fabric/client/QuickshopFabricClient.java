package org.gsn.quickshop.fabric.client;

import net.fabricmc.api.ClientModInitializer;

public final class QuickshopFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        org.gsn.quickshop.client.QuickshopClient.initClient();
    }
}

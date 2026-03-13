package org.gsn.quickshop.client;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import org.gsn.quickshop.network.ModNetwork;

@Environment(EnvType.CLIENT)
public class QuickshopClient {

    public static void initClient() {
        ModNetwork.registerClientReceivers();
    }
}

package org.gsn.quickshop.forge;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.gsn.quickshop.Quickshop;
import org.gsn.quickshop.client.QuickshopClient;

@Mod.EventBusSubscriber(modid = Quickshop.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public class QuickshopForgeClient {

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        QuickshopClient.initClient();
    }
}

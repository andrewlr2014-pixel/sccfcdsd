package com.grinner.client;

import com.grinner.GrinnerEntity;
import com.grinner.GrinnerMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

@Mod.EventBusSubscriber(modid = GrinnerMod.ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public class ClientSetup {
    static class Renderer extends GeoEntityRenderer<GrinnerEntity> {
        Renderer(EntityRendererProvider.Context ctx) {
            super(ctx, new GrinnerModel());
            shadowRadius = 0.9F;
            addRenderLayer(new AutoGlowingGeoLayer<>(this));
        }
        @Override protected float getDeathMaxRotation(GrinnerEntity e) { return 0; }
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerEntityRenderer(GrinnerMod.GRINNER.get(), Renderer::new);
    }

    /** Limited black box view. Change 6 to 4 for a tighter box. */
    @SubscribeEvent
    public static void overlay(RegisterGuiOverlaysEvent e) {
        e.registerBelowAll("blackbox", (gui, g, pt, w, h) -> {
            var p = Minecraft.getInstance().player;
            if (p == null || p.isCreative() || p.isSpectator()) return;
            int x = w / 6, y = h / 6;
            g.fill(0, 0, w, y, 0xFF000000);
            g.fill(0, h - y, w, h, 0xFF000000);
            g.fill(0, y, x, h - y, 0xFF000000);
            g.fill(w - x, y, w, h - y, 0xFF000000);
        });
    }
}

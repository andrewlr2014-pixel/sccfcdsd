package com.grinner.client;

import com.grinner.GrinnerEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.nyfaria.awcapi.ClientClimberHelper;
import net.minecraft.client.renderer.MultiBufferSource;
import com.grinner.GrinnerMod;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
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
        @Override
        public void render(GrinnerEntity e, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffer, int light) {
            pose.pushPose();
            ClientClimberHelper.preRenderClimber(e, partialTick, pose);
            super.render(e, yaw, partialTick, pose, buffer, light);
            ClientClimberHelper.postRenderClimber(e, partialTick, pose, buffer);
            pose.popPose();
        }
        @Override protected float getDeathMaxRotation(GrinnerEntity e) { return 0; }
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerEntityRenderer(GrinnerMod.GRINNER.get(), Renderer::new);
    }
}

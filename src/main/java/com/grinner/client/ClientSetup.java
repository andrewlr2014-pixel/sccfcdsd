package com.grinner.client;

import com.grinner.GrinnerEntity;
import com.grinner.GrinnerMod;
import com.grinner.Net;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import org.joml.Quaternionf;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

@Mod.EventBusSubscriber(modid = GrinnerMod.ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public class ClientSetup {
    static class Renderer extends GeoEntityRenderer<GrinnerEntity> {
        Renderer(EntityRendererProvider.Context ctx) {
            super(ctx, new GrinnerModel());
            shadowRadius = 0.9F;
            addRenderLayer(new AutoGlowingGeoLayer<GrinnerEntity>(this) {
                @Override
                public void render(PoseStack pose, GrinnerEntity e, BakedGeoModel model, RenderType type, MultiBufferSource buffer,
                                   VertexConsumer consumer, float partialTick, int light, int overlay) {
                    if (!e.isSilhouette()) super.render(pose, e, model, type, buffer, consumer, partialTick, light, overlay);
                }
            });
        }

        @Override
        public void render(GrinnerEntity e, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffer, int light) {
            if (e.isInvisible()) return;
            // silhouettes are unlit; he also flickers out for a blink now and then while staring
            if (e.getPhase() <= GrinnerEntity.STALKER && (e.tickCount + e.getId()) % 173 < 3) return;
            float goal = e.getSurface() == 1 ? 90 : e.getSurface() == 2 ? 180 : 0;
            float now = e.tickCount + partialTick;
            e.tilt += (goal - e.tilt) * (1 - (float) Math.exp(-Mth.clamp(now - e.tiltTime, 0, 5) * 0.18F));
            e.tiltTime = now;
            float body = Mth.rotLerp(partialTick, e.yBodyRotO, e.yBodyRot) * Mth.DEG_TO_RAD;
            float t = e.tilt * Mth.DEG_TO_RAD;
            float wall = Mth.sin(Math.min(t, Mth.PI)), roof = Math.max(0, -Mth.cos(t));
            pose.pushPose();
            pose.translate(-Mth.sin(body) * 0.6F * wall, e.getBbHeight() * roof + 1.1F * wall, Mth.cos(body) * 0.6F * wall);
            pose.mulPose(new Quaternionf().rotationAxis(-t, Mth.cos(body), 0, Mth.sin(body)));
            if (e.isSqueezing()) pose.scale(0.55F, 0.55F, 0.55F);
            super.render(e, yaw, partialTick, pose, buffer, e.isSilhouette() ? 0 : light);
            pose.popPose();
        }
        @Override protected float getDeathMaxRotation(GrinnerEntity e) { return 0; }
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerEntityRenderer(GrinnerMod.GRINNER.get(), Renderer::new);
    }

    private static boolean held(net.minecraft.world.item.Item item) {
        var p = Minecraft.getInstance().player;
        return p != null && (p.getMainHandItem().is(item) || p.getOffhandItem().is(item));
    }

    /** The 3D models light up: EMF lamps follow the reading and blink, the box screen animates when on. */
    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            ItemProperties.register(GrinnerMod.EMF.get(), new ResourceLocation(GrinnerMod.ID, "level"),
                    (stack, level, entity, seed) -> ClientDevices.lights() / 5.0F);
            for (var device : new net.minecraft.world.item.Item[]{GrinnerMod.SENSOR.get(), GrinnerMod.REM_POD.get()})
                ItemProperties.register(device, new ResourceLocation(GrinnerMod.ID, "lit"),
                        (stack, level, entity, seed) -> stack.hasTag() && stack.getTag().getBoolean("lit") ? 1 : 0);
            ItemProperties.register(GrinnerMod.SPIRIT_BOX.get(), new ResourceLocation(GrinnerMod.ID, "on"),
                    (stack, level, entity, seed) -> stack.hasTag() && stack.getTag().getBoolean("on") ? 1 : 0);
        });
    }

    @SubscribeEvent
    public static void hud(RegisterGuiOverlaysEvent e) {
        e.registerAboveAll("grinner_hud", (gui, g, partialTick, width, height) -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.options.hideGui || mc.player.isSpectator()) return;
            int y = 6;
            int noise = Net.clientNoise;
            if (noise >= 0 && !mc.player.isCreative()) {
                g.drawString(mc.font, "NOISE", 6, y, 0xFFFFFF);
                g.fill(42, y, 124, y + 8, 0xAA000000);
                g.fill(43, y + 1, 43 + noise * 80 / 100, y + 7, noise >= 60 ? 0xFFDD2222 : noise >= 30 ? 0xFFDDCC22 : 0xFF33CC44);
                y += 14;
            }
            if (held(GrinnerMod.EMF.get())) {
                int[] colors = {0xFF33CC44, 0xFF99DD33, 0xFFDDCC22, 0xFFEE8822, 0xFFFF2222};
                int lit = ClientDevices.lights();
                g.drawString(mc.font, "EMF", 6, y, 0xFFFFFF);
                for (int i = 0; i < 5; i++) g.fill(42 + i * 12, y, 50 + i * 12, y + 8, i < lit ? colors[i] : 0xFF333333);
                y += 14;
            }
            if (!mc.player.isCreative()) {
                g.drawString(mc.font, "SANITY " + Net.clientSanity + "%", 6, y, Net.clientSanity < 30 ? 0xFF5555 : 0xCCCCFF);
                y += 12;
            }
            if (held(GrinnerMod.THERMOMETER.get())) {
                g.drawString(mc.font, "TEMP " + Net.clientTemperature + "\u00B0C", 6, y, Net.clientTemperature < 0 ? 0x66CCFF : 0xFFFFFF);
                y += 12;
            }
            if (ClientDevices.boxOn()) g.drawString(mc.font, "SPIRIT BOX  " + ClientDevices.frequency() + " FM", 6, y, 0x66FF99);
        });
    }
}

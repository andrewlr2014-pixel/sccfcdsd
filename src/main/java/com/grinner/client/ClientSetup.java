package com.grinner.client;

import com.grinner.GrinnerEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import net.minecraft.client.renderer.MultiBufferSource;
import com.grinner.GrinnerMod;
import com.grinner.Net;
import net.minecraft.client.Minecraft;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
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
        /** Eases between floor, wall and ceiling instead of snapping. */
        @Override
        public void render(GrinnerEntity e, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffer, int light) {
            if (e.isInvisible()) return; // hides the glowing face too
            Vec3 normal = e.calculateOrientation(partialTick).normal;
            float up = e.getVerticalOffset(partialTick);
            Vec3 offset = new Vec3(
                    e.getAttachmentOffset(Direction.Axis.X, partialTick) - normal.x * up,
                    e.getAttachmentOffset(Direction.Axis.Y, partialTick) - normal.y * up,
                    e.getAttachmentOffset(Direction.Axis.Z, partialTick) - normal.z * up);
            float now = e.tickCount + partialTick;
            if (e.tilt == null) { e.tilt = normal; e.tiltOffset = offset; }
            double k = 1 - Math.exp(-Math.max(0, Math.min(5, now - e.tiltTime)) * 0.22);
            e.tiltTime = now;
            e.tilt = e.tilt.lerp(normal, k);
            // straight down to ceiling: nudge so the turn has a direction
            if (e.tilt.lengthSqr() < 0.01) e.tilt = new Vec3(0.1, 0, 0);
            e.tilt = e.tilt.normalize();
            e.tiltOffset = e.tiltOffset.lerp(offset, k);

            pose.pushPose();
            pose.translate(e.tiltOffset.x, e.tiltOffset.y, e.tiltOffset.z);
            pose.mulPose(new Quaternionf().rotationTo(0, 1, 0, (float) e.tilt.x, (float) e.tilt.y, (float) e.tilt.z));
            super.render(e, yaw, partialTick, pose, buffer, light);
            pose.popPose();
        }
        @Override protected float getDeathMaxRotation(GrinnerEntity e) { return 0; }
    }

    @SubscribeEvent
    public static void hud(RegisterGuiOverlaysEvent e) {
        e.registerAboveAll("grinner_hud", (gui, g, partialTick, width, height) -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.level == null || mc.options.hideGui || mc.player.isSpectator()) return;
            int y = 6;
            int noise = Net.clientNoise;
            if (noise >= 0 && !mc.player.isCreative()) {
                g.drawString(mc.font, "NOISE", 6, y, 0xFFFFFF);
                g.fill(42, y, 124, y + 8, 0xAA000000);
                g.fill(43, y + 1, 43 + noise * 80 / 100, y + 7, noise >= 60 ? 0xFFDD2222 : noise >= 30 ? 0xFFDDCC22 : 0xFF33CC44);
                y += 14;
            }
            if (!mc.player.getMainHandItem().is(GrinnerMod.EMF.get()) && !mc.player.getOffhandItem().is(GrinnerMod.EMF.get())) return;
            double best = 999;
            for (var entity : mc.level.entitiesForRendering())
                if (entity instanceof GrinnerEntity gr && gr.isAlive()) best = Math.min(best, gr.distanceTo(mc.player));
            int dots = best < 7 ? 5 : best < 14 ? 4 : best < 24 ? 3 : best < 36 ? 2 : best < 52 ? 1 : 0;
            int[] colors = {0xFF33CC44, 0xFF99DD33, 0xFFDDCC22, 0xFFEE8822, 0xFFDD2222};
            g.drawString(mc.font, "EMF", 6, y, 0xFFFFFF);
            for (int i = 0; i < 5; i++) {
                int color = i < dots ? (dots == 5 ? 0xFFFF0000 : colors[i]) : 0xFF333333;
                g.fill(42 + i * 12, y, 50 + i * 12, y + 8, color);
            }
        });
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerEntityRenderer(GrinnerMod.GRINNER.get(), Renderer::new);
    }
}

package com.grinner;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** Sends your noise level to your screen. -1 hides the meter. */
public class Net {
    public record Noise(int value) { }
    public static volatile int clientNoise = -1;
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(GrinnerMod.ID, "main"), () -> "1", "1"::equals, "1"::equals);

    static void register() {
        CHANNEL.registerMessage(0, Noise.class,
                (msg, buf) -> buf.writeInt(msg.value()),
                buf -> new Noise(buf.readInt()),
                (msg, ctx) -> {
                    ctx.get().enqueueWork(() -> clientNoise = msg.value());
                    ctx.get().setPacketHandled(true);
                });
    }

    static void send(ServerPlayer p, int value) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new Noise(value));
    }
}

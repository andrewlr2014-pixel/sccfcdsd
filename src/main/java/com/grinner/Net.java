package com.grinner;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** Noise meter, EMF level and "the world went quiet", sent to your screen. */
public class Net {
    public record Status(int noise, int emf, int silence) { }
    public static volatile int clientNoise = -1, clientEmf, clientSilence;
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(GrinnerMod.ID, "main"), () -> "2", "2"::equals, "2"::equals);

    static void register() {
        CHANNEL.registerMessage(0, Status.class,
                (msg, buf) -> { buf.writeInt(msg.noise()); buf.writeInt(msg.emf()); buf.writeInt(msg.silence()); },
                buf -> new Status(buf.readInt(), buf.readInt(), buf.readInt()),
                (msg, ctx) -> {
                    ctx.get().enqueueWork(() -> {
                        clientNoise = msg.noise();
                        clientEmf = msg.emf();
                        clientSilence = msg.silence();
                    });
                    ctx.get().setPacketHandled(true);
                });
    }

    static void send(ServerPlayer p, int noise, int emf, int silence) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new Status(noise, emf, silence));
    }
}

package com.grinner;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** Noise meter, EMF level and "the world went quiet", sent to your screen. */
public class Net {
    public record Ask(int question) { }
    public record Status(int noise, int emf, int silence, int temperature, int sanity) { }
    public static volatile int clientNoise = -1, clientEmf, clientSilence, clientTemperature = 18, clientSanity = 100;
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(GrinnerMod.ID, "main"), () -> "3", "3"::equals, "3"::equals);

    static void register() {
        CHANNEL.registerMessage(1, Ask.class,
                (msg, buf) -> buf.writeInt(msg.question()),
                buf -> new Ask(buf.readInt()),
                (msg, ctx) -> {
                    ctx.get().enqueueWork(() -> {
                        ServerPlayer sender = ctx.get().getSender();
                        if (sender != null && msg.question() >= 0 && msg.question() < GameEvents.QUESTIONS.length)
                            GameEvents.ask(sender, GameEvents.QUESTIONS[msg.question()]);
                    });
                    ctx.get().setPacketHandled(true);
                });
        CHANNEL.registerMessage(0, Status.class,
                (msg, buf) -> { buf.writeInt(msg.noise()); buf.writeInt(msg.emf()); buf.writeInt(msg.silence()); buf.writeInt(msg.temperature()); buf.writeInt(msg.sanity()); },
                buf -> new Status(buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt()),
                (msg, ctx) -> {
                    ctx.get().enqueueWork(() -> {
                        clientNoise = msg.noise();
                        clientEmf = msg.emf();
                        clientSilence = msg.silence();
                        clientTemperature = msg.temperature();
                        clientSanity = msg.sanity();
                    });
                    ctx.get().setPacketHandled(true);
                });
    }

    public static void ask(int question) { CHANNEL.sendToServer(new Ask(question)); }

    static void send(ServerPlayer p, int noise, int emf, int silence, int temperature, int sanity) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new Status(noise, emf, silence, temperature, sanity));
    }
}

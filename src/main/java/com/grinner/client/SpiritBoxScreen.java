package com.grinner.client;

import com.grinner.GameEvents;
import com.grinner.Net;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Pick a sentence to say into the Spirit Box. */
public class SpiritBoxScreen extends Screen {
    private SpiritBoxScreen() { super(Component.literal("Spirit Box")); }

    public static void open() { Minecraft.getInstance().setScreen(new SpiritBoxScreen()); }

    @Override
    protected void init() {
        int w = Math.min(190, width / 2 - 8), top = height / 2 - 72;
        for (int i = 0; i < GameEvents.QUESTIONS.length; i++) {
            final int id = i;
            addRenderableWidget(Button.builder(Component.literal(GameEvents.QUESTIONS[i]), b -> {
                Net.ask(id);
                onClose();
            }).bounds(width / 2 - w - 3 + (i % 2) * (w + 6), top + (i / 2) * 23, w, 20).build());
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        g.drawCenteredString(font, "SPIRIT BOX - ask something  (sneak + right-click turns it off)", width / 2, height / 2 - 90, 0x66FF99);
        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}

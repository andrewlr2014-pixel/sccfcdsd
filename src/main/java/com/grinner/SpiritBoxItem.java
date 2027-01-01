package com.grinner;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Right-click to switch on or off. Ask questions in chat while it scans. */
public class SpiritBoxItem extends Item {
    public SpiritBoxItem(Properties properties) { super(properties); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        boolean wasOn = stack.getOrCreateTag().getBoolean("on");
        // sneak + right-click switches off; plain right-click opens the question list
        if (level.isClientSide && !player.isShiftKeyDown())
            net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                    () -> () -> com.grinner.client.SpiritBoxScreen.open());
        if (!level.isClientSide && (player.isShiftKeyDown() || !wasOn)) {
            boolean on = !wasOn;
            stack.getOrCreateTag().putBoolean("on", on);
            level.playSound(null, player.blockPosition(), ModSounds.STATIC.get(), player.getSoundSource(), 0.8F, on ? 1.2F : 0.6F);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) { return slotChanged; }
}

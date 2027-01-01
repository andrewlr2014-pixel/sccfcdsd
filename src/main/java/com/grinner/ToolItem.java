package com.grinner;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;

/** Motion sensor and REM pod: use on the ground to set one down. The thermometer just needs holding. */
public class ToolItem extends Item {
    private final String kind;

    public ToolItem(String kind, Properties properties) {
        super(properties);
        this.kind = kind;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (!kind.equals("sensor") && !kind.equals("rem")) return InteractionResult.PASS;
        if (context.getPlayer() instanceof ServerPlayer p) {
            Equipment.place(p, kind, context.getClickedPos().relative(context.getClickedFace()));
            if (!p.isCreative()) context.getItemInHand().shrink(1);
        }
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }
}

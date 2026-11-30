package com.solace.compat.performance;

import com.pockyl.handson_delight.station.KitchenBoard;
import com.pockyl.handson_delight.station.KitchenCuisine;
import com.pockyl.handson_delight.station.KitchenKeg;
import com.pockyl.handson_delight.station.KitchenSteamer;
import net.minecraft.world.level.block.entity.BlockEntity;
import vectorwing.farmersdelight.common.block.entity.AbstractStoveBlockEntity;
import vectorwing.farmersdelight.common.block.entity.CookingPotBlockEntity;
import vectorwing.farmersdelight.common.block.entity.SkilletBlockEntity;

/**
 * Hands-on Delight 1.5.0 hooks {@code BlockEntityRenderDispatcher.render} for every block entity drawn, each
 * frame, and runs a chain of instanceof checks (four of them against interfaces, which are slow negative checks
 * before Java 23) to find its own stations (1.3% of the render thread in the starter village). Whether a block
 * entity can be a station depends only on its class, so the answer is cached per class and the handler is
 * skipped for every other block entity.
 */
public final class HandsOnStationGate {
    private static final ClassValue<Boolean> STATION_TYPE = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            return AbstractStoveBlockEntity.class.isAssignableFrom(type)
                    || SkilletBlockEntity.class.isAssignableFrom(type)
                    || CookingPotBlockEntity.class.isAssignableFrom(type)
                    || KitchenCuisine.class.isAssignableFrom(type)
                    || KitchenBoard.class.isAssignableFrom(type)
                    || KitchenKeg.class.isAssignableFrom(type)
                    || KitchenSteamer.class.isAssignableFrom(type)
                    // KitchenGrill.isGrill / KitchenBasin.isBasin compare the exact class name
                    || type.getName().equals("com.mao.barbequesdelight.content.block.GrillBlockEntity")
                    || type.getName().equals("com.mao.barbequesdelight.content.block.BasinBlockEntity");
        }
    };

    private HandsOnStationGate() {
    }

    /** True when Hands-on Delight's render hook cannot apply to this block entity. Called from the patched handler. */
    public static boolean skip(BlockEntity blockEntity) {
        return blockEntity != null && !STATION_TYPE.get(blockEntity.getClass());
    }
}

package org.gsn.quickshop.mixin;

import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ItemEntity.class)
public interface ItemEntityAccessor {
    /** Directly write the internal {@code age} field to prevent vanilla despawn. */
    @Accessor("age")
    void setAge(int age);
}

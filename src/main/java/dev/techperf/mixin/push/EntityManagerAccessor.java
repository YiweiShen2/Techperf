package dev.techperf.mixin.push;

import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(PersistentEntitySectionManager.class)
public interface EntityManagerAccessor<T extends net.minecraft.world.level.entity.EntityAccess> {
    @Accessor("sectionStorage") EntitySectionStorage<T> techperf$sectionStorage();
}

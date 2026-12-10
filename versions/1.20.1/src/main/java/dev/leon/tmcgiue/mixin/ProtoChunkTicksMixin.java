package dev.leon.tmcgiue.mixin;

import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.ticks.ProtoChunkTicks;
import net.minecraft.world.ticks.SavedTick;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.function.Function;

/**
 * 1.20.1 PORT of 26.3's ProtoChunkTicksMixin: a chunk that is still being generated gets ticks scheduled into its list by the worldgen threads of its neighbours while
 * terrain preloading (ChunkPreloader) saves it on the server thread; save walked the live list (ConcurrentModificationException). It walks a copy
 * (scheduledTicks makes one). 1.20.1: save(long, Function) builds the tag itself (26.3: pack gives the list).
 */
@Mixin(ProtoChunkTicks.class)
public abstract class ProtoChunkTicksMixin<T> {
    @Shadow
    public abstract List<SavedTick<T>> scheduledTicks();

    @Inject(method = "save", at = @At("HEAD"), cancellable = true)
    private void tmcgiue$saveCopy(long gameTime, Function<T, String> names, CallbackInfoReturnable<Tag> cir) {
        ListTag list = new ListTag();
        for (SavedTick<T> tick : scheduledTicks()) {
            list.add(tick.save(names));
        }
        cir.setReturnValue(list);
    }
}

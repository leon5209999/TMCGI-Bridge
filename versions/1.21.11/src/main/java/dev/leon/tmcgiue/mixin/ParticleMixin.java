package dev.leon.tmcgiue.mixin;

import dev.leon.tmcgiue.ParticleTypes;
import net.minecraft.client.particle.Particle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Gives every particle a place for its type id (ParticleTypes). */
@Mixin(Particle.class)
public abstract class ParticleMixin implements ParticleTypes.Holder {
    @Unique
    private String tmcgiue$type;

    @Override
    public String tmcgiue$type() {
        return tmcgiue$type;
    }

    @Override
    public void tmcgiue$setType(String type) {
        tmcgiue$type = type;
    }
}

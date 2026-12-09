package com.ryouhei.taczprecision.compat;

import com.ryouhei.taczprecision.hitbox.BodyPart;
import com.tacz.guns.entity.EntityKineticBullet;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * TACZ の EntityResult に命中部位を持たせたもの。頭なら headshot=true。
 */
public class PartEntityResult extends EntityKineticBullet.EntityResult {
    private final BodyPart part;

    public PartEntityResult(Entity entity, Vec3 hitVec, BodyPart part) {
        super(entity, hitVec, part == BodyPart.HEAD);
        this.part = part;
    }

    public BodyPart getPart() {
        return part;
    }
}

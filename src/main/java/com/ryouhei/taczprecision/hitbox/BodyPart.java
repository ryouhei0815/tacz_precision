package com.ryouhei.taczprecision.hitbox;

/**
 * プレイヤーの6部位。寸法はバニラ人型モデル（px）。
 * min は各パーツのピボットから見た箱の最小角、size は箱の大きさ。
 */
public enum BodyPart {
    HEAD(-4, -8, -4, 8, 8, 8),
    BODY(-4, 0, -2, 8, 12, 4),
    RIGHT_ARM(-3, -2, -2, 4, 12, 4),
    LEFT_ARM(-1, -2, -2, 4, 12, 4),
    RIGHT_LEG(-2, 0, -2, 4, 12, 4),
    LEFT_LEG(-2, 0, -2, 4, 12, 4);

    public final float minX, minY, minZ, sizeX, sizeY, sizeZ;

    BodyPart(float minX, float minY, float minZ, float sizeX, float sizeY, float sizeZ) {
        this.minX = minX;
        this.minY = minY;
        this.minZ = minZ;
        this.sizeX = sizeX;
        this.sizeY = sizeY;
        this.sizeZ = sizeZ;
    }

    public boolean isArm() {
        return this == RIGHT_ARM || this == LEFT_ARM;
    }

    public boolean isLeg() {
        return this == RIGHT_LEG || this == LEFT_LEG;
    }
}

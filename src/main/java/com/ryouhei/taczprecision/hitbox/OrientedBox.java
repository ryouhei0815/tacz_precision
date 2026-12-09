package com.ryouhei.taczprecision.hitbox;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 向き付きの箱（OBB）。中心・正規直交の3軸・各軸の半分の長さで表す。
 */
public final class OrientedBox {
    public final BodyPart part;
    public final double cx, cy, cz;
    /** axes[i] = i番目の軸の単位ベクトル {x, y, z} */
    public final double[][] axes;
    public final double[] half;

    public OrientedBox(BodyPart part, double cx, double cy, double cz, double[][] axes, double[] half) {
        this.part = part;
        this.cx = cx;
        this.cy = cy;
        this.cz = cz;
        this.axes = axes;
        this.half = half;
    }

    public Vec3 center() {
        return new Vec3(cx, cy, cz);
    }

    /**
     * 線分 a→b との交差判定（スラブ法）。
     *
     * @return 交差する場合は線分上の割合 t（0〜1、始点が箱の中なら0）、しない場合は -1
     */
    public double intersect(Vec3 a, Vec3 b) {
        return intersect(a, b, 0.0);
    }

    /**
     * 各辺を inflate だけ広げた箱との交差判定。太さ（半径 inflate）のある弾の判定に使う
     */
    public double intersect(Vec3 a, Vec3 b, double inflate) {
        double dx = b.x - a.x, dy = b.y - a.y, dz = b.z - a.z;
        double px = cx - a.x, py = cy - a.y, pz = cz - a.z;
        double tMin = 0.0;
        double tMax = 1.0;
        for (int i = 0; i < 3; i++) {
            double[] ax = axes[i];
            double e = ax[0] * px + ax[1] * py + ax[2] * pz;
            double f = ax[0] * dx + ax[1] * dy + ax[2] * dz;
            double h = half[i] + inflate;
            if (Math.abs(f) > 1.0E-12) {
                double t1 = (e + h) / f;
                double t2 = (e - h) / f;
                if (t1 > t2) {
                    double tmp = t1;
                    t1 = t2;
                    t2 = tmp;
                }
                if (t1 > tMin) tMin = t1;
                if (t2 < tMax) tMax = t2;
                if (tMin > tMax) return -1.0;
            } else if (-e - h > 0.0 || -e + h < 0.0) {
                // 軸に平行で、スラブの外側
                return -1.0;
            }
        }
        return tMin;
    }

    /** 各辺を amount だけ広げた箱 */
    public OrientedBox inflated(double amount) {
        if (amount == 0.0) return this;
        return new OrientedBox(part, cx, cy, cz, axes, new double[]{half[0] + amount, half[1] + amount, half[2] + amount});
    }

    /** 箱を囲む軸平行の箱（粗い判定やデバッグ用） */
    public AABB bounds() {
        double ex = 0, ey = 0, ez = 0;
        for (int i = 0; i < 3; i++) {
            ex += Math.abs(axes[i][0]) * half[i];
            ey += Math.abs(axes[i][1]) * half[i];
            ez += Math.abs(axes[i][2]) * half[i];
        }
        return new AABB(cx - ex, cy - ey, cz - ez, cx + ex, cy + ey, cz + ez);
    }
}

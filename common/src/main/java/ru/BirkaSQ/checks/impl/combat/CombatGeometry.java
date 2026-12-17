package ru.BirkaSQ.checks.impl.combat;

/** Shared result ordering for modern PvP. Legacy Reach keeps its old classifier. */
final class CombatGeometry {
    static final double EPSILON = 1.0e-5;

    enum Outcome { UNKNOWN, REACH, HITBOX, OPEN }

    static Outcome classify(double nearest, double firstIntersection, double reach, int rays) {
        if (rays == 0 || !Double.isFinite(nearest) || !Double.isFinite(reach) || reach <= 0
                || Double.isNaN(firstIntersection)) return Outcome.UNKNOWN;
        if (!isInReach(nearest, reach)) return Outcome.REACH;
        if (firstIntersection == Double.POSITIVE_INFINITY) return Outcome.HITBOX;
        return isInReach(firstIntersection, reach) ? Outcome.OPEN : Outcome.REACH;
    }

    static boolean isInReach(double distance, double reach) {
        return Double.isFinite(distance) && distance >= 0 && distance <= reach + EPSILON;
    }

    /** A perspective cone through a rectangular face is convex. Every corner must be strictly inside it. */
    static boolean covers(double[] eye, double[] targetMin, double[] targetMax, int axis,
                          double plane, double[] faceMin, double[] faceMax) {
        double eyeOffset = eye[axis] - plane;
        if (Math.abs(eyeOffset) <= EPSILON) return false;
        for (int corner = 0; corner < 8; corner++) {
            double targetAxis = (corner & 1 << axis) == 0 ? targetMin[axis] : targetMax[axis];
            if (eyeOffset * (targetAxis - plane) >= 0 || Math.abs(targetAxis - plane) <= EPSILON) return false;
            double fraction = (plane - eye[axis]) / (targetAxis - eye[axis]);
            for (int dim = 0; dim < 3; dim++) {
                if (dim == axis) continue;
                double target = (corner & 1 << dim) == 0 ? targetMin[dim] : targetMax[dim];
                double intercept = eye[dim] + (target - eye[dim]) * fraction;
                if (!(intercept > faceMin[dim] + EPSILON && intercept < faceMax[dim] - EPSILON)) return false;
            }
        }
        return true;
    }
}

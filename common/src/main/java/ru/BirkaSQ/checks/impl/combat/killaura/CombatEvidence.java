package ru.BirkaSQ.checks.impl.combat.killaura;

/** Converts reliable server geometry and rotation observations into evidence groups. */
public final class CombatEvidence {
    private CombatEvidence() {}

    public static boolean snapCandidate(boolean hit, double turn, double aimError) {
        return hit && turn >= 25 && aimError <= 8;
    }

    public static int groups(boolean hitboxMiss, boolean hit, double separation, boolean snap, double returnError) {
        int mask = hitboxMiss ? CombatWindow.HITBOX : 0;
        if (hit && separation >= 45) mask |= CombatWindow.SWITCH;
        if (snap && returnError <= 5) mask |= CombatWindow.AIM;
        return mask;
    }
}

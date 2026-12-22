package pl.grinch;

import java.util.List;
import static pl.grinch.Part.*;

/** Animacje. P[czesc] = {dx, dy, dz, rotX, rotY, rotZ, skala}. Rotacje w stopniach. */
public final class Anim {
    public static final List<String> NAMES = List.of("idle", "walk", "steal", "give", "open", "laugh", "dance", "wave");
    private static final double HIDE = 0.0001;

    private Anim() {}

    static double s(double x) { return Math.sin(x); }
    static double c01(double x) { return Math.max(0, Math.min(1, x)); }
    static double seg(double p, double a, double b) { return c01((p - a) / (b - a)); }
    static double lerp(double a, double b, double x) { x = c01(x); x = x * x * (3 - 2 * x); return a + (b - a) * x; }
    static void rot(float[][] P, Part p, double rx, double ry, double rz) {
        float[] a = P[p.ordinal()]; a[3] = (float) rx; a[4] = (float) ry; a[5] = (float) rz;
    }
    static void bob(float[][] P, double y) {
        for (Part p : new Part[]{BODY, HEAD, ARM_L, ARM_R, SACK}) P[p.ordinal()][1] += (float) y;
    }

    public static void apply(Figure g, float[][] P, double t) {
        switch (g.anim) {
            case "walk" -> walk(g, P, t);
            case "steal" -> steal(P, t);
            case "give" -> give(P, t);
            case "open" -> open(P, t);
            case "laugh" -> laugh(P, t);
            case "dance" -> dance(P, t);
            case "wave" -> wave(P, t);
            default -> idle(P, t);
        }
        // prezent zawsze podaza za prawa reka
        for (int i = 0; i < 6; i++) P[GIFT.ordinal()][i] = P[ARM_R.ordinal()][i];
        if (!g.anim.equals("steal") && !g.anim.equals("give") && !g.anim.equals("open")) P[GIFT.ordinal()][6] = (float) (g.gift ? 1 : HIDE);
        P[SACK.ordinal()][6] = (float) (g.sack ? 1 : HIDE);
    }

    private static void idle(float[][] P, double t) {
        double w = t * 2.2;
        bob(P, 0.012 * s(w));
        rot(P, HEAD, 3 * s(w * 0.5), 14 * s(t * 0.45), 3 * s(t * 0.8));
        rot(P, BODY, 0, 3 * s(t * 0.45), 0);
        rot(P, ARM_L, 5 * s(w), 0, -7 - 2 * s(w));
        rot(P, ARM_R, -5 * s(w), 0, 7 + 2 * s(w));
        rot(P, SACK, 0, 0, 2.5 * s(t * 1.3));
    }

    private static void walk(Figure g, float[][] P, double t) {
        double ph = t * 6.0;
        rot(P, LEG_L, 32 * s(ph), 0, 0);
        rot(P, LEG_R, -32 * s(ph), 0, 0);
        rot(P, BODY, 7, 6 * s(ph), 3 * s(ph));
        rot(P, HEAD, -5, -6 * s(ph), -3 * s(ph));
        rot(P, ARM_L, -26 * s(ph), 0, -6);
        rot(P, ARM_R, 26 * s(ph), 0, 6);
        rot(P, SACK, 0, 0, 5 * s(ph + 1));
        bob(P, Math.abs(Math.cos(ph)) * 0.025);
        if (g.gift) rot(P, ARM_R, -50 + 4 * s(ph), 0, 4);
    }

    private static void laugh(float[][] P, double t) {
        double sh = s(t * 26);
        bob(P, 0.02 * sh);
        rot(P, BODY, -12, 0, 2 * sh);
        rot(P, HEAD, -28 + 5 * sh, 0, 4 * s(t * 13));
        rot(P, ARM_L, -35, 0, 28);
        rot(P, ARM_R, -35, 0, -28);
        rot(P, LEG_L, 8 * s(t * 13), 0, 0);
        rot(P, LEG_R, -8 * s(t * 13), 0, 0);
        rot(P, SACK, 0, 0, 6 * sh);
    }

    private static void dance(float[][] P, double t) {
        double b = t * 6;
        bob(P, 0.04 * Math.abs(s(b)));
        rot(P, BODY, 0, 25 * s(b / 2), 8 * s(b));
        rot(P, HEAD, 0, 15 * s(b / 2), -12 * s(b));
        rot(P, ARM_L, -150 * (0.5 + 0.5 * s(b)), 0, -12);
        rot(P, ARM_R, -150 * (0.5 - 0.5 * s(b)), 0, 12);
        rot(P, LEG_L, 20 * s(b), 0, 0);
        rot(P, LEG_R, -20 * s(b), 0, 0);
        rot(P, SACK, 0, 20 * s(b / 2 + 1), 8 * s(b));
    }

    private static void wave(float[][] P, double t) {
        idle(P, t);
        rot(P, ARM_R, 0, 0, 150 + 14 * s(t * 9));
        rot(P, HEAD, 0, -10, 6 * s(t * 2));
    }

    /** Cykl 8 s: skrada sie -> zaciera rece -> lapie prezent -> chowa do worka. */
    private static void steal(float[][] P, double t) {
        double p = t % 8.0;
        double lean, armR, armL, hRy, hRx, hRz, gs, shake = 0, sack = 0;
        if (p < 2) {
            lean = 28; armR = -80; armL = -80; hRy = 35 * s(t * 2.2); hRx = -18; hRz = 0; gs = HIDE;
            shake = 9 * s(t * 18);
        } else if (p < 4) {
            double k = seg(p, 2, 3.2);
            lean = lerp(28, 42, k); armR = lerp(-80, -125, k); armL = -70; hRy = 0; hRx = lerp(-18, 10, k); hRz = 0;
            gs = lerp(HIDE, 1, seg(p, 3, 3.6));
        } else if (p < 6) {
            double k = seg(p, 4, 5);
            lean = lerp(42, 5, k); armR = lerp(-125, -55, k); armL = -20; hRy = 0; hRx = -15; hRz = 7 * s(t * 22); gs = 1;
        } else {
            double k = seg(p, 6, 7);
            lean = lerp(5, -8, k); armR = lerp(-55, 150, k); armL = -20; hRy = 0; hRx = -15; hRz = 7 * s(t * 22);
            gs = lerp(1, HIDE, seg(p, 6.5, 7.1));
            if (p > 7) sack = 6 * s(t * 25);
        }
        rot(P, BODY, lean, 0, 0);
        rot(P, HEAD, hRx - lean * 0.5, hRy, hRz);
        rot(P, ARM_L, armL, 0, 18 + shake);
        rot(P, ARM_R, armR, 0, -18 - shake);
        rot(P, LEG_L, 20 * s(t * 3.5), 0, 0);
        rot(P, LEG_R, -20 * s(t * 3.5), 0, 0);
        rot(P, SACK, 0, 0, sack);
        P[GIFT.ordinal()][6] = (float) gs;
    }

    /** Cykl 8 s (Mikolaj): siega do worka -> wyciaga prezent -> wreczanie z "ho ho ho" -> schowanie. */
    private static void give(float[][] P, double t) {
        double p = t % 8.0, rx, gs, lean, hRx = 0, hRy = 0, hRz = 0, bounce = 0;
        if (p < 2) {
            double k = seg(p, 0, 1.2); rx = lerp(0, 150, k); gs = HIDE; lean = lerp(0, -6, k); hRy = lerp(0, -18, k);
        } else if (p < 4) {
            double k = seg(p, 2, 3.4); rx = lerp(150, -85, k); gs = lerp(HIDE, 1, seg(p, 2.2, 2.9)); lean = lerp(-6, 4, k); hRy = lerp(-18, 0, k);
        } else if (p < 6) {
            rx = -85 + 5 * s(t * 9); gs = 1; lean = 4; hRx = -12; bounce = 0.02 * s(t * 20); hRz = 3 * s(t * 20);
        } else {
            double k = seg(p, 6, 7.2); rx = lerp(-85, 0, k); gs = lerp(1, HIDE, seg(p, 6, 6.6)); lean = lerp(4, 0, k);
        }
        bob(P, bounce);
        rot(P, BODY, lean, 0, 0);
        rot(P, HEAD, hRx - lean * 0.4, hRy, hRz);
        rot(P, ARM_R, rx, 0, 6);
        rot(P, ARM_L, -25, 0, 20);
        rot(P, SACK, 0, 0, 2 * s(t * 1.3));
        P[GIFT.ordinal()][6] = (float) gs;
    }

    /** Mikolaj otwiera skrzynke (t od startu animacji): siega -> chwyta pokrywe -> unosi -> pokrywa wyskakuje -> radosc. */
    private static void open(float[][] P, double t) {
        double arms, lean, hRx;
        if (t < 0.7) {
            double k = seg(t, 0, 0.7); arms = lerp(0, -72, k); lean = lerp(0, 18, k); hRx = lerp(0, -10, k);
        } else if (t < 1.4) {
            double k = seg(t, 0.7, 1.4); arms = lerp(-72, -100, k) + 2 * s(t * 40); lean = lerp(18, 10, k); hRx = -14;
        } else if (t < 1.9) {
            double k = seg(t, 1.4, 1.9); arms = lerp(-100, -165, k); lean = lerp(10, -12, k); hRx = lerp(-14, -25, k);
        } else {
            arms = -165 + 8 * s(t * 14); lean = -12; hRx = -25;
            bob(P, 0.04 * Math.abs(s(t * 12)));
        }
        rot(P, BODY, lean, 0, 0);
        rot(P, HEAD, hRx - lean * 0.5, 0, 0);
        rot(P, ARM_L, arms, 0, -6);
        rot(P, ARM_R, arms, 0, 6);
        rot(P, LEG_L, t < 0.7 ? -8 * seg(t, 0, 0.7) : -8, 0, 0);
        rot(P, LEG_R, t < 0.7 ? 6 * seg(t, 0, 0.7) : 6, 0, 0);
        rot(P, SACK, 0, 0, 2 * s(t * 1.3));
        P[GIFT.ordinal()][6] = (float) HIDE;
    }
}

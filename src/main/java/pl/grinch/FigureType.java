package pl.grinch;

import org.bukkit.NamespacedKey;

/** Rodzaje figur. halfX/halfZ = polowa obrysu (w blokach, skala 1) uzywana do odpychania i hitboxa. */
public enum FigureType {
    GRINCH("grinch", "grinch", "", 2.56, 0.45, 0.45, true),
    SANTA("santa", "event", "santa_", 2.56, 0.50, 0.50, true),
    STALL("stragan", "event", "stragan", 1.61, 1.06, 0.50, false),
    TABLE("stol", "event", "prezentownik", 0.93, 1.04, 1.04, false),
    CRATE("skrzynka", "event", "crate_", 2.2, 1.0, 1.0, false),
    SLEIGH("sleigh", "event", "sleigh", 1.5, 0.8, 1.6, false),
    REINDEER("reindeer", "event", "reindeer", 1.4, 0.4, 0.8, false);

    public final String cmdName, ns, prefix;
    public final double baseHeight, halfX, halfZ;
    public final boolean rig;

    FigureType(String cmdName, String ns, String prefix, double baseHeight, double halfX, double halfZ, boolean rig) {
        this.cmdName = cmdName; this.ns = ns; this.prefix = prefix;
        this.baseHeight = baseHeight; this.halfX = halfX; this.halfZ = halfZ; this.rig = rig;
    }

    public NamespacedKey key(Part p) {
        return new NamespacedKey(ns, (rig || this == CRATE) ? prefix + p.model : prefix);
    }

    /** Czy gracz moze takiego uzyc w /grinch spawn (sanie i renifery sa tylko dla animacji). */
    public boolean spawnable() { return this != SLEIGH && this != REINDEER; }

    public static FigureType byName(String s) {
        for (FigureType t : values()) {
            if (t.cmdName.equalsIgnoreCase(s) || t.name().equalsIgnoreCase(s)) return t;
        }
        return switch (s.toLowerCase()) {
            case "mikolaj", "santa_claus" -> SANTA;
            case "stall" -> STALL;
            case "table", "prezentownik" -> TABLE;
            case "crate" -> CRATE;
            default -> null;
        };
    }
}

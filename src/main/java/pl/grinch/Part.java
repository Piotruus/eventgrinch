package pl.grinch;

/** Czesci modelu. jx/jy/jz = pozycja przegubu (w blokach, od stop Grincha). */
public enum Part {
    LEG_L("leg", -0.17f, 0.875f, 0f),
    LEG_R("leg", 0.17f, 0.875f, 0f),
    BODY("body", 0f, 1.25f, 0f),
    SACK("sack", 0f, 1.30f, -0.41f),
    ARM_L("arm", -0.40f, 1.5f, 0f),
    ARM_R("arm", 0.40f, 1.5f, 0f),
    GIFT("gift", 0.40f, 1.5f, 0f),
    HEAD("head", 0f, 1.625f, 0f),
    MAIN("main", 0f, 0f, 0f),
    CBASE("base", 0f, 0f, 0f),
    CLID("lid", 0f, 0f, 0f);

    public final String model;
    public final float jx, jy, jz;

    Part(String model, float jx, float jy, float jz) {
        this.model = model; this.jx = jx; this.jy = jy; this.jz = jz;
    }
}

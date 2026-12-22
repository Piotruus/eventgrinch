package pl.grinch;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.*;

/** Jedna figura na swiecie: Grinch, Mikolaj, stragan albo stol na prezenty. */
public class Figure {
    private static final Part[] RIG = {Part.LEG_L, Part.LEG_R, Part.BODY, Part.SACK, Part.ARM_L, Part.ARM_R, Part.GIFT, Part.HEAD};
    public static final int MAX_SLOTS = 13;
    private static final double TABLE_GIFT_Y = 1.175;

    private final GrinchPlugin plugin;
    public final int id;
    public final FigureType type;
    public Location base;
    public double yaw, scale = 1, lift, speed = 1, spin, pitch, roll;
    public String anim;
    public boolean gift = true, sack = true, track = false, push = true;
    public double pushRange = 0.5;
    public long cooldownMs = 1000;
    public final List<String> commands = new ArrayList<>();
    public final Map<Integer, String> gifts = new TreeMap<>();
    public boolean dirtyPos = true;
    public boolean temp = false;
    public String crateTable = "default";
    public double lidAngle, shakeAmp, hopY, popScale = 1;
    public boolean crateIdle = true;

    private double time;
    private final Map<Part, ItemDisplay> displays = new EnumMap<>(Part.class);
    private final Map<Integer, ItemDisplay> giftDisplays = new HashMap<>();
    private final Map<UUID, Long> lastClick = new HashMap<>();
    private Interaction interaction;
    private String lastStatic = "", lastGiftKey = "", lastIntKey = "";

    public Figure(GrinchPlugin plugin, int id, FigureType type, Location base) {
        this.plugin = plugin; this.id = id; this.type = type; this.base = base;
        this.anim = type.rig ? "idle" : "none";
    }

    private Location displayLoc() { return base.clone().add(0, lift, 0); }

    private ItemDisplay spawnDisplay(NamespacedKey key, float viewRange) {
        return base.getWorld().spawn(displayLoc(), ItemDisplay.class, e -> {
            ItemStack it = new ItemStack(Material.PAPER);
            ItemMeta m = it.getItemMeta();
            m.setItemModel(key);
            it.setItemMeta(m);
            e.setItemStack(it);
            e.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            e.setPersistent(false);
            e.setViewRange(viewRange);
            e.setInterpolationDuration(2);
            e.setTeleportDuration(2);
        });
    }

    public void ensure() {
        World w = base.getWorld();
        if (w == null || !w.isChunkLoaded(base.getBlockX() >> 4, base.getBlockZ() >> 4)) return;
        if (type.rig) {
            for (Part p : RIG) {
                ItemDisplay d = displays.get(p);
                if (d == null || !d.isValid()) displays.put(p, spawnDisplay(type.key(p), 2f));
            }
        } else if (type == FigureType.CRATE) {
            for (Part p : new Part[]{Part.CBASE, Part.CLID}) {
                ItemDisplay d = displays.get(p);
                if (d == null || !d.isValid()) displays.put(p, spawnDisplay(type.key(p), 3f));
            }
        } else {
            ItemDisplay d = displays.get(Part.MAIN);
            if (d == null || !d.isValid()) { displays.put(Part.MAIN, spawnDisplay(type.key(Part.MAIN), 3f)); lastStatic = ""; }
        }
        for (Map.Entry<Integer, String> en : gifts.entrySet()) {
            ItemDisplay d = giftDisplays.get(en.getKey());
            if (d == null || !d.isValid()) {
                giftDisplays.put(en.getKey(), spawnDisplay(new NamespacedKey("event", "gift_" + en.getValue()), 2f));
                lastGiftKey = "";
            }
        }
        if (!temp && (interaction == null || !interaction.isValid())) {
            if (interaction != null) plugin.interactionOwner.remove(interaction.getUniqueId());
            interaction = base.getWorld().spawn(displayLoc(), Interaction.class, e -> {
                e.setInteractionWidth(1f);
                e.setInteractionHeight(1f);
                e.setResponsive(true);
                e.setPersistent(false);
            });
            plugin.interactionOwner.put(interaction.getUniqueId(), this);
            lastIntKey = "";
        }
    }

    public void removeEntities() {
        for (ItemDisplay d : displays.values()) if (d != null) d.remove();
        for (ItemDisplay d : giftDisplays.values()) if (d != null) d.remove();
        displays.clear(); giftDisplays.clear();
        if (interaction != null) { plugin.interactionOwner.remove(interaction.getUniqueId()); interaction.remove(); interaction = null; }
    }

    // ---------- prezenty (stol) ----------
    public int freeSlot() {
        for (int i = 0; i < MAX_SLOTS; i++) if (!gifts.containsKey(i)) return i;
        return -1;
    }

    public void setGift(int slot, String color) {
        ItemDisplay old = giftDisplays.remove(slot);
        if (old != null) old.remove();
        gifts.put(slot, color);
        lastGiftKey = "";
    }

    public void removeGift(int slot) {
        gifts.remove(slot);
        ItemDisplay old = giftDisplays.remove(slot);
        if (old != null) old.remove();
        lastGiftKey = "";
    }

    public void clearGifts() { for (Integer s : new ArrayList<>(gifts.keySet())) removeGift(s); }

    private static Vector3f slotPos(int slot) {
        if (slot < 9) return new Vector3f((slot % 3 - 1) * 0.62f, (float) TABLE_GIFT_Y, (slot / 3 - 1) * 0.62f);
        int j = slot - 9;
        return new Vector3f(j % 2 == 0 ? -0.31f : 0.31f, (float) TABLE_GIFT_Y + 0.5f, j / 2 == 0 ? -0.31f : 0.31f);
    }

    // ---------- klikniecia ----------
    public void click(Player p) {
        long now = System.currentTimeMillis();
        Long last = lastClick.get(p.getUniqueId());
        if (last != null && now - last < cooldownMs) return;
        lastClick.put(p.getUniqueId(), now);
        for (String c : commands) {
            int i = c.indexOf(':');
            if (i < 0) continue;
            String mode = c.substring(0, i), cmd = c.substring(i + 1).replace("%player%", p.getName());
            if (mode.equals("console")) Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
            else p.performCommand(cmd);
        }
    }

    // ---------- odpychanie ----------
    private double[] local(Location p) {
        double dx = p.getX() - base.getX(), dz = p.getZ() - base.getZ();
        double a = Math.toRadians(-yaw + plugin.modelYawOffset), c = Math.cos(a), s = Math.sin(a);
        return new double[]{dx * c - dz * s, dx * s + dz * c, c, s};
    }

    /** Odleglosc w poziomie od obrysu figury (0 = w srodku). MAX_VALUE gdy gracz jest na innej wysokosci/swiecie. */
    public double footprintDistance(Location p) {
        if (base.getWorld() == null || !base.getWorld().equals(p.getWorld())) return Double.MAX_VALUE;
        double bottom = base.getY() + lift, top = bottom + type.baseHeight * scale;
        if (p.getY() >= top || p.getY() + 1.8 <= bottom) return Double.MAX_VALUE;
        double[] l = local(p);
        double qx = Math.max(Math.abs(l[0]) - type.halfX * scale, 0), qz = Math.max(Math.abs(l[1]) - type.halfZ * scale, 0);
        return Math.hypot(qx, qz);
    }

    /** Jednostkowy wektor "od figury" w swiecie. */
    public Vector outward(Location p) {
        double[] l = local(p);
        double hx = type.halfX * scale, hz = type.halfZ * scale;
        double qx = Math.max(Math.abs(l[0]) - hx, 0), qz = Math.max(Math.abs(l[1]) - hz, 0);
        double ox, oz;
        if (qx == 0 && qz == 0) {
            if (hx - Math.abs(l[0]) < hz - Math.abs(l[1])) { ox = l[0] >= 0 ? 1 : -1; oz = 0; }
            else { ox = 0; oz = l[1] >= 0 ? 1 : -1; }
        } else {
            ox = (l[0] >= 0 ? 1 : -1) * qx; oz = (l[1] >= 0 ? 1 : -1) * qz;
            double len = Math.hypot(ox, oz); ox /= len; oz /= len;
        }
        double wx = ox * l[2] + oz * l[3], wz = -ox * l[3] + oz * l[2];
        return new Vector(wx, 0, wz);
    }

    // ---------- tick (co 2 ticki) ----------
    private static Quaternionf quat(float[] a) {
        return new Quaternionf().rotateZYX((float) Math.toRadians(a[5]), (float) Math.toRadians(a[4]), (float) Math.toRadians(a[3]));
    }

    private String poseKey() { return yaw + "," + pitch + "," + roll + "," + scale + "," + plugin.modelYawOffset; }

    public void tick() {
        ensure();
        double dt = 0.1 * speed;
        time += dt;
        if (spin != 0) yaw += spin * 0.1;
        yaw = ((yaw % 360) + 360) % 360;

        if (track && base.getWorld() != null) {
            Player best = null; double bd = 24 * 24;
            for (Player pl : base.getWorld().getPlayers()) {
                double d = pl.getLocation().distanceSquared(base);
                if (d < bd) { bd = d; best = pl; }
            }
            if (best != null) {
                double dx = best.getX() - base.getX(), dz = best.getZ() - base.getZ();
                double target = Math.toDegrees(Math.atan2(-dx, dz));
                double diff = ((target - yaw + 540) % 360) - 180;
                yaw += Math.max(-14, Math.min(14, diff));
            }
        }

        if (type.rig && anim.equals("walk")) {
            double d = 0.8 * scale * dt, r = Math.toRadians(yaw);
            double fx = -Math.sin(r), fz = Math.cos(r);
            Location ahead = base.clone().add(fx * (0.5 * scale + d), 0.3, fz * (0.5 * scale + d));
            if (ahead.getBlock().getType().isSolid()) yaw += 15;
            else { base = base.clone().add(fx * d, 0, fz * d); dirtyPos = true; }
        }

        Quaternionf rig = new Quaternionf()
                .rotateY((float) Math.toRadians(-yaw + plugin.modelYawOffset))
                .rotateX((float) Math.toRadians(pitch))
                .rotateZ((float) Math.toRadians(roll));
        Location dl = displayLoc();

        if (type == FigureType.CRATE) crateTick(rig, dl);
        else if (type.rig) rigTick(rig, dl);
        else staticTick(rig, dl);
        giftTick(rig, dl);
        interactionTick(dl);
        dirtyPos = false;
    }

    private void rigTick(Quaternionf rig, Location dl) {
        float[][] P = new float[Part.values().length][7];
        for (float[] a : P) a[6] = 1f;
        Anim.apply(this, P, time);

        Quaternionf bq = quat(P[Part.BODY.ordinal()]);
        Vector3f hip = new Vector3f(0, 0.875f, 0);
        for (Part p : RIG) {
            ItemDisplay d = displays.get(p);
            if (d == null || !d.isValid()) continue;
            float[] a = P[p.ordinal()];
            Vector3f pos = new Vector3f(p.jx + a[0], p.jy + a[1], p.jz + a[2]);
            Quaternionf q;
            if (p == Part.LEG_L || p == Part.LEG_R) {
                q = quat(a);
            } else {
                pos.sub(hip); bq.transform(pos); pos.add(hip);
                q = (p == Part.BODY) ? new Quaternionf(bq) : new Quaternionf(bq).mul(quat(a));
            }
            pos.mul((float) scale);
            rig.transform(pos);
            Quaternionf left = new Quaternionf(rig).mul(q);
            float sc = (float) scale * Math.max(a[6], 0.0001f);
            if (dirtyPos) d.teleport(dl);
            d.setTransformation(new Transformation(pos, left, new Vector3f(sc, sc, sc), new Quaternionf()));
            d.setInterpolationDelay(0);
            d.setInterpolationDuration(2);
        }
    }

    private void staticTick(Quaternionf rig, Location dl) {
        ItemDisplay d = displays.get(Part.MAIN);
        if (d == null || !d.isValid()) return;
        String key = poseKey();
        if (dirtyPos) d.teleport(dl);
        if (key.equals(lastStatic)) return;
        lastStatic = key;
        Vector3f pos = new Vector3f(0, 0.5f, 0).mul((float) scale);
        rig.transform(pos);
        float sc = (float) scale;
        d.setTransformation(new Transformation(pos, new Quaternionf(rig), new Vector3f(sc, sc, sc), new Quaternionf()));
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(2);
    }

    public void playAnim(String a) { anim = a; time = 0; }

    /** Skrzynka 2x2: podstawa + pokrywa na zawiasie (z tylu), drzenie, podskok, otwarcie. */
    private void crateTick(Quaternionf rig, Location dl) {
        ItemDisplay b = displays.get(Part.CBASE), l = displays.get(Part.CLID);
        if (b == null || !b.isValid() || l == null || !l.isValid()) return;
        double hop = hopY, lid = lidAngle;
        if (crateIdle) { hop += 0.03 * Math.sin(time * 2.0); lid += 2.0 * Math.max(0, Math.sin(time * 0.9)); }
        float sx = (float) (shakeAmp * Math.sin(time * 53)), sz = (float) (shakeAmp * Math.cos(time * 41));
        Quaternionf shake = new Quaternionf().rotateZ((float) Math.toRadians(shakeAmp * 90 * Math.sin(time * 47)));
        float sc = (float) (scale * Math.max(popScale, 0.0001));

        Vector3f pb = new Vector3f(sx, 0.6875f + (float) hop, sz).mul(sc);
        rig.transform(pb);
        Quaternionf qb = new Quaternionf(rig).mul(shake);

        Quaternionf open = new Quaternionf().rotateX((float) Math.toRadians(-lid));
        Vector3f rel = new Vector3f(0, 0.1875f, 0.9375f);
        open.transform(rel);
        Vector3f pl2 = new Vector3f(0, 1.25f, -0.9375f).add(rel).add(sx, (float) hop, sz).mul(sc);
        rig.transform(pl2);
        Quaternionf ql = new Quaternionf(rig).mul(shake).mul(open);

        if (dirtyPos) { b.teleport(dl); l.teleport(dl); }
        b.setTransformation(new Transformation(pb, qb, new Vector3f(sc, sc, sc), new Quaternionf()));
        l.setTransformation(new Transformation(pl2, ql, new Vector3f(sc, sc, sc), new Quaternionf()));
        for (ItemDisplay d : new ItemDisplay[]{b, l}) { d.setInterpolationDelay(0); d.setInterpolationDuration(2); }
    }

    private void giftTick(Quaternionf rig, Location dl) {
        if (gifts.isEmpty()) return;
        String key = poseKey() + "|" + gifts.toString();
        for (ItemDisplay d : giftDisplays.values()) if (dirtyPos && d != null && d.isValid()) d.teleport(dl);
        if (key.equals(lastGiftKey)) return;
        lastGiftKey = key;
        for (Map.Entry<Integer, ItemDisplay> en : giftDisplays.entrySet()) {
            ItemDisplay d = en.getValue();
            if (d == null || !d.isValid()) continue;
            int slot = en.getKey();
            Vector3f pos = slotPos(slot).mul((float) scale);
            rig.transform(pos);
            Quaternionf left = new Quaternionf(rig).rotateY(slot * 0.55f);
            float sc = (float) scale;
            d.setTransformation(new Transformation(pos, left, new Vector3f(sc, sc, sc), new Quaternionf()));
            d.setInterpolationDelay(0);
            d.setInterpolationDuration(2);
        }
    }

    private void interactionTick(Location dl) {
        if (interaction == null || !interaction.isValid()) return;
        float w = (float) (2 * Math.max(type.halfX, type.halfZ) * scale);
        float h = (float) ((type.baseHeight + (gifts.isEmpty() ? 0 : 0.8)) * scale);
        String key = w + "," + h;
        if (dirtyPos) interaction.teleport(dl);
        if (key.equals(lastIntKey)) return;
        lastIntKey = key;
        interaction.setInteractionWidth(w);
        interaction.setInteractionHeight(h);
    }
}

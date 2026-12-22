package pl.grinch;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Firework;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.*;

/**
 * Animacja otwarcia skrzynki. Trzy scenariusze:
 *  santa    - skrzynka spada i sie trzesie, Mikolaj przylatuje na saniach z reniferami, zeskakuje, otwiera, rozdaje prezent i odlatuje
 *  carousel - skrzynka sie otwiera, nad nia kreci sie karuzela nagrod, zwalnia i zatrzymuje na wygranej
 *  storm    - zamiec sniezna i burza, piorun uderza w skrzynke, ta wybucha, z nieba spadaja prezenty
 * Wywolywana co 2 ticki (0.1 s) z glownej petli pluginu.
 */
public class CrateShow {
    public static final List<String> ANIMS = List.of("santa", "carousel", "storm");
    private static final Random RND = new Random();
    private static final String[] GIFT_COLORS = {"red", "green", "blue", "gold", "purple"};

    private static class Piece {
        ItemDisplay d; Vector p, v; double ang, spin, life = 4, ground; float sc; int bounces; boolean star, noBounce;
    }

    private final GrinchPlugin pl;
    public final UUID playerId;
    private final String playerName;
    private final Location loc;
    private final Loot.Table table;
    private final String anim;
    private final Figure preview;
    private final boolean test;
    private final Figure crate;
    private final double yaw;
    private final List<Figure> actors = new ArrayList<>();
    private final List<Entity> fx = new ArrayList<>();
    private final List<Loot.Entry> rewards = new ArrayList<>();
    private final List<Piece> pieces = new ArrayList<>();
    public boolean finished;
    private int step;
    private boolean given;
    private double openAngle = 118;

    // reveal
    private final List<ItemDisplay> floaters = new ArrayList<>();
    private final List<TextDisplay> labels = new ArrayList<>();
    private double revealT0 = -1;

    // santa
    private Figure sleigh, deer1, deer2, santa;
    private Vector start, hover, away, landSpot;
    private double heading;
    private TextDisplay speech;
    private double speechEnd;

    // carousel
    private final List<ItemDisplay> ring = new ArrayList<>();
    private int ringN = 8, winner;
    private double spinTotal;
    private int lastPass;

    public CrateShow(GrinchPlugin pl, Location loc, Player p, Loot.Table table, String anim, Figure preview, boolean test) {
        this.pl = pl;
        this.loc = loc.clone();
        this.playerId = p != null ? p.getUniqueId() : null;
        this.playerName = p != null ? p.getName() : "";
        this.table = table;
        this.anim = anim;
        this.preview = preview;
        this.test = test;
        this.yaw = preview != null ? preview.yaw : loc.getYaw();
        this.loc.setYaw(0);
        for (int i = 0; i < Math.max(1, table.rolls); i++) rewards.add(table.pick(RND));
        crate = pl.spawnTemp(FigureType.CRATE, this.loc);
        crate.yaw = yaw; crate.crateIdle = false; crate.hopY = 9; crate.anim = "none";
        if (preview != null) { crate.scale = preview.scale; preview.popScale = 0; preview.crateIdle = false; }
        if (anim.equals("santa")) setupSanta();
        if (p != null) p.sendMessage("§6Skrzynka spada z nieba... §7(animacja: " + anim + (test ? ", test bez nagrody" : "") + ")");
    }

    // ---------- narzedzia ----------
    private World w() { return loc.getWorld(); }
    private static double seg(double t, double a, double b) { return Math.max(0, Math.min(1, (t - a) / (b - a))); }
    private static double ease(double x) { x = Math.max(0, Math.min(1, x)); return x * x * (3 - 2 * x); }
    private Vector front() { return new Vector(-Math.sin(Math.toRadians(yaw)), 0, Math.cos(Math.toRadians(yaw))); }
    private Location at(Vector v) { return new Location(w(), v.getX(), v.getY(), v.getZ()); }
    private Location center(double up) { return loc.clone().add(0, up * crate.scale, 0); }
    private static Vector lerp(Vector a, Vector b, double e) { return a.clone().add(b.clone().subtract(a).multiply(e)); }
    private static double lerpAngle(double a, double b, double u) { return a + (((b - a + 540) % 360) - 180) * u; }
    private Player player() { return playerId == null ? null : Bukkit.getPlayer(playerId); }
    private void snd(Location l, Sound s, float v, float pitch) { w().playSound(l, s, v, pitch); }
    private void part(Particle pt, Location l, int n, double dx, double dy, double dz, double sp) { w().spawnParticle(pt, l, n, dx, dy, dz, sp); }

    private void firework(Location l) {
        Firework fw = w().spawn(l, Firework.class);
        FireworkMeta m = fw.getFireworkMeta();
        m.addEffect(FireworkEffect.builder().with(FireworkEffect.Type.BALL_LARGE).withColor(Color.RED, Color.WHITE, Color.LIME)
                .withFade(Color.YELLOW).trail(true).flicker(true).build());
        fw.setFireworkMeta(m);
        fw.detonate();
    }

    private void setT(ItemDisplay d, float s, double yawDeg, double tilt) {
        d.setTransformation(new Transformation(new Vector3f(),
                new Quaternionf().rotateY((float) Math.toRadians(yawDeg)).rotateX((float) Math.toRadians(tilt)),
                new Vector3f(s, s, s), new Quaternionf()));
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(2);
    }

    private ItemDisplay modelDisplay(String model, Location l, float scale) {
        ItemDisplay d = w().spawn(l, ItemDisplay.class, e -> {
            ItemStack it = new ItemStack(Material.PAPER);
            ItemMeta m = it.getItemMeta();
            m.setItemModel(new NamespacedKey("event", model));
            it.setItemMeta(m);
            e.setItemStack(it);
            e.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            e.setPersistent(false); e.setTeleportDuration(2); e.setInterpolationDuration(2); e.setViewRange(2f);
        });
        setT(d, scale, 0, 0);
        fx.add(d);
        return d;
    }

    private ItemDisplay itemDisplay(ItemStack stack, Location l, float scale) {
        ItemDisplay d = w().spawn(l, ItemDisplay.class, e -> {
            e.setItemStack(stack);
            e.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.GROUND);
            e.setPersistent(false); e.setTeleportDuration(2); e.setInterpolationDuration(2); e.setViewRange(2f);
        });
        setT(d, scale, 0, 0);
        fx.add(d);
        return d;
    }

    private TextDisplay text(Location l, String legacy, float scale) {
        TextDisplay td = w().spawn(l, TextDisplay.class, e -> {
            e.text(GrinchPlugin.legacy(legacy));
            e.setBillboard(Display.Billboard.CENTER);
            e.setPersistent(false); e.setTeleportDuration(2); e.setViewRange(1.5f);
            e.setBackgroundColor(Color.fromARGB(110, 0, 0, 0));
            e.setShadowed(true);
            e.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(scale, scale, scale), new Quaternionf()));
        });
        fx.add(td);
        return td;
    }

    private void place(Figure f, Vector pos, double yawDeg, double pitchDeg) {
        f.base = at(pos); f.yaw = yawDeg; f.pitch = pitchDeg; f.dirtyPos = true;
    }

    private Figure spawnActor(FigureType t, Vector pos) {
        Figure f = pl.spawnTemp(t, at(pos));
        actors.add(f);
        return f;
    }

    private void bell() {
        snd(center(1.5), Sound.BLOCK_NOTE_BLOCK_BELL, 0.8f, 0.8f + RND.nextFloat());
        part(Particle.SNOWFLAKE, center(2.4), 6, 0.6, 0.3, 0.6, 0.01);
    }

    private void speak(String s, double t, double dur) {
        if (speech != null) speech.remove();
        speech = text(santa.base.clone().add(0, 2.5, 0), "§6§l" + s, 1.6f);
        speechEnd = t + dur;
    }

    private void updateSpeech(double t) {
        if (speech == null) return;
        if (t > speechEnd) { speech.remove(); speech = null; return; }
        if (santa != null) speech.teleport(santa.base.clone().add(0, 2.5, 0));
    }

    // ---------- nagrody ----------
    private void giveRewards() {
        if (given) return;
        given = true;
        Player p = player();
        StringBuilder sb = new StringBuilder();
        for (Loot.Entry e : rewards) {
            sb.append(sb.length() > 0 ? "§7, §f" : "§f").append(e.displayLabel());
            if (test) continue;
            if (e.type.equals("item") && e.item != null) {
                if (p != null) {
                    for (ItemStack left : p.getInventory().addItem(e.item.clone()).values())
                        w().dropItemNaturally(center(1), left);
                } else w().dropItemNaturally(center(1), e.item.clone());
            } else {
                String cmd = e.command.replace("%player%", playerName);
                if (e.mode.equals("player")) { if (p != null) p.performCommand(cmd); }
                else Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
            }
        }
        if (p != null) {
            p.sendMessage("§aTwoja nagroda: " + sb);
            String more = rewards.size() > 1 ? " §7(+" + (rewards.size() - 1) + ")" : "";
            String top = anim.equals("santa") ? "§6§lHo ho ho!" : anim.equals("carousel") ? "§d§lWygrana!" : "§b§lBurza prezentów!";
            p.sendTitle(top, "§f" + rewards.get(0).displayLabel() + more, 10, 60, 20);
            snd(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
        }
    }

    private void startReveal(double t) {
        revealT0 = t;
        for (Loot.Entry e : rewards) {
            floaters.add(itemDisplay(e.icon(), center(1.4), 0.1f));
            labels.add(text(center(1.4), "§6§l" + e.displayLabel(), 0.9f));
        }
        snd(center(1.5), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
        firework(center(3));
    }

    private void updateReveal(double t) {
        if (revealT0 < 0) return;
        double u = ease((t - revealT0) / 1.2);
        int n = floaters.size();
        Vector right = new Vector(Math.cos(Math.toRadians(yaw)), 0, Math.sin(Math.toRadians(yaw)));
        for (int i = 0; i < n; i++) {
            double off = (i - (n - 1) / 2.0) * 1.3 * crate.scale;
            Location l = loc.clone().add(right.clone().multiply(off)).add(0, (1.4 + u * 1.7 + 0.08 * Math.sin(t * 3 + i)) * crate.scale, 0);
            floaters.get(i).teleport(l);
            setT(floaters.get(i), (float) (0.4 + u * 1.4), t * 120 + i * 40, 0);
            labels.get(i).teleport(l.clone().add(0, 0.95, 0));
            if (step % 3 == 0) part(Particle.END_ROD, l, 1, 0.2, 0.2, 0.2, 0.01);
        }
    }

    private void endReveal() {
        for (ItemDisplay d : floaters) { part(Particle.POOF, d.getLocation(), 8, 0.2, 0.2, 0.2, 0.02); d.remove(); }
        for (TextDisplay d : labels) d.remove();
        floaters.clear(); labels.clear(); revealT0 = -1;
    }

    // ---------- elementy wspolne ----------
    private void drop(double t) {
        if (t <= 1.7) {
            double u = t / 0.8;
            crate.hopY = u < 1 ? 9 * (1 - u * u) : 0.5 * Math.exp(-5 * (t - 0.8)) * Math.abs(Math.sin(12 * (t - 0.8)));
        }
        if (step == 8) {
            snd(center(0), Sound.BLOCK_ANVIL_LAND, 0.6f, 1.5f);
            for (int i = 0; i < 16; i++) {
                double a = i * Math.PI / 8;
                part(Particle.CLOUD, loc.clone().add(Math.cos(a) * 1.6, 0.2, Math.sin(a) * 1.6), 1, 0.05, 0.05, 0.05, 0.02);
            }
            part(Particle.SNOWFLAKE, center(0.5), 30, 1.2, 0.4, 1.2, 0.05);
        }
    }

    private void burst(int gifts, int stars) {
        snd(center(1.5), Sound.ENTITY_FIREWORK_ROCKET_BLAST, 1f, 1f);
        snd(center(1.5), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.2f);
        part(Particle.TOTEM_OF_UNDYING, center(1.6), 40, 0.6, 0.6, 0.6, 0.4);
        part(Particle.END_ROD, center(1.6), 40, 0.5, 0.8, 0.5, 0.2);
        part(Particle.FIREWORK, center(1.6), 30, 0.5, 0.5, 0.5, 0.15);
        for (int i = 0; i < gifts + stars; i++) {
            boolean star = i >= gifts;
            Piece pc = new Piece();
            pc.star = star;
            pc.sc = star ? 0.5f : 0.55f;
            pc.d = modelDisplay(star ? "crate_star" : "gift_" + GIFT_COLORS[RND.nextInt(GIFT_COLORS.length)], center(1.6), pc.sc);
            pc.p = center(1.6).toVector();
            double a = RND.nextDouble() * Math.PI * 2, sp = 2 + RND.nextDouble() * 3;
            pc.v = new Vector(Math.cos(a) * sp, 6 + RND.nextDouble() * 4, Math.sin(a) * sp);
            pc.spin = RND.nextDouble() * 400 - 200;
            pc.ground = loc.getY() + 0.25;
            if (star) pc.life = 1.3;
            pieces.add(pc);
        }
    }

    private void updatePieces(double dt) {
        Iterator<Piece> it = pieces.iterator();
        while (it.hasNext()) {
            Piece pc = it.next();
            pc.life -= dt;
            pc.v.setY(pc.v.getY() - 22 * dt);
            pc.p.add(pc.v.clone().multiply(dt));
            pc.ang += pc.spin * dt;
            boolean land = pc.p.getY() <= pc.ground && pc.v.getY() < 0;
            if (land && !pc.star && !pc.noBounce && pc.bounces < 1) {
                pc.p.setY(pc.ground); pc.v.setY(-pc.v.getY() * 0.35); pc.v.setX(pc.v.getX() * 0.5); pc.v.setZ(pc.v.getZ() * 0.5); pc.bounces++;
                part(Particle.POOF, at(pc.p), 4, 0.1, 0.05, 0.1, 0.01);
                land = false;
            }
            if (land || pc.life <= 0) {
                part(Particle.POOF, at(pc.p), 6, 0.15, 0.1, 0.15, 0.02);
                if (!pc.star) part(Particle.END_ROD, at(pc.p), 3, 0.2, 0.2, 0.2, 0.02);
                pc.d.remove(); it.remove();
                continue;
            }
            pc.d.teleport(at(pc.p));
            setT(pc.d, pc.sc, pc.ang, pc.ang * 0.5);
        }
    }

    private void closeCrate(double t, double tClose) {
        if (t >= tClose && t < tClose + 0.8) crate.lidAngle = openAngle * (1 - ease(seg(t, tClose, tClose + 0.8)));
        if (step == Math.round(tClose * 10)) snd(center(1), Sound.BLOCK_CHEST_CLOSE, 1f, 0.9f);
        if (t >= tClose + 0.8 && t < tClose + 1.6) {
            crate.popScale = 1 - ease(seg(t, tClose + 0.8, tClose + 1.6));
            if (step % 2 == 0) part(Particle.END_ROD, center(1.2), 6, 0.8, 0.6, 0.8, 0.05);
        }
    }

    // ---------- glowna petla ----------
    public void tick() {
        step++;
        double t = step * 0.1;
        drop(t);
        switch (anim) {
            case "santa" -> santa(t);
            case "carousel" -> carousel(t);
            default -> storm(t);
        }
        updateSpeech(t);
        updateReveal(t);
        updatePieces(0.1);
    }

    public void cleanup() {
        pl.removeTemp(crate);
        for (Figure f : actors) pl.removeTemp(f);
        actors.clear();
        for (Entity e : fx) if (e != null && e.isValid()) e.remove();
        fx.clear(); pieces.clear(); floaters.clear(); labels.clear(); ring.clear();
        if (preview != null) { preview.popScale = 1; preview.crateIdle = true; }
    }

    // ================= SANTA =================
    private void setupSanta() {
        double phi = RND.nextDouble() * Math.PI * 2;
        double ks = crate.scale;
        start = new Vector(loc.getX() + Math.cos(phi) * 46, loc.getY() + 26 * ks, loc.getZ() + Math.sin(phi) * 46);
        hover = new Vector(loc.getX() + Math.cos(phi) * 0.5, loc.getY() + 9.5 * ks, loc.getZ() + Math.sin(phi) * 0.5);
        Vector dir = hover.clone().subtract(start);
        dir.setY(0).normalize();
        away = hover.clone().add(dir.clone().multiply(45)).add(new Vector(0, 22, 0));
        heading = Math.toDegrees(Math.atan2(-dir.getX(), dir.getZ()));
        Vector f = front();
        landSpot = new Vector(loc.getX() + f.getX() * 1.75 * crate.scale, loc.getY(), loc.getZ() + f.getZ() * 1.75 * crate.scale);
    }

    private Vector sleighPos(double t) {
        if (t < 5.0) { double u = seg(t, 1.0, 5.0); return lerp(start, hover, 1 - (1 - u) * (1 - u)); }
        if (t < 17.4) return hover.clone().add(new Vector(0, 0.25 * Math.sin(t * 2.2), 0));
        double v = seg(t, 17.4, 21.6);
        return lerp(hover, away, v * v);
    }

    private double sleighPitch(double t) {
        if (t < 5.0) return 14 * (1 - seg(t, 1.0, 5.0));
        if (t < 17.4) return 0;
        return -14 * ease(seg(t, 17.4, 19.5));
    }

    private void santa(double t) {
        if (t >= 1.0 && t < 10.2) crate.shakeAmp = 0.008 + 0.03 * ease(seg(t, 1, 10));
        if (t >= 1.0 && t < 10.2 && step % 6 == 0) bell();

        if (step == 10) {
            double ks = crate.scale;
            sleigh = spawnActor(FigureType.SLEIGH, start); sleigh.scale = 2.0 * ks;
            deer1 = spawnActor(FigureType.REINDEER, start); deer1.scale = 1.6 * ks;
            deer2 = spawnActor(FigureType.REINDEER, start); deer2.scale = 1.6 * ks;
            santa = spawnActor(FigureType.SANTA, start); santa.scale = 1.0 * ks; santa.gift = false; santa.anim = "idle";
        }
        if (sleigh != null) updateSantaScene(t);

        if (step == 50) { santa.playAnim("wave"); speak("Ho ho ho!", t, 2.5); snd(at(hover), Sound.BLOCK_BELL_USE, 1f, 1.2f); }
        if (step == 82) {
            snd(at(landSpot), Sound.BLOCK_ANVIL_LAND, 0.5f, 1.6f);
            part(Particle.CLOUD, at(landSpot).add(0, 0.2, 0), 14, 0.4, 0.1, 0.4, 0.03);
            santa.playAnim("steal");
        }
        if (step == 96) santa.playAnim("open");                       // siega rekami do pokrywy
        if (step == 102) crate.shakeAmp = 0;
        if (step == 103) snd(center(1), Sound.BLOCK_CHEST_OPEN, 0.6f, 0.6f);   // skrzypniecie przy unoszeniu
        if (t >= 10.3 && t < 11.0) { crate.lidAngle = 35 * ease(seg(t, 10.3, 11.0)); crate.shakeAmp = 0.012; }
        else if (t >= 11.0 && t < 12.2) {
            double u = seg(t, 11.0, 11.5);
            double a = 35 + (openAngle - 35) * (1 - Math.pow(1 - u, 3));
            if (t > 11.5) a += 9 * Math.exp(-6 * (t - 11.5)) * Math.sin(18 * (t - 11.5));
            crate.lidAngle = a; crate.shakeAmp = 0;
        } else if (t >= 12.2 && t < 15.4) crate.lidAngle = openAngle;
        if (step == 110) {                                            // pokrywa wyskakuje: swiatlo, prezenty, gwiazdy
            snd(center(1), Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 1f, 1f);
            burst(10, 5);
        }
        if (step == 114) { startReveal(t); giveRewards(); speak("Wesołych Świąt!", t, 3.0); }
        if (step == 124) santa.playAnim("give");
        if (step == 124) firework(center(3.5));
        if (step == 154) { endReveal(); santa.playAnim("wave"); }
        closeCrate(t, 15.4);
        if (step == 162) part(Particle.TOTEM_OF_UNDYING, center(1.5), 20, 0.8, 0.5, 0.8, 0.2);
        if (step == 174) { santa.playAnim("wave"); snd(at(hover), Sound.BLOCK_BELL_USE, 1f, 0.9f); }
        if (step >= 217) finished = true;
    }

    private void updateSantaScene(double t) {
        Vector sp = sleighPos(t);
        double pitch = sleighPitch(t);
        double ks = crate.scale;
        double hr = Math.toRadians(heading);
        Vector f = new Vector(-Math.sin(hr), 0, Math.cos(hr)), r = new Vector(Math.cos(hr), 0, Math.sin(hr));
        place(sleigh, sp, heading, pitch);
        double bob = t * 5;
        place(deer1, sp.clone().add(f.clone().multiply(4.6 * ks)).add(r.clone().multiply(-1.05 * ks)).add(new Vector(0, 0.3 * Math.sin(bob), 0)), heading, pitch * 0.8 + 7 * Math.sin(bob));
        place(deer2, sp.clone().add(f.clone().multiply(4.6 * ks)).add(r.clone().multiply(1.05 * ks)).add(new Vector(0, 0.3 * Math.sin(bob + 1.6), 0)), heading, pitch * 0.8 + 7 * Math.sin(bob + 1.6));

        Vector seat = sp.clone().add(new Vector(0, 0.62 * ks, 0)).add(f.clone().multiply(-0.75 * ks));
        double santaYaw = yaw + 180;
        if (t < 7.0 || t >= 17.4) place(santa, seat, heading, 0);
        else if (t < 8.2) {
            double u = seg(t, 7.0, 8.2);
            place(santa, lerp(seat, landSpot, u).add(new Vector(0, 16 * ks * u * (1 - u), 0)), lerpAngle(heading, santaYaw, u), 0);
        } else if (t < 16.2) place(santa, landSpot, santaYaw, 0);
        else {
            double u = seg(t, 16.2, 17.4);
            place(santa, lerp(landSpot, seat, u).add(new Vector(0, 18 * ks * u * (1 - u), 0)), lerpAngle(santaYaw, heading, u), 0);
        }

        boolean flying = t < 5.0 || t >= 17.4;
        if (flying && step % 2 == 0) {
            Location tail = at(sp.clone().subtract(f.clone().multiply(2.2 * ks)));
            part(Particle.SNOWFLAKE, tail, 5, 0.3, 0.3, 0.3, 0.02);
            part(Particle.END_ROD, tail, 1, 0.2, 0.2, 0.2, 0.01);
        }
        if (flying && step % 4 == 0) snd(at(sp), Sound.BLOCK_NOTE_BLOCK_CHIME, 1.5f, 1.2f + RND.nextFloat() * 0.6f);
    }

    // ================= KARUZELA =================
    private void carousel(double t) {
        if (t >= 1.0 && t < 3.2) crate.shakeAmp = 0.008 + 0.03 * ease(seg(t, 1, 3.2));
        if (t >= 1.5 && t < 4.2 && step % 2 == 0) {
            double a = t * 8;
            for (int i = 0; i < 3; i++) {
                double aa = a + i * 2.1;
                part(Particle.END_ROD, loc.clone().add(Math.cos(aa) * 1.6, 0.4 + ((t * 2 + i) % 2) * 1.2, Math.sin(aa) * 1.6), 1, 0, 0, 0, 0);
            }
        }
        if (t >= 1.0 && t < 3.2 && step % 5 == 0) bell();
        if (step == 32) {
            crate.shakeAmp = 0;
            snd(center(1), Sound.BLOCK_CHEST_OPEN, 1f, 0.8f);
            snd(center(1), Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 1f, 1f);
        }
        if (t >= 3.2 && t < 4.2) crate.lidAngle = openAngle * ease(seg(t, 3.2, 4.2));
        if (t >= 3.4 && t < 4.4 && step % 2 == 0) part(Particle.END_ROD, center(1.6), 8, 0.4, 1.0, 0.4, 0.05);

        if (step == 42) spawnRing();
        if (t >= 4.2 && t < 10.9 && !ring.isEmpty()) updateRing(t);
        if (step == 109) {
            for (ItemDisplay d : ring) { part(Particle.POOF, d.getLocation(), 5, 0.2, 0.2, 0.2, 0.02); d.remove(); }
            ring.clear();
            startReveal(t);
            giveRewards();
            burst(6, 6);
        }
        if (step == 124) firework(center(3.5));
        if (step == 149) endReveal();
        closeCrate(t, 14.9);
        if (step >= 166) finished = true;
    }

    private void spawnRing() {
        winner = RND.nextInt(ringN);
        for (int i = 0; i < ringN; i++) {
            Loot.Entry e = i == winner ? rewards.get(0) : table.pick(RND);
            ring.add(itemDisplay(e.icon(), center(1.9), 1.2f));
        }
        double frontAlpha = -yaw;
        double need = ((frontAlpha - 360.0 * winner / ringN) % 360 + 360) % 360;
        spinTotal = 360.0 * 6 + need;
        lastPass = 0;
    }

    private void updateRing(double t) {
        double p = seg(t, 4.2, 10.2);
        double theta = spinTotal * (0.5 - 0.5 * Math.cos(Math.PI * p));
        double sc = crate.scale, radius = 2.5 * sc;
        double shrink = seg(t, 10.2, 10.9);
        double frontAlpha = -yaw;
        for (int i = 0; i < ring.size(); i++) {
            double alpha = theta + 360.0 * i / ringN;
            double rad = Math.toRadians(alpha);
            Location l = loc.clone().add(Math.sin(rad) * radius, (1.9 + 0.12 * Math.sin(t * 4 + i)) * sc, Math.cos(rad) * radius);
            ring.get(i).teleport(l);
            double near = Math.cos(Math.toRadians(alpha - frontAlpha));
            float s = (float) ((near > 0.93 ? 1.8 : 1.2) * (i == winner ? 1 : 1 - ease(shrink)));
            if (i == winner && t >= 10.2) s = (float) (1.8 + 0.4 * ease(shrink));
            setT(ring.get(i), Math.max(s, 0.05f), alpha + 90, 0);
            if (step % 3 == 0) part(Particle.END_ROD, l, 1, 0.1, 0.1, 0.1, 0);
        }
        int passes = (int) Math.floor(theta / (360.0 / ringN));
        if (passes > lastPass) { lastPass = passes; snd(center(1.5), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.7f, (float) (0.6 + 1.2 * p)); }
        if (step == 102) { snd(center(1.5), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.3f); part(Particle.TOTEM_OF_UNDYING, ring.get(winner).getLocation(), 30, 0.3, 0.3, 0.3, 0.3); }
    }

    // ================= BURZA =================
    private void strike(double dist) {
        double a = RND.nextDouble() * Math.PI * 2;
        Location l = loc.clone().add(Math.cos(a) * dist, 0, Math.sin(a) * dist);
        w().strikeLightningEffect(l);
        snd(l, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 1f, 1f);
    }

    private void storm(double t) {
        if (t >= 1.0 && t < 7.5) {
            double prog = seg(t, 1, 7.5);
            crate.shakeAmp = 0.01 + 0.045 * ease(prog);
            double rr = (4 - 2.6 * prog) * crate.scale;
            for (int k = 0; k < 10; k++) {
                double a = t * 7 + k * 0.63;
                double h = (k / 10.0) * 5 * crate.scale;
                part(Particle.SNOWFLAKE, loc.clone().add(Math.cos(a) * rr, 0.3 + h, Math.sin(a) * rr), 1, 0.1, 0.1, 0.1, 0.01);
            }
            if (step % 3 == 0) part(Particle.CLOUD, loc.clone().add(0, 0.3, 0), 3, rr * 0.5, 0.1, rr * 0.5, 0.01);
            if (step % 8 == 0) snd(center(1), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.6f, 0.5f);
        }
        if (step == 35) strike(4.5);
        if (step == 50) strike(3.5);
        if (step == 63) strike(3);
        if (step == 75) {
            w().strikeLightningEffect(loc);
            snd(center(1), Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 1.2f, 0.9f);
            snd(center(1), Sound.BLOCK_CHEST_OPEN, 1f, 0.7f);
            crate.shakeAmp = 0;
            burst(8, 6);
            Player p = player();
            if (p != null) p.sendTitle("§b§lBURZA!", "§7skrzynka wybuchła", 5, 30, 10);
        }
        if (t >= 7.5 && t < 8.6) {
            crate.lidAngle = openAngle * (1 - Math.pow(1 - seg(t, 7.5, 8.1), 3)) + (t > 8.1 ? 8 * Math.exp(-6 * (t - 8.1)) * Math.sin(20 * (t - 8.1)) : 0);
            double radius = (t - 7.5) * 6;
            for (int i = 0; i < 24; i++) {
                double a = i * Math.PI / 12;
                part(Particle.CLOUD, loc.clone().add(Math.cos(a) * radius, 0.3, Math.sin(a) * radius), 1, 0, 0, 0, 0);
            }
        }
        if (t >= 8.0 && t < 10.6) {
            for (int i = 0; i < 2; i++) {
                Piece pc = new Piece();
                pc.sc = 0.55f; pc.noBounce = true;
                double a = RND.nextDouble() * Math.PI * 2, rd = Math.sqrt(RND.nextDouble()) * 3.5;
                Vector pos = new Vector(loc.getX() + Math.cos(a) * rd, loc.getY() + 16, loc.getZ() + Math.sin(a) * rd);
                pc.d = modelDisplay("gift_" + GIFT_COLORS[RND.nextInt(GIFT_COLORS.length)], at(pos), pc.sc);
                pc.p = pos; pc.v = new Vector(0, -9, 0); pc.spin = RND.nextDouble() * 300 - 150; pc.ground = loc.getY() + 0.25;
                pieces.add(pc);
            }
        }
        if (step == 90) { startReveal(t); giveRewards(); }
        if (step == 100) firework(center(3.5));
        if (step == 130) endReveal();
        closeCrate(t, 13.0);
        if (step >= 148) finished = true;
    }
}

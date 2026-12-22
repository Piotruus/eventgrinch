package pl.grinch;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.*;

public class GrinchCommand implements CommandExecutor, TabCompleter {
    private static final UUID CONSOLE = new UUID(0, 0);
    private static final List<String> SUBS = List.of("spawn", "remove", "list", "select", "info", "height", "scale", "rotate", "turn",
            "spin", "face", "track", "tilt", "lift", "anim", "speed", "hold", "sack", "tp", "move", "push", "pushrange", "cmd", "gift", "crate", "help");
    private static final List<String> COLORS = List.of("red", "green", "blue", "gold", "purple");
    private final GrinchPlugin pl;

    public GrinchCommand(GrinchPlugin pl) { this.pl = pl; }

    private UUID key(CommandSender s) { return s instanceof Player p ? p.getUniqueId() : CONSOLE; }

    private Figure sel(CommandSender s) {
        Integer id = pl.selected.get(key(s));
        Figure g = id == null ? null : pl.figures.get(id);
        if (g == null && !pl.figures.isEmpty()) {
            g = new ArrayList<>(pl.figures.values()).get(pl.figures.size() - 1);
            pl.selected.put(key(s), g.id);
        }
        return g;
    }

    private static Double num(String s) {
        try { return Double.parseDouble(s.replace(',', '.')); } catch (Exception e) { return null; }
    }

    private boolean usage(CommandSender s, String u) { s.sendMessage("§cUzycie: " + u); return true; }

    private void help(CommandSender s) {
        s.sendMessage("§a§lSwieta §7- komendy (/grinch, /xmas, /swieta):");
        for (String l : new String[]{
                "/grinch spawn <grinch|santa|stragan|stol|skrzynka> §7- stworz figure (zaznacza ja)",
                "/grinch crate ... §7- skrzynka-prezent (loot, give, drop, play) - /grinch crate",
                "/grinch remove [id|all] | list | select <id> | info",
                "/grinch height <bloki> | scale <x> §7- rozmiar",
                "/grinch rotate <st> | turn <st> | spin <st/s> | face | track on|off | tilt <pitch> [roll]",
                "/grinch lift <bloki> | tp | move <dx> <dy> <dz>",
                "/grinch anim <idle|walk|steal|give|laugh|dance|wave> | speed <x> §7- Grinch i Mikolaj",
                "/grinch hold on|off | sack on|off §7- prezent w rece / worek",
                "/grinch push on|off | pushrange <bloki> §7- odpychanie (domyslnie 0.5)",
                "/grinch cmd add <console|player> <komenda> | list | remove <nr> | clear | cooldown <sek>",
                "/grinch gift add <kolor> [slot] | remove <slot> | clear | fill | list §7- tylko stol"}) s.sendMessage("§e" + l);
    }

    @Override
    public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        if (!s.hasPermission("grinch.admin")) { s.sendMessage("§cBrak uprawnien."); return true; }
        if (a.length == 0 || a[0].equalsIgnoreCase("help")) { help(s); return true; }
        String sub = a[0].toLowerCase();

        switch (sub) {
            case "crate" -> { return new CrateCommand(pl).handle(s, a); }
            case "spawn" -> {
                if (!(s instanceof Player p)) { s.sendMessage("Tylko dla gracza."); return true; }
                FigureType t = a.length > 1 ? FigureType.byName(a[1]) : FigureType.GRINCH;
                if (t == null || !t.spawnable()) return usage(s, "/grinch spawn <grinch|santa|stragan|stol|skrzynka>");
                Figure g = pl.spawn(t, p.getLocation());
                g.yaw = p.getLocation().getYaw() + 180;
                if (t == FigureType.STALL || t == FigureType.TABLE || t == FigureType.CRATE) g.base = p.getLocation().getBlock().getLocation().add(0.5, 0, 0.5);
                pl.selected.put(p.getUniqueId(), g.id);
                pl.save();
                s.sendMessage("§aStworzono " + t.cmdName + " #" + g.id + " (zaznaczony).");
                return true;
            }
            case "list" -> {
                if (pl.figures.isEmpty()) s.sendMessage("§7Brak figur.");
                for (Figure g : pl.figures.values())
                    s.sendMessage(String.format("§e#%d §f%s §7%s %.0f,%.0f,%.0f anim=%s wys=%.2f", g.id, g.type.cmdName, g.base.getWorld().getName(),
                            g.base.getX(), g.base.getY(), g.base.getZ(), g.anim, g.scale * g.type.baseHeight));
                return true;
            }
            case "select" -> {
                Double v = a.length > 1 ? num(a[1]) : null;
                if (v == null || !pl.figures.containsKey(v.intValue())) return usage(s, "/grinch select <id>");
                pl.selected.put(key(s), v.intValue());
                s.sendMessage("§aZaznaczono #" + v.intValue());
                return true;
            }
            case "remove" -> {
                if (a.length > 1 && a[1].equalsIgnoreCase("all")) {
                    for (Integer id : new ArrayList<>(pl.figures.keySet())) pl.remove(id);
                    s.sendMessage("§aUsunieto wszystkie."); return true;
                }
                Figure g = a.length > 1 && num(a[1]) != null ? pl.figures.get(num(a[1]).intValue()) : sel(s);
                if (g == null) { s.sendMessage("§cNie ma takiej figury."); return true; }
                pl.remove(g.id); s.sendMessage("§aUsunieto #" + g.id); return true;
            }
            default -> {}
        }

        Figure g = sel(s);
        if (g == null) { s.sendMessage("§cNajpierw /grinch spawn <grinch|santa|stragan|stol>"); return true; }
        Double v = a.length > 1 ? num(a[1]) : null;
        boolean on = a.length > 1 && (a[1].equalsIgnoreCase("on") || a[1].equalsIgnoreCase("true"));

        switch (sub) {
            case "info" -> {
                s.sendMessage(String.format("§e#%d §f%s §7wys=%.2f skala=%.2f yaw=%.0f pitch=%.0f roll=%.0f lift=%.2f anim=%s speed=%.2f spin=%.0f hold=%s sack=%s track=%s push=%s(%.2f) komendy=%d prezenty=%d",
                        g.id, g.type.cmdName, g.scale * g.type.baseHeight, g.scale, g.yaw, g.pitch, g.roll, g.lift, g.anim, g.speed, g.spin,
                        g.gift, g.sack, g.track, g.push, g.pushRange, g.commands.size(), g.gifts.size()));
                return true;
            }
            case "height" -> { if (v == null) return usage(s, "/grinch height <bloki>"); g.scale = Math.max(0.05, Math.min(60, v / g.type.baseHeight)); }
            case "scale" -> { if (v == null) return usage(s, "/grinch scale <x>"); g.scale = Math.max(0.05, Math.min(60, v)); }
            case "rotate" -> { if (v == null) return usage(s, "/grinch rotate <stopnie>"); g.yaw = v; }
            case "turn" -> { if (v == null) return usage(s, "/grinch turn <stopnie>"); g.yaw += v; }
            case "spin" -> { if (v == null) return usage(s, "/grinch spin <stopnie/s>"); g.spin = v; }
            case "face" -> {
                if (!(s instanceof Player p)) return usage(s, "tylko gracz");
                double dx = p.getX() - g.base.getX(), dz = p.getZ() - g.base.getZ();
                g.yaw = Math.toDegrees(Math.atan2(-dx, dz));
            }
            case "track" -> g.track = on;
            case "tilt" -> {
                if (v == null) return usage(s, "/grinch tilt <pitch> [roll]");
                g.pitch = v; if (a.length > 2 && num(a[2]) != null) g.roll = num(a[2]);
            }
            case "lift" -> { if (v == null) return usage(s, "/grinch lift <bloki>"); g.lift = v; g.dirtyPos = true; }
            case "anim" -> {
                if (!g.type.rig) { s.sendMessage("§cTa figura nie ma animacji (tylko grinch i santa)."); return true; }
                if (a.length < 2 || !Anim.NAMES.contains(a[1].toLowerCase())) return usage(s, "/grinch anim " + String.join("|", Anim.NAMES));
                g.anim = a[1].toLowerCase();
            }
            case "speed" -> { if (v == null) return usage(s, "/grinch speed <x>"); g.speed = Math.max(0.05, Math.min(10, v)); }
            case "hold" -> g.gift = on;
            case "sack" -> g.sack = on;
            case "push" -> g.push = on;
            case "pushrange" -> { if (v == null) return usage(s, "/grinch pushrange <bloki>"); g.pushRange = Math.max(0, Math.min(5, v)); }
            case "tp" -> {
                if (!(s instanceof Player p)) return usage(s, "tylko gracz");
                g.base = p.getLocation().clone(); g.dirtyPos = true;
            }
            case "move" -> {
                if (a.length < 4 || num(a[1]) == null || num(a[2]) == null || num(a[3]) == null) return usage(s, "/grinch move <dx> <dy> <dz>");
                g.base = g.base.clone().add(num(a[1]), num(a[2]), num(a[3])); g.dirtyPos = true;
            }
            case "cmd" -> { return cmdSub(s, g, a); }
            case "gift" -> { return giftSub(s, g, a); }
            default -> { help(s); return true; }
        }
        pl.save();
        s.sendMessage("§aOK §7(#" + g.id + ")");
        return true;
    }

    private boolean cmdSub(CommandSender s, Figure g, String[] a) {
        String u = "/grinch cmd add <console|player> <komenda (%player%)> | list | remove <nr> | clear | cooldown <sek>";
        if (a.length < 2) return usage(s, u);
        switch (a[1].toLowerCase()) {
            case "add" -> {
                if (a.length < 4 || !(a[2].equalsIgnoreCase("console") || a[2].equalsIgnoreCase("player"))) return usage(s, u);
                String text = String.join(" ", Arrays.copyOfRange(a, 3, a.length));
                if (text.startsWith("/")) text = text.substring(1);
                g.commands.add(a[2].toLowerCase() + ":" + text);
                s.sendMessage("§aDodano komende #" + g.commands.size() + " (klik w figure ja uruchomi).");
            }
            case "list" -> {
                if (g.commands.isEmpty()) s.sendMessage("§7Brak komend.");
                for (int i = 0; i < g.commands.size(); i++) s.sendMessage("§e" + (i + 1) + ". §7" + g.commands.get(i));
                return true;
            }
            case "remove" -> {
                Double n = a.length > 2 ? num(a[2]) : null;
                if (n == null || n < 1 || n > g.commands.size()) return usage(s, "/grinch cmd remove <nr>");
                g.commands.remove(n.intValue() - 1);
                s.sendMessage("§aUsunieto.");
            }
            case "clear" -> { g.commands.clear(); s.sendMessage("§aWyczyszczono komendy."); }
            case "cooldown" -> {
                Double n = a.length > 2 ? num(a[2]) : null;
                if (n == null) return usage(s, "/grinch cmd cooldown <sek>");
                g.cooldownMs = (long) (Math.max(0, n) * 1000);
                s.sendMessage("§aCooldown: " + n + " s");
            }
            default -> { return usage(s, u); }
        }
        pl.save();
        return true;
    }

    private boolean giftSub(CommandSender s, Figure g, String[] a) {
        if (g.type != FigureType.TABLE) { s.sendMessage("§cPrezenty kladzie sie tylko na stole: /grinch spawn stol"); return true; }
        String u = "/grinch gift add <red|green|blue|gold|purple> [slot 0-" + (Figure.MAX_SLOTS - 1) + "] | remove <slot> | clear | fill | list";
        if (a.length < 2) return usage(s, u);
        switch (a[1].toLowerCase()) {
            case "add" -> {
                if (a.length < 3 || !COLORS.contains(a[2].toLowerCase())) return usage(s, u);
                Double sl = a.length > 3 ? num(a[3]) : null;
                int slot = sl != null ? sl.intValue() : g.freeSlot();
                if (slot < 0 || slot >= Figure.MAX_SLOTS) { s.sendMessage("§cBrak wolnych miejsc (max " + Figure.MAX_SLOTS + ")."); return true; }
                g.setGift(slot, a[2].toLowerCase());
                s.sendMessage("§aPołożono prezent (" + a[2].toLowerCase() + ") na miejscu " + slot);
            }
            case "remove" -> {
                Double sl = a.length > 2 ? num(a[2]) : null;
                if (sl == null) return usage(s, u);
                g.removeGift(sl.intValue());
                s.sendMessage("§aZdjęto prezent z miejsca " + sl.intValue());
            }
            case "clear" -> { g.clearGifts(); s.sendMessage("§aStół pusty."); }
            case "fill" -> {
                Random r = new Random();
                for (int i = 0; i < Figure.MAX_SLOTS; i++) if (!g.gifts.containsKey(i)) g.setGift(i, COLORS.get(r.nextInt(COLORS.size())));
                s.sendMessage("§aWypełniono stół prezentami.");
            }
            case "list" -> {
                if (g.gifts.isEmpty()) s.sendMessage("§7Brak prezentów.");
                g.gifts.forEach((k, v) -> s.sendMessage("§e" + k + " §7" + v));
                return true;
            }
            default -> { return usage(s, u); }
        }
        pl.save();
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String l, String[] a) {
        if (a.length >= 2 && a[0].equalsIgnoreCase("crate")) return CrateCommand.tab(pl, a);
        List<String> out = new ArrayList<>();
        if (a.length == 1) out.addAll(SUBS);
        else if (a.length == 2) switch (a[0].toLowerCase()) {
            case "spawn" -> out.addAll(List.of("grinch", "santa", "stragan", "stol", "skrzynka"));
            case "crate" -> {}
            case "anim" -> out.addAll(Anim.NAMES);
            case "track", "hold", "sack", "push" -> out.addAll(List.of("on", "off"));
            case "remove" -> { out.add("all"); pl.figures.keySet().forEach(i -> out.add(String.valueOf(i))); }
            case "select" -> pl.figures.keySet().forEach(i -> out.add(String.valueOf(i)));
            case "height" -> out.addAll(List.of("2.5", "5", "10", "20"));
            case "pushrange" -> out.addAll(List.of("0.5", "1", "2"));
            case "cmd" -> out.addAll(List.of("add", "list", "remove", "clear", "cooldown"));
            case "gift" -> out.addAll(List.of("add", "remove", "clear", "fill", "list"));
            default -> {}
        }
        else if (a.length == 3) {
            if (a[0].equalsIgnoreCase("cmd") && a[1].equalsIgnoreCase("add")) out.addAll(List.of("console", "player"));
            if (a[0].equalsIgnoreCase("gift") && a[1].equalsIgnoreCase("add")) out.addAll(COLORS);
        }
        String last = a[a.length - 1].toLowerCase();
        out.removeIf(x -> !x.toLowerCase().startsWith(last));
        return out;
    }
}

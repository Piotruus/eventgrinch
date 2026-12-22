package pl.grinch;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.*;

/** /grinch crate ... - skrzynki-prezenty: loot, dawanie, stawianie i testowanie animacji. */
public class CrateCommand {
    private static final UUID CONSOLE = new UUID(0, 0);
    private static final List<String> ANIM_OPTS = List.of("santa", "carousel", "storm", "random");
    private final GrinchPlugin pl;

    public CrateCommand(GrinchPlugin pl) { this.pl = pl; }

    private boolean usage(CommandSender s, String u) { s.sendMessage("§cUzycie: " + u); return true; }
    private static Double num(String s) { try { return Double.parseDouble(s.replace(',', '.')); } catch (Exception e) { return null; } }

    private Figure sel(CommandSender s) {
        UUID k = s instanceof Player p ? p.getUniqueId() : CONSOLE;
        Integer id = pl.selected.get(k);
        return id == null ? null : pl.figures.get(id);
    }

    private static String clean(String name) { return name.toLowerCase().replaceAll("[^a-z0-9_-]", ""); }

    public boolean handle(CommandSender s, String[] a) {
        if (a.length < 2) { help(s); return true; }
        switch (a[1].toLowerCase()) {
            case "give" -> {
                if (a.length < 3) return usage(s, "/grinch crate give <gracz> [tabela] [ilosc]");
                Player target = Bukkit.getPlayerExact(a[2]);
                if (target == null) { s.sendMessage("§cGracz offline."); return true; }
                String table = a.length > 3 ? clean(a[3]) : "default";
                if (!pl.tables.containsKey(table)) { s.sendMessage("§cNie ma tabeli '" + table + "'. Stworz ja: /grinch crate loot " + table + " gui"); return true; }
                Double n = a.length > 4 ? num(a[4]) : 1.0;
                int amount = n == null ? 1 : Math.max(1, Math.min(64, n.intValue()));
                for (ItemStack left : target.getInventory().addItem(pl.createCrateItem(table, amount)).values())
                    target.getWorld().dropItemNaturally(target.getLocation(), left);
                s.sendMessage("§aDano " + target.getName() + " " + amount + "x skrzynke (tabela " + table + ").");
                target.sendMessage("§6Dostałeś świąteczną skrzynkę! §7Postaw ją PPM na ziemi, aby ją otworzyć.");
                return true;
            }
            case "drop" -> {
                if (!(s instanceof Player p)) return usage(s, "z konsoli: /grinch crate dropat <swiat> <x> <y> <z> <tabela> <anim> <gracz>");
                String table = a.length > 2 ? clean(a[2]) : "default";
                String anim = a.length > 3 && ANIM_OPTS.contains(a[3].toLowerCase()) ? a[3].toLowerCase() : null;
                Location loc = p.getLocation().getBlock().getLocation().add(0.5, 0, 0.5);
                loc.setYaw(p.getLocation().getYaw() + 180);
                pl.startShow(loc, p, table, "random".equals(anim) ? null : anim, null, false);
                return true;
            }
            case "dropat" -> {
                if (a.length < 9) return usage(s, "/grinch crate dropat <swiat> <x> <y> <z> <tabela> <santa|carousel|storm|random> <gracz>");
                World w = Bukkit.getWorld(a[2]);
                Double x = num(a[3]), y = num(a[4]), z = num(a[5]);
                Player target = Bukkit.getPlayerExact(a[8]);
                if (w == null || x == null || y == null || z == null) { s.sendMessage("§cZle koordynaty/swiat."); return true; }
                if (target == null) { s.sendMessage("§cGracz offline."); return true; }
                String anim = ANIM_OPTS.contains(a[7].toLowerCase()) && !a[7].equalsIgnoreCase("random") ? a[7].toLowerCase() : null;
                Location loc = new Location(w, Math.floor(x) + 0.5, y, Math.floor(z) + 0.5);
                loc.setYaw(target.getLocation().getYaw() + 180);
                if (pl.startShow(loc, target, clean(a[6]), anim, null, false)) s.sendMessage("§aSkrzynka uruchomiona dla " + target.getName());
                return true;
            }
            case "play" -> {
                Figure f = sel(s);
                if (f == null || f.type != FigureType.CRATE) { s.sendMessage("§cZaznacz skrzynke (/grinch select <id>) - postawiona przez /grinch spawn skrzynka."); return true; }
                String anim = a.length > 2 && ANIM_OPTS.contains(a[2].toLowerCase()) ? a[2].toLowerCase() : null;
                Player p = s instanceof Player pp ? pp : null;
                pl.startShow(f.base.clone(), p, f.crateTable, "random".equals(anim) ? null : anim, f, true);
                return true;
            }
            case "bind" -> {
                Figure f = sel(s);
                if (f == null || f.type != FigureType.CRATE) { s.sendMessage("§cZaznacz skrzynke (podglad)."); return true; }
                if (a.length < 3) return usage(s, "/grinch crate bind <tabela>");
                f.crateTable = clean(a[2]);
                pl.save();
                s.sendMessage("§aPodglad uzywa teraz tabeli " + f.crateTable);
                return true;
            }
            case "tables" -> {
                for (Loot.Table t : pl.tables.values())
                    s.sendMessage("§e" + t.name + " §7- " + t.entries.size() + " wpisow, rolls=" + t.rolls + ", anim=" + t.anim);
                return true;
            }
            case "delete" -> {
                if (a.length < 3) return usage(s, "/grinch crate delete <tabela>");
                if (pl.tables.remove(clean(a[2])) == null) s.sendMessage("§cNie ma takiej tabeli.");
                else { pl.saveTables(); s.sendMessage("§aUsunieto tabele."); }
                return true;
            }
            case "loot" -> { return loot(s, a); }
            default -> { help(s); return true; }
        }
    }

    private void help(CommandSender s) {
        s.sendMessage("§a§lSkrzynka-prezent §7- komendy:");
        for (String l : new String[]{
                "/grinch spawn skrzynka §7- podglad skrzynki 2x2 (nie otwiera sie)",
                "/grinch crate give <gracz> [tabela] [ilosc] §7- przedmiot skrzynki; PPM na ziemie = stawia i otwiera",
                "/grinch crate drop [tabela] [santa|carousel|storm|random] §7- stawia pod Toba i od razu otwiera",
                "/grinch crate dropat <swiat> <x> <y> <z> <tabela> <anim> <gracz> §7- dla konsoli/eventow",
                "/grinch crate play [anim] §7- test animacji na zaznaczonym podgladzie (bez nagrody)",
                "/grinch crate bind <tabela> | tables | delete <tabela>",
                "/grinch crate loot <tabela> gui §7- okno: wrzuc itemy do trafienia",
                "/grinch crate loot <tabela> additem <waga> §7- item z reki",
                "/grinch crate loot <tabela> addcmd <waga> <console|player> <komenda> §7- %player% = gracz",
                "/grinch crate loot <tabela> list | remove <nr> | weight <nr> <w> | label <nr> <tekst> | clear | rolls <n> | anim <a>"}) s.sendMessage("§e" + l);
    }

    private boolean loot(CommandSender s, String[] a) {
        String u = "/grinch crate loot <tabela> gui|additem <waga>|addcmd <waga> <console|player> <komenda>|list|remove <nr>|weight <nr> <w>|label <nr> <tekst>|clear|rolls <n>|anim <a>";
        if (a.length < 4) return usage(s, u);
        String name = clean(a[2]);
        if (name.isEmpty()) return usage(s, u);
        Loot.Table t = pl.tables.computeIfAbsent(name, Loot.Table::new);
        switch (a[3].toLowerCase()) {
            case "gui" -> {
                if (!(s instanceof Player p)) return usage(s, "tylko gracz");
                new CrateListener(pl).openGui(p, t);
                pl.saveTables();
                return true;
            }
            case "additem" -> {
                if (!(s instanceof Player p)) return usage(s, "tylko gracz");
                ItemStack hand = p.getInventory().getItemInMainHand();
                if (hand.getType().isAir()) { s.sendMessage("§cWez item do reki."); return true; }
                Double w = a.length > 4 ? num(a[4]) : 1.0;
                Loot.Entry e = new Loot.Entry();
                e.item = hand.clone(); e.weight = w == null ? 1 : Math.max(1, w.intValue());
                t.entries.add(e);
                s.sendMessage("§aDodano item jako #" + t.entries.size() + " (waga " + e.weight + ").");
            }
            case "addcmd" -> {
                if (a.length < 7 || num(a[4]) == null || !(a[5].equalsIgnoreCase("console") || a[5].equalsIgnoreCase("player")))
                    return usage(s, "/grinch crate loot " + name + " addcmd <waga> <console|player> <komenda>");
                Loot.Entry e = new Loot.Entry();
                e.type = "cmd"; e.weight = Math.max(1, num(a[4]).intValue()); e.mode = a[5].toLowerCase();
                String cmd = String.join(" ", Arrays.copyOfRange(a, 6, a.length));
                e.command = cmd.startsWith("/") ? cmd.substring(1) : cmd;
                if (s instanceof Player p && !p.getInventory().getItemInMainHand().getType().isAir()) {
                    e.item = p.getInventory().getItemInMainHand().clone();   // item z reki = ikona w karuzeli
                    e.item.setAmount(1);
                }
                t.entries.add(e);
                s.sendMessage("§aDodano komende jako #" + t.entries.size() + ". Opis w animacji: §e/grinch crate loot " + name + " label " + t.entries.size() + " <tekst>");
            }
            case "list" -> {
                s.sendMessage("§e" + name + " §7rolls=" + t.rolls + " anim=" + t.anim);
                int total = 0;
                for (Loot.Entry e : t.entries) total += Math.max(1, e.weight);
                for (int i = 0; i < t.entries.size(); i++) {
                    Loot.Entry e = t.entries.get(i);
                    s.sendMessage(String.format("§e%d. §7[w=%d, %.1f%%] §f%s", i + 1, e.weight, 100.0 * e.weight / Math.max(1, total), e.describe()));
                }
                return true;
            }
            case "remove" -> {
                Double n = a.length > 4 ? num(a[4]) : null;
                if (n == null || n < 1 || n > t.entries.size()) return usage(s, "... remove <nr>");
                t.entries.remove(n.intValue() - 1);
                s.sendMessage("§aUsunieto.");
            }
            case "weight" -> {
                Double n = a.length > 4 ? num(a[4]) : null, w = a.length > 5 ? num(a[5]) : null;
                if (n == null || w == null || n < 1 || n > t.entries.size()) return usage(s, "... weight <nr> <waga>");
                t.entries.get(n.intValue() - 1).weight = Math.max(1, w.intValue());
                s.sendMessage("§aZmieniono wage.");
            }
            case "label" -> {
                Double n = a.length > 4 ? num(a[4]) : null;
                if (n == null || a.length < 6 || n < 1 || n > t.entries.size()) return usage(s, "... label <nr> <tekst>");
                t.entries.get(n.intValue() - 1).label = String.join(" ", Arrays.copyOfRange(a, 5, a.length)).replace('&', '§');
                s.sendMessage("§aUstawiono opis.");
            }
            case "clear" -> { t.entries.clear(); s.sendMessage("§aWyczyszczono tabele."); }
            case "rolls" -> {
                Double n = a.length > 4 ? num(a[4]) : null;
                if (n == null) return usage(s, "... rolls <ile nagrod>");
                t.rolls = Math.max(1, Math.min(5, n.intValue()));
                s.sendMessage("§aKazde otwarcie daje " + t.rolls + " nagrod(y).");
            }
            case "anim" -> {
                if (a.length < 5 || !ANIM_OPTS.contains(a[4].toLowerCase())) return usage(s, "... anim <santa|carousel|storm|random>");
                t.anim = a[4].toLowerCase();
                s.sendMessage("§aAnimacja tabeli: " + t.anim);
            }
            default -> { return usage(s, u); }
        }
        pl.saveTables();
        return true;
    }

    public static List<String> tab(GrinchPlugin pl, String[] a) {
        List<String> out = new ArrayList<>();
        if (a.length == 2) out.addAll(List.of("give", "drop", "dropat", "play", "bind", "tables", "delete", "loot"));
        else if (a.length == 3) switch (a[1].toLowerCase()) {
            case "give" -> Bukkit.getOnlinePlayers().forEach(p -> out.add(p.getName()));
            case "drop", "bind", "delete", "loot" -> out.addAll(pl.tables.keySet());
            case "play" -> out.addAll(ANIM_OPTS);
            case "dropat" -> Bukkit.getWorlds().forEach(w -> out.add(w.getName()));
            default -> {}
        }
        else if (a.length == 4) switch (a[1].toLowerCase()) {
            case "give" -> out.addAll(pl.tables.keySet());
            case "drop" -> out.addAll(ANIM_OPTS);
            case "loot" -> out.addAll(List.of("gui", "additem", "addcmd", "list", "remove", "weight", "label", "clear", "rolls", "anim"));
            default -> {}
        }
        else if (a.length == 5 && a[1].equalsIgnoreCase("loot") && a[3].equalsIgnoreCase("anim")) out.addAll(ANIM_OPTS);
        else if (a.length == 6 && a[1].equalsIgnoreCase("loot") && a[3].equalsIgnoreCase("addcmd")) out.addAll(List.of("console", "player"));
        else if (a.length == 7 && a[1].equalsIgnoreCase("dropat")) out.addAll(pl.tables.keySet());
        else if (a.length == 8 && a[1].equalsIgnoreCase("dropat")) out.addAll(ANIM_OPTS);
        else if (a.length == 9 && a[1].equalsIgnoreCase("dropat")) Bukkit.getOnlinePlayers().forEach(p -> out.add(p.getName()));
        String last = a[a.length - 1].toLowerCase();
        out.removeIf(x -> !x.toLowerCase().startsWith(last));
        return out;
    }
}

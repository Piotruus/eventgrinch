package pl.grinch;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

import java.io.File;
import java.io.IOException;
import java.util.*;

public class GrinchPlugin extends JavaPlugin implements Listener {
    public final Map<Integer, Figure> figures = new LinkedHashMap<>();
    public final Map<UUID, Integer> selected = new HashMap<>();
    public final Map<UUID, Figure> interactionOwner = new HashMap<>();
    public final List<Figure> temps = new ArrayList<>();
    public final List<CrateShow> shows = new ArrayList<>();
    public final Map<String, Loot.Table> tables = new LinkedHashMap<>();
    public NamespacedKey crateKey;
    public float modelYawOffset;
    private int nextId = 1;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        crateKey = new NamespacedKey(this, "crate_table");
        modelYawOffset = (float) getConfig().getDouble("model-yaw-offset", 0);
        GrinchCommand cmd = new GrinchCommand(this);
        getCommand("grinch").setExecutor(cmd);
        getCommand("grinch").setTabCompleter(cmd);
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getPluginManager().registerEvents(new FigureListener(this), this);
        getServer().getPluginManager().registerEvents(new CrateListener(this), this);
        load();
        loadTables();
        getServer().getScheduler().runTaskTimer(this, () -> {
            for (Figure f : new ArrayList<>(figures.values())) f.tick();
            for (CrateShow s : new ArrayList<>(shows)) {
                try { s.tick(); } catch (Exception ex) { getLogger().warning("Blad animacji skrzynki: " + ex); s.finished = true; }
                if (s.finished) { s.cleanup(); shows.remove(s); }
            }
            for (Figure f : new ArrayList<>(temps)) f.tick();
            pushTick();
        }, 2L, 2L);
    }

    @Override
    public void onDisable() {
        save();
        saveTables();
        for (CrateShow s : new ArrayList<>(shows)) s.cleanup();
        shows.clear();
        for (Figure f : new ArrayList<>(temps)) f.removeEntities();
        temps.clear();
        for (Figure f : figures.values()) f.removeEntities();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        String url = getConfig().getString("pack-url", "");
        if (url.isEmpty() || !getConfig().getBoolean("send-on-join", true)) return;
        String sha = getConfig().getString("pack-sha1", "");
        if (sha.isEmpty()) e.getPlayer().setResourcePack(url);
        else e.getPlayer().setResourcePack(url, sha);
    }

    /** Odpycha graczy stojacych zbyt blisko figur (reszta w FigureListener#onMove). */
    private void pushTick() {
        for (Figure f : figures.values()) {
            if (!f.push || f.base.getWorld() == null) continue;
            for (Player p : f.base.getWorld().getPlayers()) {
                if (p.hasPermission("grinch.bypass") || p.getGameMode() == GameMode.SPECTATOR) continue;
                Location l = p.getLocation();
                if (f.footprintDistance(l) < f.pushRange) {
                    Vector o = f.outward(l).multiply(0.35);
                    o.setY(0.1);
                    p.setVelocity(o);
                }
            }
        }
    }

    // ---------- skrzynki ----------
    public Figure spawnTemp(FigureType type, Location loc) {
        Figure f = new Figure(this, -1, type, loc.clone());
        f.temp = true; f.push = false;
        temps.add(f);
        f.ensure();
        return f;
    }

    public void removeTemp(Figure f) { f.removeEntities(); temps.remove(f); }

    public static Component legacy(String s) {
        return LegacyComponentSerializer.legacySection().deserialize(s).decoration(TextDecoration.ITALIC, false);
    }

    public ItemStack createCrateItem(String table, int amount) {
        ItemStack it = new ItemStack(Material.PAPER, amount);
        ItemMeta m = it.getItemMeta();
        m.setItemModel(new NamespacedKey("event", "crate_item"));
        m.displayName(legacy("§c§lŚwiąteczna skrzynka"));
        m.lore(List.of(legacy("§7Tabela: §e" + table), legacy("§7Kliknij PPM na ziemię, aby postawić"), legacy("§7i otworzyć. §eHo ho ho!")));
        m.getPersistentDataContainer().set(crateKey, PersistentDataType.STRING, table);
        it.setItemMeta(m);
        return it;
    }

    public String crateTableOf(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(crateKey, PersistentDataType.STRING);
    }

    /** Uruchamia animacje otwarcia skrzynki. p moze byc null (komenda z konsoli). */
    public boolean startShow(Location loc, Player p, String tableName, String animOverride, Figure preview, boolean test) {
        Loot.Table t = tables.get(tableName);
        if (t == null || t.entries.isEmpty()) {
            if (p != null) p.sendMessage("§cTabela '" + tableName + "' jest pusta lub nie istnieje.");
            return false;
        }
        if (shows.size() >= getConfig().getInt("max-shows", 6)) {
            if (p != null) p.sendMessage("§cZa dużo animacji naraz, poczekaj chwilę.");
            return false;
        }
        if (p != null && !test && shows.stream().anyMatch(s -> p.getUniqueId().equals(s.playerId))) {
            p.sendMessage("§cMasz już otwieraną skrzynkę, poczekaj aż się skończy.");
            return false;
        }
        String anim = animOverride != null ? animOverride : t.anim;
        if (!CrateShow.ANIMS.contains(anim)) anim = CrateShow.ANIMS.get(new Random().nextInt(CrateShow.ANIMS.size()));
        shows.add(new CrateShow(this, loc, p, t, anim, preview, test));
        return true;
    }

    public void saveTables() {
        YamlConfiguration y = new YamlConfiguration();
        for (Loot.Table t : tables.values()) {
            String k = "tables." + t.name + ".";
            y.set(k + "rolls", t.rolls);
            y.set(k + "anim", t.anim);
            int i = 0;
            for (Loot.Entry e : t.entries) {
                String ek = k + "entries." + i++ + ".";
                y.set(ek + "type", e.type); y.set(ek + "weight", e.weight);
                y.set(ek + "mode", e.mode); y.set(ek + "command", e.command); y.set(ek + "label", e.label);
                if (e.item != null) y.set(ek + "item", e.item);
            }
        }
        try { y.save(new File(getDataFolder(), "crates.yml")); }
        catch (IOException ex) { getLogger().warning("Nie moge zapisac crates.yml: " + ex.getMessage()); }
    }

    private void loadTables() {
        File file = new File(getDataFolder(), "crates.yml");
        if (file.exists()) {
            YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
            ConfigurationSection ts = y.getConfigurationSection("tables");
            if (ts != null) for (String name : ts.getKeys(false)) {
                ConfigurationSection s = ts.getConfigurationSection(name);
                if (s == null) continue;
                Loot.Table t = new Loot.Table(name);
                t.rolls = Math.max(1, s.getInt("rolls", 1));
                t.anim = s.getString("anim", "random");
                ConfigurationSection es = s.getConfigurationSection("entries");
                if (es != null) {
                    List<String> keys = new ArrayList<>(es.getKeys(false));
                    keys.sort(Comparator.comparingInt(Integer::parseInt));
                    for (String k : keys) {
                        ConfigurationSection e = es.getConfigurationSection(k);
                        if (e == null) continue;
                        Loot.Entry en = new Loot.Entry();
                        en.type = e.getString("type", "item"); en.weight = Math.max(1, e.getInt("weight", 1));
                        en.mode = e.getString("mode", "console"); en.command = e.getString("command", ""); en.label = e.getString("label", "");
                        en.item = e.getItemStack("item");
                        t.entries.add(en);
                    }
                }
                tables.put(name, t);
            }
        }
        if (tables.isEmpty()) {
            Loot.Table t = new Loot.Table("default");
            Object[][] def = {{Material.DIAMOND, 3, 5}, {Material.GOLD_INGOT, 16, 15}, {Material.COOKIE, 16, 30}, {Material.GOLDEN_APPLE, 2, 10}};
            for (Object[] d : def) {
                Loot.Entry e = new Loot.Entry();
                e.item = new ItemStack((Material) d[0], (Integer) d[1]); e.weight = (Integer) d[2];
                t.entries.add(e);
            }
            tables.put("default", t);
            saveTables();
        }
    }

    public Figure spawn(FigureType type, Location loc) {
        Figure f = new Figure(this, nextId++, type, loc.clone());
        figures.put(f.id, f);
        f.ensure();
        save();
        return f;
    }

    public void remove(int id) {
        Figure f = figures.remove(id);
        if (f != null) f.removeEntities();
        save();
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("next", nextId);
        for (Figure g : figures.values()) {
            if (g.base.getWorld() == null) continue;
            String k = "g" + g.id + ".";
            y.set(k + "type", g.type.name());
            y.set(k + "world", g.base.getWorld().getName());
            y.set(k + "x", g.base.getX()); y.set(k + "y", g.base.getY()); y.set(k + "z", g.base.getZ());
            y.set(k + "yaw", g.yaw); y.set(k + "scale", g.scale); y.set(k + "lift", g.lift);
            y.set(k + "speed", g.speed); y.set(k + "spin", g.spin); y.set(k + "pitch", g.pitch); y.set(k + "roll", g.roll);
            y.set(k + "anim", g.anim); y.set(k + "gift", g.gift); y.set(k + "sack", g.sack); y.set(k + "track", g.track);
            y.set(k + "crate", g.crateTable); y.set(k + "push", g.push); y.set(k + "pushrange", g.pushRange); y.set(k + "cooldown", g.cooldownMs);
            y.set(k + "commands", new ArrayList<>(g.commands));
            for (Map.Entry<Integer, String> en : g.gifts.entrySet()) y.set(k + "gifts." + en.getKey(), en.getValue());
        }
        try { y.save(new File(getDataFolder(), "data.yml")); }
        catch (IOException ex) { getLogger().warning("Nie moge zapisac data.yml: " + ex.getMessage()); }
    }

    private void load() {
        File f = new File(getDataFolder(), "data.yml");
        if (!f.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        nextId = y.getInt("next", 1);
        for (String key : y.getKeys(false)) {
            if (!key.startsWith("g")) continue;
            ConfigurationSection s = y.getConfigurationSection(key);
            if (s == null) continue;
            World w = Bukkit.getWorld(s.getString("world", ""));
            if (w == null) continue;
            FigureType type;
            try { type = FigureType.valueOf(s.getString("type", "GRINCH")); } catch (IllegalArgumentException ex) { continue; }
            Figure g = new Figure(this, Integer.parseInt(key.substring(1)), type, new Location(w, s.getDouble("x"), s.getDouble("y"), s.getDouble("z")));
            g.yaw = s.getDouble("yaw"); g.scale = s.getDouble("scale", 1); g.lift = s.getDouble("lift");
            g.speed = s.getDouble("speed", 1); g.spin = s.getDouble("spin"); g.pitch = s.getDouble("pitch"); g.roll = s.getDouble("roll");
            g.anim = s.getString("anim", type.rig ? "idle" : "none");
            g.gift = s.getBoolean("gift", true); g.sack = s.getBoolean("sack", true); g.track = s.getBoolean("track");
            g.crateTable = s.getString("crate", "default"); g.push = s.getBoolean("push", true); g.pushRange = s.getDouble("pushrange", 0.5); g.cooldownMs = s.getLong("cooldown", 1000);
            g.commands.addAll(s.getStringList("commands"));
            ConfigurationSection gs = s.getConfigurationSection("gifts");
            if (gs != null) for (String slot : gs.getKeys(false)) {
                try { g.gifts.put(Integer.parseInt(slot), gs.getString(slot, "red")); } catch (NumberFormatException ignored) {}
            }
            figures.put(g.id, g);
        }
    }
}

package pl.outlawrp.horses;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.UUID;

public final class OutlawHorses extends JavaPlugin {
    private Database db;
    private HorseManager horses;
    private Stable stable;
    private Theft theft;
    private Riding riding;
    private SheriffHook sheriff;
    private Bags bags;
    private Parking parking;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        db = new Database(this);
        horses = new HorseManager(this);
        stable = new Stable(this);
        theft = new Theft(this);
        riding = new Riding(this);
        sheriff = new SheriffHook(this);
        bags = new Bags(this);
        parking = new Parking(this);
        getServer().getPluginManager().registerEvents(new Listeners(this), this);
        Commands commands = new Commands(this);
        for (String name : new String[]{"stajnia", "kon", "konie", "umiejetnosci"}) getCommand(name).setExecutor(commands);
        NpcHooks.register(this);
        if (getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) new PapiHook(this).register();
        getServer().getScheduler().runTaskTimer(this, riding::tick, 10L, 10L);
        getServer().getScheduler().runTaskTimer(this, theft::tick, 2L, 2L);
        getServer().getScheduler().runTaskTimer(this, stable::tick, 20L, 20L);
        getServer().getScheduler().runTaskTimer(this, riding::follow, 1L, 1L);
        getServer().getScheduler().runTaskTimer(this, () -> {
            parking.tick();
            sheriff.tick();
        }, 30L, 20L);
    }

    @Override
    public void onDisable() {
        if (stable != null) stable.shutdown();
        if (riding != null) riding.shutdown();
        if (parking != null) parking.clear();
        if (bags != null) bags.closeAll();
        if (horses != null) horses.rememberPositions();
        if (db != null) db.shutdown();
    }

    /** API dla innych pluginów, np. za kradzieże w masce. */
    public void addTheftLevel(UUID player, int levels) {
        Database.Profile p = db.profile(player);
        p.theftLevel = Math.max(1, Math.min(getConfig().getInt("theft.max-level", 20), p.theftLevel + levels));
        db.save(p);
    }

    public void addXp(org.bukkit.entity.Player player, int amount) {
        Database.Profile p = db.profile(player.getUniqueId());
        p.xp += amount;
        while (p.theftLevel < getConfig().getInt("theft.max-level", 20) && p.xp >= p.theftLevel * 100) {
            p.xp -= p.theftLevel * 100;
            p.theftLevel++;
            msg(player, "level-up", "level", String.valueOf(p.theftLevel));
        }
        db.save(p);
    }

    public static Component color(String s) {
        return LegacyComponentSerializer.legacyAmpersand().deserialize(s)
                .decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    public String raw(String key, String... pairs) {
        String s = getConfig().getString("messages." + key);
        if (s == null) s = key;
        for (int i = 0; i + 1 < pairs.length; i += 2) s = s.replace("%" + pairs[i] + "%", pairs[i + 1]);
        return s;
    }

    public void msg(CommandSender to, String key, String... pairs) {
        to.sendMessage(color(raw("prefix") + raw(key, pairs)));
    }

    public void console(String command) { Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command); }

    public Database db() { return db; }
    public HorseManager horses() { return horses; }
    public Stable stable() { return stable; }
    public Theft theft() { return theft; }
    public Riding riding() { return riding; }
    public SheriffHook sheriff() { return sheriff; }
    public Bags bags() { return bags; }
    public Parking parking() { return parking; }
}

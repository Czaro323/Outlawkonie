package pl.outlawrp.horses;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.*;

/** Współpraca z OutlawSheriff; bez niego działa na samych permisjach i własnych gwiazdkach. */
public final class SheriffHook {
    private final OutlawHorses plugin;
    private final Set<UUID> jailed = new HashSet<>();
    private final Set<UUID> seen = new HashSet<>();
    private final Map<String, Long> noticed = new HashMap<>();
    private final Map<UUID, Long> rewarded = new HashMap<>();

    public SheriffHook(OutlawHorses plugin) { this.plugin = plugin; }

    private boolean enabled() {
        return plugin.getConfig().getBoolean("integrations.outlaw_sheriff.enabled", true)
                && Bukkit.getPluginManager().isPluginEnabled("OutlawSheriff");
    }

    private Object playerData(Player p) throws ReflectiveOperationException {
        Plugin sheriff = Bukkit.getPluginManager().getPlugin("OutlawSheriff");
        Object data = sheriff.getClass().getMethod("data").invoke(sheriff);
        return data.getClass().getMethod("get", Player.class).invoke(data, p);
    }

    /** Własne gwiazdki gasną po jednej co kilka minut. */
    private int ownStars(Database.Profile profile) {
        long step = plugin.getConfig().getLong("wanted.minutes-per-star", 3) * 60_000;
        if (step <= 0) return profile.wanted;
        return (int) Math.max(0, profile.wanted - (System.currentTimeMillis() - profile.wantedAt) / step);
    }

    public int stars(Player p) {
        if (enabled()) {
            try {
                Object pd = playerData(p);
                return pd.getClass().getField("stars").getInt(pd);
            } catch (ReflectiveOperationException ex) {
                return ownStars(plugin.db().profile(p.getUniqueId()));
            }
        }
        return ownStars(plugin.db().profile(p.getUniqueId()));
    }

    /** kind: attempt, success, sell */
    public void wanted(Player p, String kind) {
        int stars = plugin.getConfig().getInt("integrations.outlaw_sheriff." + kind + "-stars", 1);
        var profile = plugin.db().profile(p.getUniqueId());
        profile.wanted = Math.min(5, ownStars(profile) + stars);
        profile.wantedAt = System.currentTimeMillis();
        plugin.db().save(profile);
        if (!enabled() || stars <= 0) return;
        for (String command : plugin.getConfig().getStringList("integrations.outlaw_sheriff.commands")) {
            plugin.console(command.replace("%player%", p.getName()).replace("%amount%", String.valueOf(stars)));
        }
    }

    public boolean isSheriff(Player p) {
        if (p.hasPermission("outlawhorses.sheriff")) return true;
        if (!enabled()) return false;
        try {
            Plugin sheriff = Bukkit.getPluginManager().getPlugin("OutlawSheriff");
            Object items = sheriff.getClass().getMethod("items").invoke(sheriff);
            return (boolean) items.getClass().getMethod("isSheriff", Player.class).invoke(items, p);
        } catch (ReflectiveOperationException ex) {
            return false;
        }
    }

    /** Co sekundę: podejrzani w pobliżu i nagrody za aresztowanie. */
    public void tick() {
        long now = System.currentTimeMillis();
        for (Player officer : Bukkit.getOnlinePlayers()) {
            if (!isSheriff(officer)) continue;
            for (Player other : officer.getWorld().getPlayers()) {
                if (other.equals(officer) || other.getLocation().distance(officer.getLocation()) > 10 || stars(other) <= 0) continue;
                String pair = officer.getUniqueId() + ":" + other.getUniqueId();
                if (noticed.getOrDefault(pair, 0L) > now) continue;
                noticed.put(pair, now + 90_000);
                plugin.msg(officer, "suspect-near");
            }
        }
        if (enabled()) rewards();
    }

    private void rewards() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            try {
                Object pd = playerData(p);
                boolean inJail = pd.getClass().getField("jailLeft").getInt(pd) > 0;
                boolean first = seen.add(p.getUniqueId());
                if (!inJail) {
                    jailed.remove(p.getUniqueId());
                    continue;
                }
                // nagroda tylko za świeży areszt, nie za ponowne wejście skazanego
                if (!jailed.add(p.getUniqueId()) || first) continue;
                List<?> records = (List<?>) pd.getClass().getField("records").get(pd);
                if (records.isEmpty()) continue;
                Object record = records.get(records.size() - 1);
                long date = (long) record.getClass().getMethod("date").invoke(record);
                int stars = (int) record.getClass().getMethod("stars").invoke(record);
                String by = String.valueOf(record.getClass().getMethod("by").invoke(record)).split(" \\(")[0];
                Player officer = Bukkit.getPlayerExact(by);
                if (officer == null || officer.equals(p) || stars <= 0 || System.currentTimeMillis() - date > 10_000
                        || rewarded.getOrDefault(p.getUniqueId(), 0L) > System.currentTimeMillis()) continue;
                int amount = stars * plugin.getConfig().getInt("wanted.money-per-star", 500);
                if (!Economy.give(officer, amount)) continue;
                rewarded.put(p.getUniqueId(), System.currentTimeMillis() + 30 * 60_000);
                plugin.msg(officer, "arrest-reward", "amount", String.valueOf(amount), "player", p.getName());
            } catch (ReflectiveOperationException ex) {
                return;
            }
        }
    }

    public void forget(UUID id) { seen.remove(id); }

    public void alert(Player thief, HorseData h, Location l) {
        Location origin = l.getWorld().getSpawnLocation();
        double dx = l.getX() - origin.getX();
        double dz = l.getZ() - origin.getZ();
        String direction = Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? "E" : "W") : (dz > 0 ? "S" : "N");
        String x = String.valueOf(Math.round(l.getX() / 50) * 50);
        String z = String.valueOf(Math.round(l.getZ() / 50) * 50);
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.equals(thief) || (!p.getUniqueId().equals(h.owner) && !isSheriff(p))) continue;
            plugin.msg(p, "alert", "breed", plugin.horses().breed(h, "name"),
                    "who", p.getUniqueId().equals(h.owner) ? "Twój koń" : "ktoś kręci się przy koniu",
                    "x", x, "z", z, "dir", direction);
        }
    }
}

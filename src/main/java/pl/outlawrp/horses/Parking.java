package pl.outlawrp.horses;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.entity.Horse;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;

import java.util.HashMap;
import java.util.Map;

/** Punkty parkingowe z hologramem. F = schowaj, Kucnij+F = wyciągnij. */
public final class Parking {
    private final OutlawHorses plugin;
    private final Map<String, TextDisplay> holograms = new HashMap<>();

    public Parking(OutlawHorses plugin) { this.plugin = plugin; }

    public boolean near(Location l) {
        for (String id : plugin.db().placeKeys("parking")) {
            Location p = plugin.db().place("parking." + id);
            if (p != null && p.getWorld().equals(l.getWorld()) && p.distanceSquared(l) <= 64) return true;
        }
        return false;
    }

    /** Co sekundę: hologramy i podpowiedzi. */
    public void tick() {
        var ids = plugin.db().placeKeys("parking");
        holograms.entrySet().removeIf(e -> {
            if (ids.contains(e.getKey()) && e.getValue().isValid()) return false;
            e.getValue().remove();
            return true;
        });
        for (String id : ids) {
            Location l = plugin.db().place("parking." + id);
            if (l == null || holograms.containsKey(id)
                    || !l.getWorld().isChunkLoaded(l.getBlockX() >> 4, l.getBlockZ() >> 4)) continue;
            holograms.put(id, l.getWorld().spawn(l.clone().add(0, 2.4, 0), TextDisplay.class, t -> {
                t.setPersistent(false);
                t.setBillboard(Display.Billboard.CENTER);
                t.text(OutlawHorses.color(plugin.raw("parking-hologram").replace("\\n", "\n")));
            }));
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (near(p.getLocation()) && p.getVehicle() == null) p.sendActionBar(OutlawHorses.color(plugin.raw("parking-hint")));
        }
    }

    /** Zwraca true, gdy klawisz F został obsłużony. */
    public boolean key(Player p) {
        if (!near(p.getLocation())) return false;
        if (p.isSneaking()) {
            plugin.stable().takeOut(p);
            return true;
        }
        HorseData h = p.getVehicle() instanceof Horse vehicle ? plugin.horses().dataOf(vehicle) : null;
        if (h == null) {
            double best = 36;
            for (HorseData other : plugin.db().horses()) {
                Horse horse = plugin.horses().entityOf(other);
                if (horse == null || !other.mayUse(p.getUniqueId()) || !horse.getWorld().equals(p.getWorld())) continue;
                double d = horse.getLocation().distanceSquared(p.getLocation());
                if (d < best) {
                    best = d;
                    h = other;
                }
            }
        }
        if (h == null) return false;
        plugin.stable().parkMenu(p, h);
        return true;
    }

    public void clear() {
        holograms.values().forEach(TextDisplay::remove);
        holograms.clear();
    }
}

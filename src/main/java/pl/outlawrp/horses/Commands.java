package pl.outlawrp.horses;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;

public final class Commands implements CommandExecutor {
    private final OutlawHorses plugin;

    public Commands(OutlawHorses plugin) { this.plugin = plugin; }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (cmd.getName().equals("umiejetnosci")) {
            Player p = a.length > 0 && s.hasPermission("outlawhorses.admin") ? Bukkit.getPlayerExact(a[0])
                    : s instanceof Player self ? self : null;
            if (p == null) return true;
            Database.Profile f = plugin.db().profile(p.getUniqueId());
            s.sendMessage(OutlawHorses.color("&6--- Umiejętności: " + p.getName() + " ---"));
            s.sendMessage(OutlawHorses.color("&7Kradzież koni: &eLVL " + f.theftLevel + " &7(XP " + f.xp + "/"
                    + f.theftLevel * 100 + ")"));
            s.sendMessage(OutlawHorses.color("&7Udane: &a" + f.stolen + " &7| Nieudane: &c" + f.failed));
            s.sendMessage(OutlawHorses.color("&7Gwiazdki: &6" + plugin.sheriff().stars(p)));
            return true;
        }
        if (cmd.getName().equals("konie")) {
            if (s instanceof Player p) {
                for (HorseData h : plugin.db().owned(p.getUniqueId())) {
                    s.sendMessage(OutlawHorses.color("&e" + h.name + " &7- " + plugin.horses().breed(h, "name")
                            + ", zaufanie " + (int) h.trust + "%, " + h.state));
                }
            }
            return true;
        }
        if (!s.hasPermission("outlawhorses.admin")) return true;
        if (cmd.getName().equals("kon")) {
            Player p = a.length > 1 ? Bukkit.getPlayerExact(a[1]) : s instanceof Player self ? self : null;
            if (p != null && a.length > 0 && a[0].equals("paser")) plugin.stable().fence(p);
            else if (p != null) plugin.stable().open(p);
            return true;
        }
        String sub = a.length == 0 ? "" : a[0];
        if (sub.equals("reload")) {
            plugin.reloadConfig();
        } else if (sub.equals("parking") && a.length > 2 && a[2].matches("[A-Za-z0-9_-]+")) {
            if (a[1].equals("add") && s instanceof Player p) plugin.db().setPlace("parking." + a[2], p.getLocation());
            else if (a[1].equals("remove")) plugin.db().setPlace("parking." + a[2], null);
            else return usage(s);
        } else if (sub.equals("bindnpc") && a.length > 2 && (a[1].equals("stajenny") || a[1].equals("paser"))) {
            plugin.db().setPlace("npc." + a[1], a[2]);
        } else if (sub.equals("setnpc") && a.length > 1 && s instanceof Player p
                && (a[1].equals("stajenny") || a[1].equals("paser"))) {
            Villager v = (Villager) p.getWorld().spawnEntity(p.getLocation(), EntityType.VILLAGER);
            v.setAI(false);
            v.setInvulnerable(true);
            v.setPersistent(true);
            v.setRemoveWhenFarAway(false);
            v.customName(OutlawHorses.color(a[1].equals("paser") ? "&8Paser koni" : "&6Stajenny"));
            v.getPersistentDataContainer().set(plugin.horses().itemKey, PersistentDataType.STRING, a[1]);
        } else if ((sub.equals("setstable") || sub.equals("setpreview")) && s instanceof Player p) {
            plugin.db().setPlace(sub.substring(3), p.getLocation());
        } else if (sub.equals("daj") && a.length > 2 && List.of("whistle", "treat", "sugar").contains(a[1])) {
            Player p = Bukkit.getPlayerExact(a[2]);
            if (p == null) return usage(s);
            p.getInventory().addItem(plugin.horses().item(a[1]));
        } else if (sub.equals("poziom") && a.length > 2) {
            Player p = Bukkit.getPlayerExact(a[1]);
            boolean number = a.length > 3 && a[3].matches("-?\\d{1,3}");
            if (p == null || (!a[2].equals("reset") && !number)) return usage(s);
            Database.Profile f = plugin.db().profile(p.getUniqueId());
            if (a[2].equals("reset")) {
                f.theftLevel = 1;
                f.xp = 0;
                f.stolen = 0;
                f.failed = 0;
                plugin.db().save(f);
            } else if (a[2].equals("add")) {
                plugin.addTheftLevel(p.getUniqueId(), Integer.parseInt(a[3]));
            } else if (a[2].equals("set")) {
                plugin.addTheftLevel(p.getUniqueId(), Integer.parseInt(a[3]) - f.theftLevel);
            } else return usage(s);
        } else if ((sub.equals("resetsmaczek") || sub.equals("respawn")) && a.length > 1) {
            Player p = Bukkit.getPlayerExact(a[1]);
            if (p == null) return usage(s);
            for (HorseData h : plugin.db().owned(p.getUniqueId())) {
                if (sub.equals("resetsmaczek")) {
                    h.lastTreat = 0;
                } else {
                    plugin.horses().despawn(h);
                    h.state = "STABLE";
                    h.thief = null;
                }
                plugin.db().save(h);
            }
        } else {
            return usage(s);
        }
        s.sendMessage(OutlawHorses.color("&aGotowe."));
        return true;
    }

    private boolean usage(CommandSender s) {
        s.sendMessage(OutlawHorses.color("&c/stajnia parking add|remove <id> | setstable | setpreview | setnpc | bindnpc"));
        s.sendMessage(OutlawHorses.color("&c/stajnia poziom <nick> set|add <n> | reset; daj whistle|treat|sugar <nick>"));
        s.sendMessage(OutlawHorses.color("&c/stajnia resetsmaczek|respawn <nick> | reload"));
        return true;
    }
}

package pl.outlawrp.horses;

import io.papermc.paper.entity.TeleportFlag;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Horse;
import org.bukkit.entity.Player;

import java.util.*;

/** Stamina, zaufanie, drugie miejsce w siodle, ucieczka i zrzucanie złodzieja. */
public final class Riding {
    private static final class Ride {
        final UUID horse;
        final BossBar bar = BossBar.bossBar(OutlawHorses.color("&eStamina"), 1f, BossBar.Color.GREEN, BossBar.Overlay.PROGRESS);
        double stamina;
        boolean tired;
        Location last;
        double distance;
        double bucked;
        Ride(UUID horse, double stamina, Location last) {
            this.horse = horse;
            this.stamina = stamina;
            this.last = last;
        }
    }

    private final OutlawHorses plugin;
    private final Map<UUID, Ride> rides = new HashMap<>();
    private final Map<UUID, Integer> near = new HashMap<>();
    /** koń -> siedzisko pasażera */
    private final Map<UUID, ArmorStand> seats = new HashMap<>();
    private int ticks;

    public Riding(OutlawHorses plugin) { this.plugin = plugin; }

    public void sit(Player p, Horse horse) {
        if (seats.containsKey(horse.getUniqueId())) return;
        ArmorStand seat = horse.getWorld().spawn(behind(horse), ArmorStand.class, a -> {
            a.setPersistent(false);
            a.setInvisible(true);
            a.setMarker(true);
            a.setGravity(false);
        });
        seat.addPassenger(p);
        seats.put(horse.getUniqueId(), seat);
    }

    public boolean hasSecondRider(Horse horse) { return seats.containsKey(horse.getUniqueId()); }

    public void removeSeat(Horse horse) {
        ArmorStand seat = seats.remove(horse.getUniqueId());
        if (seat != null) {
            seat.eject();
            seat.remove();
        }
    }

    private Location behind(Horse horse) {
        Location l = horse.getLocation();
        double yaw = Math.toRadians(horse.getBodyYaw());
        return l.add(Math.sin(yaw) * 0.6, 1.15, -Math.cos(yaw) * 0.6);
    }

    /** Co tick: siedzisko podąża za koniem. */
    public void follow() {
        for (var e : new ArrayList<>(seats.entrySet())) {
            var entity = Bukkit.getEntity(e.getKey());
            ArmorStand seat = e.getValue();
            if (!(entity instanceof Horse horse) || !seat.isValid() || seat.getPassengers().isEmpty()
                    || horse.getPassengers().isEmpty()) {
                seats.remove(e.getKey());
                seat.eject();
                seat.remove();
                continue;
            }
            seat.teleport(behind(horse), TeleportFlag.EntityState.RETAIN_PASSENGERS);
        }
    }

    /** Spłoszony koń odbiega na kilka sekund. */
    public void flee(Horse horse, Location from) {
        var away = horse.getLocation().toVector().subtract(from.toVector()).setY(0);
        if (away.lengthSquared() < 0.01) away.setX(1);
        Location target = horse.getLocation().add(away.normalize().multiply(14));
        target.setY(target.getWorld().getHighestBlockYAt(target) + 1);
        horse.setAware(true);
        horse.getPathfinder().moveTo(target, 1.6);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (horse.isValid()) {
                horse.getPathfinder().stopPathfinding();
                horse.setAware(false);
                HorseData h = plugin.horses().dataOf(horse);
                if (h != null) plugin.horses().remember(h, horse.getLocation());
            }
        }, 100L);
    }

    public void tick() {
        ticks++;
        for (Player p : Bukkit.getOnlinePlayers()) {
            HorseData h = p.getVehicle() == null ? null : plugin.horses().dataOf(p.getVehicle());
            if (h == null || !(p.getVehicle() instanceof Horse horse)) {
                stop(p);
                continue;
            }
            Ride r = rides.get(p.getUniqueId());
            if (r == null || !r.horse.equals(h.id)) {
                stop(p);
                r = new Ride(h.id, plugin.horses().maxStamina(h), horse.getLocation());
                rides.put(p.getUniqueId(), r);
                p.showBossBar(r.bar);
            }
            Location now = horse.getLocation();
            double moved = now.getWorld().equals(r.last.getWorld())
                    ? Math.hypot(now.getX() - r.last.getX(), now.getZ() - r.last.getZ()) : 0;
            r.last = now;
            double max = plugin.horses().maxStamina(h);
            // galop męczy, stęp regeneruje wolniej niż postój
            double change = moved > 2.5 && !r.tired ? -0.5 : moved > 0.3 ? 0.35 : 1.0;
            r.stamina = Math.max(0, Math.min(max, r.stamina + change));
            if (r.stamina <= 0) r.tired = true;
            if (r.stamina >= max * 0.3) r.tired = false;
            double weak = h.weakUntil > System.currentTimeMillis() ? 0.75 : 1;
            horse.getAttribute(Attribute.MOVEMENT_SPEED)
                    .setBaseValue(plugin.horses().stat(h.breed, "speed") * weak * (r.tired ? 0.45 : 1));
            horse.getAttribute(Attribute.JUMP_STRENGTH).setBaseValue(plugin.horses().stat(h.breed, "jump") * weak);
            r.bar.progress((float) (r.stamina / max));
            r.bar.color(r.tired ? BossBar.Color.RED : BossBar.Color.GREEN);

            if (h.mayUse(p.getUniqueId())) {
                r.distance += Math.min(moved, 15);
                double step = plugin.getConfig().getDouble("trust.ride-blocks-per-point", 300);
                if (r.distance >= step && h.owner.equals(p.getUniqueId())) {
                    r.distance -= step;
                    trust(h, 1);
                }
            } else if (h.trust >= 100) {
                r.bucked += moved;
                if (r.bucked >= plugin.getConfig().getDouble("theft.buck-every-blocks", 8)) {
                    r.bucked = 0;
                    horse.eject();
                    plugin.msg(p, "bucked");
                }
            }
        }
        if (ticks % 2 == 0) nearby();
        if (ticks % 60 == 0) plugin.horses().rememberPositions();
    }

    private void nearby() {
        int needed = plugin.getConfig().getInt("trust.near-seconds-per-point", 120);
        for (HorseData h : plugin.db().horses()) {
            Player owner = Bukkit.getPlayer(h.owner);
            Horse horse = owner == null ? null : plugin.horses().entityOf(h);
            if (horse == null || !horse.getWorld().equals(owner.getWorld())
                    || horse.getLocation().distance(owner.getLocation()) > 5) continue;
            if (near.merge(h.id, 1, Integer::sum) >= needed) {
                near.put(h.id, 0);
                trust(h, 1);
            }
        }
    }

    public void trust(HorseData h, double amount) {
        h.trust = Math.min(100, h.trust + amount);
        plugin.db().save(h);
    }

    public void stop(Player p) {
        Ride r = rides.remove(p.getUniqueId());
        if (r != null) p.hideBossBar(r.bar);
    }

    public void shutdown() {
        seats.values().forEach(s -> {
            s.eject();
            s.remove();
        });
        seats.clear();
    }
}

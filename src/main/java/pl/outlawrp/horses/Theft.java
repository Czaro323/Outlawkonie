package pl.outlawrp.horses;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Horse;
import org.bukkit.entity.Player;

import java.util.*;

/** Trzy losowe minigry: pasek (kucnij), sekwencja i uspokajanie konia. */
public final class Theft {
    private static final class Attempt {
        final UUID horse;
        final int game;
        final int needed;
        final int width;
        final List<Integer> order = new ArrayList<>();
        int cursor;
        int step = 1;
        int goal;
        int hits;
        int ticks;
        Attempt(UUID horse, int game, int needed, int width) {
            this.horse = horse;
            this.game = game;
            this.needed = needed;
            this.width = width;
        }
    }

    private final OutlawHorses plugin;
    private final Map<UUID, Attempt> attempts = new HashMap<>();
    private final Map<UUID, Long> cooldown = new HashMap<>();
    private final Random random = new Random();

    public Theft(OutlawHorses plugin) { this.plugin = plugin; }

    public void start(Player p, HorseData h) {
        if (attempts.containsKey(p.getUniqueId()) || h.mayUse(p.getUniqueId())) return;
        Horse horse = plugin.horses().entityOf(h);
        if (horse == null || !h.state.equals("WORLD") || !horse.getPassengers().isEmpty()
                || attempts.values().stream().anyMatch(a -> a.horse.equals(h.id))) return;
        if (cooldown.getOrDefault(p.getUniqueId(), 0L) > System.currentTimeMillis()) {
            plugin.msg(p, "theft-wait");
            return;
        }
        int need = (int) plugin.horses().stat(h.breed, "theft-level");
        if (plugin.db().profile(p.getUniqueId()).theftLevel < need) {
            plugin.msg(p, "theft-level", "need", String.valueOf(need));
            return;
        }
        HorseTheftAttemptEvent event = new HorseTheftAttemptEvent(p, h);
        Bukkit.getPluginManager().callEvent(event);
        if (event.isCancelled()) return;
        var hand = p.getInventory().getItemInMainHand();
        if (!plugin.horses().isItem(hand, "sugar")) return;
        hand.setAmount(hand.getAmount() - 1);
        cooldown.put(p.getUniqueId(), System.currentTimeMillis()
                + plugin.getConfig().getLong("theft.cooldown-seconds", 120) * 1000);
        plugin.sheriff().wanted(p, "attempt");
        if (h.trust >= 100 && plugin.getConfig().getBoolean("theft.loyal-blocks-theft")) {
            plugin.msg(p, "theft-loyal");
            fail(p, h);
            return;
        }
        // kostka osłabia konia
        h.weakUntil = System.currentTimeMillis() + plugin.getConfig().getLong("theft.weak-minutes", 10) * 60_000;
        plugin.db().save(h);
        int hits = Math.min(6, 3 + need / 3);
        int width = Math.max(2, 6 - need / 3 - (h.trust >= 100 ? 2 : 0));
        Attempt a = new Attempt(h.id, random.nextInt(3), hits, width);
        attempts.put(p.getUniqueId(), a);
        if (a.game == 0) {
            a.goal = random.nextInt(20 - width);
            plugin.msg(p, "theft-start");
        } else if (a.game == 1) {
            sequence(p, a);
        } else {
            calm(p, a);
        }
    }

    private void sequence(Player p, Attempt a) {
        Menu m = new Menu("&8Odwiąż węzeł: klikaj 1, 2, 3...");
        List<Integer> slots = new ArrayList<>();
        for (int i = 0; i < 45; i++) slots.add(i);
        Collections.shuffle(slots, random);
        for (int i = 0; i < a.needed + 2; i++) a.order.add(slots.get(i));
        for (int i = 0; i < a.order.size(); i++) {
            int index = i;
            ItemCount.set(m, a.order.get(i), i + 1, x -> {
                Attempt now = attempts.get(x.getUniqueId());
                if (now != a) return;
                if (now.hits != index) {
                    lose(x, a);
                    return;
                }
                x.playSound(x.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 1f, 1f + index * 0.1f);
                if (++now.hits >= a.order.size()) win(x, a);
            });
        }
        p.openInventory(m.getInventory());
    }

    private void calm(Player p, Attempt a) {
        Menu m = new Menu("&8Uspokój konia: klikaj marchewkę");
        int slot = random.nextInt(54);
        m.set(slot, Material.GOLDEN_CARROT, "&eTutaj! &7" + a.hits + "/" + (a.needed + 3), x -> {
            Attempt now = attempts.get(x.getUniqueId());
            if (now != a) return;
            x.playSound(x.getLocation(), Sound.ENTITY_HORSE_EAT, 1f, 1f);
            now.ticks = 0; // nowy limit czasu
            if (++now.hits >= a.needed + 3) win(x, a);
            else calm(x, a);
        });
        p.openInventory(m.getInventory());
    }

    public void tick() {
        for (var e : new ArrayList<>(attempts.entrySet())) {
            Player p = Bukkit.getPlayer(e.getKey());
            Attempt a = e.getValue();
            HorseData h = plugin.db().horse(a.horse);
            Horse horse = h == null ? null : plugin.horses().entityOf(h);
            if (p == null) {
                attempts.remove(e.getKey());
                continue;
            }
            // co 2 ticki: pasek 20 s, węzeł 10 s, marchewka 2,5 s na kliknięcie
            int limit = a.game == 0 ? 200 : a.game == 1 ? 100 : 25;
            if (horse == null || !h.state.equals("WORLD") || !horse.getWorld().equals(p.getWorld())
                    || horse.getLocation().distance(p.getLocation()) > 4 || ++a.ticks > limit) {
                lose(p, a);
                continue;
            }
            if (a.game != 0) continue;
            a.cursor += a.step;
            if (a.cursor >= 19 || a.cursor <= 0) a.step = -a.step;
            StringBuilder bar = new StringBuilder();
            for (int i = 0; i < 20; i++) {
                bar.append(i == a.cursor ? "&f|" : i >= a.goal && i < a.goal + a.width ? "&a|" : "&8|");
            }
            p.sendActionBar(OutlawHorses.color(bar + " &7" + a.hits + "/" + a.needed));
        }
    }

    public void sneak(Player p) {
        Attempt a = attempts.get(p.getUniqueId());
        if (a == null || a.game != 0) return;
        if (a.cursor >= a.goal - 1 && a.cursor <= a.goal + a.width) {
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 1f, 1.5f);
            if (++a.hits >= a.needed) win(p, a);
            else a.goal = random.nextInt(20 - a.width);
        } else lose(p, a);
    }

    /** Zamknięcie okna minigry = porażka. */
    public void closed(Player p) {
        Attempt a = attempts.get(p.getUniqueId());
        if (a == null || a.game == 0) return;
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (attempts.get(p.getUniqueId()) == a && !(p.getOpenInventory().getTopInventory().getHolder() instanceof Menu)) {
                lose(p, a);
            }
        });
    }

    private void lose(Player p, Attempt a) {
        if (attempts.remove(p.getUniqueId()) != a) return;
        if (a.game != 0) p.closeInventory();
        HorseData h = plugin.db().horse(a.horse);
        if (h != null) fail(p, h);
    }

    private void win(Player p, Attempt a) {
        if (attempts.remove(p.getUniqueId()) != a) return;
        if (a.game != 0) p.closeInventory();
        HorseData h = plugin.db().horse(a.horse);
        if (h == null || !h.state.equals("WORLD")) return;
        h.state = "STOLEN";
        h.thief = p.getUniqueId();
        h.stolenAt = System.currentTimeMillis();
        h.salePrice = 0;
        plugin.db().save(h);
        Database.Profile profile = plugin.db().profile(p.getUniqueId());
        profile.stolen++;
        plugin.addXp(p, (int) plugin.horses().stat(h.breed, "theft-level") * 25);
        plugin.sheriff().wanted(p, "success");
        plugin.msg(p, "theft-ok");
        Player owner = Bukkit.getPlayer(h.owner);
        if (owner != null) plugin.msg(owner, "stolen-owner", "name", h.name);
        Bukkit.getPluginManager().callEvent(new HorseStolenEvent(p, h));
    }

    private void fail(Player p, HorseData h) {
        plugin.msg(p, "theft-fail");
        plugin.db().profile(p.getUniqueId()).failed++;
        plugin.addXp(p, 5);
        h.weakUntil = 0;
        Horse horse = plugin.horses().entityOf(h);
        if (horse != null) {
            horse.getWorld().playSound(horse.getLocation(), Sound.ENTITY_HORSE_ANGRY, 1f, 1f);
            plugin.riding().flee(horse, p.getLocation());
        }
        plugin.sheriff().alert(p, h, p.getLocation());
    }

    public void cancel(UUID player) { attempts.remove(player); }

    public void expire() {
        long max = plugin.getConfig().getLong("theft.stolen-hours", 24) * 3_600_000L;
        for (HorseData h : plugin.db().horses()) {
            if (h.state.equals("STOLEN") && System.currentTimeMillis() - h.stolenAt > max) {
                plugin.horses().despawn(h);
                h.state = "STABLE";
                h.thief = null;
                plugin.db().save(h);
            }
        }
    }
}

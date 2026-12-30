package pl.outlawrp.horses;

import org.bukkit.*;
import org.bukkit.entity.Horse;
import org.bukkit.entity.Player;

import java.util.*;

/** Menu stajennego i pasera oraz wszystkie transakcje. */
public final class Stable {
    private record Demo(UUID player, Horse horse, long end, boolean ride, Location back) {}

    private final OutlawHorses plugin;
    private final Map<UUID, Demo> demos = new HashMap<>();
    private final Map<UUID, UUID> naming = new HashMap<>();
    private final Map<UUID, UUID> pricing = new HashMap<>();

    public Stable(OutlawHorses plugin) { this.plugin = plugin; }

    private int price(String key) { return plugin.getConfig().getInt("prices." + key); }

    private Set<String> keys(String section) {
        var s = plugin.getConfig().getConfigurationSection(section);
        return s == null ? Set.of() : s.getKeys(false);
    }

    private boolean pay(Player p, int amount) {
        if (Economy.take(p, amount)) return true;
        plugin.msg(p, "no-money");
        return false;
    }

    public void open(Player p) {
        Menu m = new Menu("&8Stajnia");
        int slot = 0;
        for (String breed : keys("breeds")) {
            String path = "breeds." + breed + ".";
            var c = plugin.getConfig();
            m.set(slot++, Material.HORSE_SPAWN_EGG, "&e" + c.getString(path + "name"), x -> offer(x, breed),
                    "&7Klasa: &f" + c.getString(path + "rarity"), "&7Cena: &a" + c.getInt(path + "price") + "$",
                    "&7Prędkość: &f" + Math.round(c.getDouble(path + "speed") * 100),
                    "&7Skok: &f" + Math.round(c.getDouble(path + "jump") * 100),
                    "&7Stamina: &f" + c.getInt(path + "stamina") + " s");
        }
        m.set(45, Material.SADDLE, "&6Moje konie", this::myHorses, "&7Wygląd, stajnia, sprzedaż");
        m.set(51, Material.GOLD_INGOT, "&eTarg koni", this::market, "&7Konie wystawione przez graczy");
        m.set(47, Material.GOAT_HORN, "&eKup gwizdek &7(" + price("whistle") + "$)", x -> buyItem(x, "whistle"));
        m.set(49, Material.APPLE, "&aKup smaczek &7(" + price("treat") + "$)", x -> buyItem(x, "treat"));
        m.set(53, Material.RECOVERY_COMPASS, "&cOdzyskaj konia", this::lost, "&7Cena: " + price("buyback") + "$");
        p.openInventory(m.getInventory());
    }

    private void offer(Player p, String breed) {
        Menu m = new Menu("&8" + plugin.getConfig().getString("breeds." + breed + ".name"));
        int price = plugin.getConfig().getInt("breeds." + breed + ".price");
        m.set(20, Material.SPYGLASS, "&ePodgląd", x -> demo(x, breed, false));
        m.set(22, Material.LEAD, "&bJazda próbna", x -> demo(x, breed, true));
        m.set(24, Material.EMERALD, "&aKup za " + price + "$", x -> buy(x, breed));
        m.set(49, Material.ARROW, "&7Wróć", this::open);
        p.openInventory(m.getInventory());
    }

    private void buy(Player p, String breed) {
        p.closeInventory();
        if (plugin.db().owned(p.getUniqueId()).size() >= plugin.getConfig().getInt("limits.horses-per-player", 3)) {
            plugin.msg(p, "limit");
            return;
        }
        if (!pay(p, plugin.getConfig().getInt("breeds." + breed + ".price"))) return;
        HorseData h = new HorseData();
        h.id = UUID.randomUUID();
        h.owner = p.getUniqueId();
        h.breed = breed;
        h.color = plugin.getConfig().getString("breeds." + breed + ".color", "BROWN");
        h.name = plugin.getConfig().getString("breeds." + breed + ".name");
        plugin.db().save(h);
        plugin.msg(p, "bought", "name", h.name);
    }

    private void buyItem(Player p, String type) {
        if (p.getInventory().firstEmpty() < 0 || !pay(p, price(type))) return;
        p.getInventory().addItem(plugin.horses().item(type));
    }

    private void demo(Player p, String breed, boolean ride) {
        p.closeInventory();
        endDemo(p.getUniqueId());
        Location at = plugin.db().place("preview");
        if (at == null || ride) at = plugin.horses().safeSpot(p);
        if (at == null) {
            plugin.msg(p, "no-space");
            return;
        }
        HorseData sample = new HorseData();
        sample.breed = breed;
        sample.color = plugin.getConfig().getString("breeds." + breed + ".color", "BROWN");
        sample.name = plugin.getConfig().getString("breeds." + breed + ".name");
        Horse horse = plugin.horses().create(at, sample, false);
        if (!ride) {
            horse.setAI(false);
            horse.setVisibleByDefault(false);
            p.showEntity(plugin, horse);
        }
        long seconds = plugin.getConfig().getLong(ride ? "limits.testride-seconds" : "limits.preview-seconds", 30);
        demos.put(p.getUniqueId(), new Demo(p.getUniqueId(), horse, System.currentTimeMillis() + seconds * 1000,
                ride, p.getLocation()));
        if (ride) horse.addPassenger(p);
    }

    public boolean isDemo(org.bukkit.entity.Entity e) {
        return demos.values().stream().anyMatch(d -> d.horse().equals(e));
    }

    public boolean mayRideDemo(Player p, org.bukkit.entity.Entity e) {
        Demo d = demos.get(p.getUniqueId());
        return d != null && d.ride() && d.horse().equals(e);
    }

    public void endDemo(UUID player) {
        Demo d = demos.remove(player);
        if (d == null) return;
        d.horse().eject();
        d.horse().remove();
        Player p = Bukkit.getPlayer(player);
        if (p != null && d.ride()) {
            p.teleport(d.back()); // wraca pod NPC
            plugin.msg(p, "testride-end");
        }
    }

    public void tick() {
        double radius = plugin.getConfig().getDouble("limits.testride-radius", 40);
        for (Demo d : new ArrayList<>(demos.values())) {
            Player p = Bukkit.getPlayer(d.player());
            if (p == null || System.currentTimeMillis() > d.end() || !d.horse().isValid()
                    || (d.ride() && !d.horse().getPassengers().contains(p))) {
                endDemo(d.player());
                continue;
            }
            Location home = plugin.db().place("stable");
            if (d.ride() && home != null && home.getWorld().equals(p.getWorld())
                    && home.distance(d.horse().getLocation()) > radius) endDemo(d.player());
        }
        plugin.theft().expire();
    }

    public void shutdown() {
        new ArrayList<>(demos.keySet()).forEach(this::endDemo);
    }

    private void myHorses(Player p) {
        Menu m = new Menu("&8Moje konie");
        int slot = 0;
        for (HorseData h : plugin.db().owned(p.getUniqueId())) {
            if (h.state.equals("LOST") || slot >= 45) continue;
            m.set(slot++, Material.SADDLE, "&e" + h.name, x -> manage(x, h.id), "&7" + plugin.horses().breed(h, "name"),
                    "&7Zaufanie: &a" + (int) h.trust + "%",
                    h.state.equals("STABLE") ? "&7W stajni" : h.state.equals("STOLEN") ? "&cSkradziony" : "&aW świecie");
        }
        m.set(49, Material.ARROW, "&7Wróć", this::open);
        p.openInventory(m.getInventory());
    }

    private boolean nearStable(Player p, Horse horse) {
        Location home = plugin.db().place("stable");
        if (horse == null) return false;
        return plugin.parking().near(horse.getLocation()) || (home != null && horse.getWorld().equals(home.getWorld())
                && horse.getLocation().distance(home) <= 12);
    }

    private void manage(Player p, UUID id) {
        HorseData h = plugin.db().horse(id);
        if (h == null || !h.owner.equals(p.getUniqueId()) || h.state.equals("LOST")) return;
        Menu m = new Menu("&8" + h.name);
        m.set(10, Material.BROWN_DYE, "&eMaść: " + h.color + " &7(" + price("recolor") + "$)",
                x -> change(x, id, price("recolor"), d -> d.color = next(d.color, colors())));
        m.set(11, Material.WHITE_DYE, "&eWzór: " + h.style + " &7(" + price("restyle") + "$)",
                x -> change(x, id, price("restyle"), d -> d.style = next(d.style, styles())));
        int slot = 18;
        for (String key : keys("saddles")) {
            int cost = plugin.getConfig().getInt("saddles." + key + ".price");
            m.set(slot++, Material.SADDLE, "&6" + plugin.getConfig().getString("saddles." + key + ".name"),
                    x -> {
                        HorseData d = plugin.db().horse(id);
                        // nie można zmniejszyć juków, gdy coś by przepadło
                        if (d != null && d.bags.stream().anyMatch(v ->
                                Integer.parseInt(v.split(":")[0]) >= plugin.bags().capacity(key))) {
                            plugin.msg(x, "bags-full");
                        } else change(x, id, cost, edit -> edit.saddle = key);
                    }, "&7" + cost + "$", "&7Juki: " + plugin.bags().capacity(key) + " miejsc",
                    plugin.getConfig().getBoolean("saddles." + key + ".double") ? "&bDla dwóch osób" : "&8Jedna osoba",
                    "&7Stamina +" + plugin.getConfig().getInt("saddles." + key + ".stamina"));
        }
        slot = 27;
        for (String key : keys("blankets")) {
            int cost = plugin.getConfig().getInt("blankets." + key + ".price");
            m.set(slot++, Material.RED_CARPET, "&c" + plugin.getConfig().getString("blankets." + key + ".name"),
                    x -> change(x, id, cost, d -> d.blanket = key), "&7" + cost + "$");
        }
        slot = 36;
        for (String key : keys("manes")) {
            int cost = plugin.getConfig().getInt("manes." + key + ".price");
            m.set(slot++, Material.STRING, "&fGrzywa: " + plugin.getConfig().getString("manes." + key + ".name"),
                    x -> change(x, id, cost, d -> d.mane = key), "&7" + cost + "$");
        }
        m.set(14, Material.NAME_TAG, "&bZmień imię &7(" + price("rename") + "$)", x -> {
            x.closeInventory();
            naming.put(x.getUniqueId(), id);
            plugin.msg(x, "name-prompt");
        });
        if (h.state.equals("WORLD")) {
            m.set(16, Material.HAY_BLOCK, "&aOdstaw do stajni", x -> store(x, id));
        }
        m.set(12, Material.PLAYER_HEAD, "&dUdostępnij", x -> share(x, id), "&7Osób: " + h.shared.size());
        m.set(45, Material.EMERALD, "&aSprzedaj stajennemu", x -> sellToNpc(x, id), "&7Zapłata: " + npcValue(h) + "$",
                "&cBez odwrotu");
        m.set(53, Material.GOLD_INGOT, h.salePrice > 0 ? "&cZdejmij z targu" : "&eWystaw na targ", x -> {
            x.closeInventory();
            HorseData d = plugin.db().horse(id);
            if (d == null || !d.owner.equals(x.getUniqueId())) return;
            if (d.salePrice > 0) {
                d.salePrice = 0;
                plugin.db().save(d);
                plugin.msg(x, "market-removed");
            } else {
                pricing.put(x.getUniqueId(), id);
                plugin.msg(x, "price-prompt");
            }
        }, h.salePrice > 0 ? "&7Cena: " + h.salePrice + "$" : "&7Cenę wpiszesz na czacie");
        m.set(49, Material.ARROW, "&7Wróć", this::myHorses);
        p.openInventory(m.getInventory());
    }

    private static List<String> colors() {
        return Arrays.stream(Horse.Color.values()).map(Enum::name).toList();
    }

    private static List<String> styles() {
        return Arrays.stream(Horse.Style.values()).map(Enum::name).toList();
    }

    private static String next(String current, List<String> all) {
        return all.get((all.indexOf(current) + 1) % all.size());
    }

    private void change(Player p, UUID id, int cost, java.util.function.Consumer<HorseData> edit) {
        HorseData h = plugin.db().horse(id);
        if (h == null || !h.owner.equals(p.getUniqueId()) || h.state.equals("LOST") || h.state.equals("STOLEN")) return;
        if (!pay(p, cost)) return;
        edit.accept(h);
        plugin.db().save(h);
        Horse horse = plugin.horses().entityOf(h);
        if (horse != null) plugin.horses().appearance(horse, h);
        manage(p, id);
    }

    private void store(Player p, UUID id) {
        p.closeInventory();
        HorseData h = plugin.db().horse(id);
        if (h == null || !h.owner.equals(p.getUniqueId()) || !h.state.equals("WORLD")) return;
        Horse horse = plugin.horses().entityOf(h);
        // koń z niezaładowanego chunka też nie jest przy stajni
        if (horse == null || !nearStable(p, horse)) {
            plugin.msg(p, "too-far");
            return;
        }
        if (!horse.getPassengers().isEmpty()) {
            plugin.msg(p, "occupied");
            return;
        }
        plugin.horses().despawn(h);
        h.state = "STABLE";
        plugin.db().save(h);
        plugin.msg(p, "stored");
    }

    public boolean isNaming(UUID id) { return naming.containsKey(id) || pricing.containsKey(id); }

    public void cancelNaming(UUID id) {
        naming.remove(id);
        pricing.remove(id);
    }

    public void name(Player p, String text) {
        UUID sale = pricing.remove(p.getUniqueId());
        if (sale != null) {
            HorseData d = plugin.db().horse(sale);
            if (d != null && d.owner.equals(p.getUniqueId()) && text.matches("\\d{1,7}") && Integer.parseInt(text) > 0) {
                d.salePrice = Integer.parseInt(text);
                plugin.db().save(d);
                plugin.msg(p, "market-added", "amount", text);
            }
            return;
        }
        UUID id = naming.remove(p.getUniqueId());
        HorseData h = id == null ? null : plugin.db().horse(id);
        String name = text.replaceAll("[^\\p{L}0-9 '-]", "").trim();
        if (h == null || text.equalsIgnoreCase("anuluj") || name.isEmpty() || name.length() > 20) return;
        if (!h.owner.equals(p.getUniqueId()) || !pay(p, price("rename"))) return;
        h.name = name;
        plugin.db().save(h);
        Horse horse = plugin.horses().entityOf(h);
        if (horse != null) plugin.horses().appearance(horse, h);
        plugin.msg(p, "named", "name", name);
    }

    public void whistle(Player p) {
        List<HorseData> mine = plugin.db().horses().stream()
                .filter(h -> h.mayUse(p.getUniqueId()) && (h.state.equals("WORLD") || h.state.equals("STABLE"))).toList();
        if (mine.isEmpty()) {
            plugin.msg(p, "no-horse");
        } else if (mine.size() == 1) {
            call(p, mine.get(0).id);
        } else {
            Menu m = new Menu("&8Którego konia wołasz?");
            int slot = 0;
            for (HorseData h : mine) m.set(slot++, Material.SADDLE, "&e" + h.name, x -> call(x, h.id));
            p.openInventory(m.getInventory());
        }
    }

    private void call(Player p, UUID id) {
        p.closeInventory();
        HorseData h = plugin.db().horse(id);
        if (h == null || !h.mayUse(p.getUniqueId()) || (!h.state.equals("WORLD") && !h.state.equals("STABLE"))) return;
        Horse there = plugin.horses().entityOf(h);
        // nie zabieraj konia komuś spod siodła
        if (there != null && !there.getPassengers().isEmpty()) {
            plugin.msg(p, "occupied");
            return;
        }
        Location spot = plugin.horses().safeSpot(p);
        if (spot == null) {
            plugin.msg(p, "no-space");
            return;
        }
        plugin.horses().spawn(h, spot);
        p.playSound(p.getLocation(), Sound.ITEM_GOAT_HORN_SOUND_0, 1f, 1.4f);
        plugin.msg(p, "whistled");
    }

    private int npcValue(HorseData h) {
        double percent = plugin.getConfig().getDouble("prices.npc-buy-percent", 40) / 100;
        return (int) (plugin.getConfig().getInt("breeds." + h.breed + ".price") * percent);
    }

    /** Koń przy stajennym: własny, nieskradziony, z pustymi jukami. */
    private boolean sellable(Player p, HorseData h) {
        if (h == null || !h.owner.equals(p.getUniqueId()) || h.state.equals("LOST") || h.state.equals("STOLEN")) return false;
        if (!h.bags.isEmpty()) {
            plugin.msg(p, "bags-full");
            return false;
        }
        return true;
    }

    private void sellToNpc(Player p, UUID id) {
        p.closeInventory();
        HorseData h = plugin.db().horse(id);
        if (!sellable(p, h)) return;
        int amount = npcValue(h);
        if (!Economy.give(p, amount)) return;
        plugin.horses().despawn(h);
        plugin.db().delete(h);
        plugin.msg(p, "horse-sold", "amount", String.valueOf(amount));
    }

    private void market(Player p) {
        Menu m = new Menu("&8Targ koni");
        int slot = 0;
        for (HorseData h : plugin.db().horses()) {
            if (slot >= 45 || h.salePrice <= 0 || h.owner.equals(p.getUniqueId())) continue;
            m.set(slot++, Material.SADDLE, "&e" + h.name, x -> buyFrom(x, h.id), "&7" + plugin.horses().breed(h, "name"),
                    "&7Zaufanie: " + (int) h.trust + "%",
                    "&7Sprzedaje: " + Bukkit.getOfflinePlayer(h.owner).getName(), "&aCena: " + h.salePrice + "$");
        }
        m.set(49, Material.ARROW, "&7Wróć", this::open);
        p.openInventory(m.getInventory());
    }

    private void buyFrom(Player p, UUID id) {
        p.closeInventory();
        HorseData h = plugin.db().horse(id);
        if (h == null || h.salePrice <= 0 || h.owner.equals(p.getUniqueId())
                || h.state.equals("LOST") || h.state.equals("STOLEN") || !h.bags.isEmpty()) return;
        if (plugin.db().owned(p.getUniqueId()).size() >= plugin.getConfig().getInt("limits.horses-per-player", 3)) {
            plugin.msg(p, "limit");
            return;
        }
        int amount = h.salePrice;
        if (!pay(p, amount)) return;
        Economy.give(Bukkit.getOfflinePlayer(h.owner), amount);
        plugin.horses().despawn(h);
        h.owner = p.getUniqueId();
        h.shared.clear();
        h.salePrice = 0;
        h.trust = 0;
        h.state = "STABLE";
        plugin.db().save(h);
        plugin.msg(p, "bought", "name", h.name);
    }

    private void share(Player p, UUID id) {
        HorseData h = plugin.db().horse(id);
        if (h == null || !h.owner.equals(p.getUniqueId())) return;
        Menu m = new Menu("&8Udostępnij: " + h.name);
        int slot = 0;
        for (Player other : Bukkit.getOnlinePlayers()) {
            if (other.equals(p) || slot >= 45) continue;
            UUID target = other.getUniqueId();
            boolean has = h.shared.contains(target);
            m.set(slot++, Material.PLAYER_HEAD, (has ? "&a" : "&7") + other.getName(), x -> {
                HorseData d = plugin.db().horse(id);
                if (d == null || !d.owner.equals(x.getUniqueId())) return;
                if (!d.shared.remove(target)) d.shared.add(target);
                plugin.db().save(d);
                share(x, id);
            }, has ? "&cKliknij, aby odebrać" : "&aKliknij, aby udostępnić");
        }
        m.set(49, Material.ARROW, "&7Wróć", x -> manage(x, id));
        p.openInventory(m.getInventory());
    }

    public void parkMenu(Player p, HorseData h) {
        if (!h.mayUse(p.getUniqueId())) return;
        Menu m = new Menu("&8Parking: " + h.name);
        m.set(20, Material.HAY_BLOCK, "&aSchowaj konia", x -> park(x, h.id));
        m.set(22, Material.CHEST, "&6Juki", x -> {
            HorseData d = plugin.db().horse(h.id);
            x.closeInventory();
            if (d != null && d.mayUse(x.getUniqueId())) plugin.bags().open(x, d);
        });
        if (h.owner.equals(p.getUniqueId())) m.set(24, Material.PLAYER_HEAD, "&dUdostępnij", x -> share(x, h.id));
        p.openInventory(m.getInventory());
    }

    private void park(Player p, UUID id) {
        p.closeInventory();
        HorseData h = plugin.db().horse(id);
        if (h == null || !h.mayUse(p.getUniqueId()) || !h.state.equals("WORLD")) return;
        Horse horse = plugin.horses().entityOf(h);
        if (horse == null || !plugin.parking().near(horse.getLocation())) {
            plugin.msg(p, "too-far");
            return;
        }
        // jeździec sam może zsiąść przy chowaniu, ale nie może siedzieć nikt inny
        if (horse.getPassengers().contains(p)) p.leaveVehicle();
        if (!horse.getPassengers().isEmpty() || plugin.riding().hasSecondRider(horse)) {
            plugin.msg(p, "occupied");
            return;
        }
        plugin.horses().despawn(h);
        h.state = "STABLE";
        plugin.db().save(h);
        plugin.msg(p, "stored");
    }

    public void takeOut(Player p) {
        Menu m = new Menu("&8Wyciągnij konia");
        int slot = 0;
        for (HorseData h : plugin.db().horses()) {
            if (slot >= 45 || !h.mayUse(p.getUniqueId()) || !h.state.equals("STABLE")) continue;
            m.set(slot++, Material.SADDLE, "&e" + h.name, x -> call(x, h.id), "&7" + plugin.horses().breed(h, "name"));
        }
        if (slot == 0) plugin.msg(p, "no-horse");
        else p.openInventory(m.getInventory());
    }

    public void stats(Player p, HorseData h) {
        Menu m = new Menu("&8" + h.name);
        String owner = Bukkit.getOfflinePlayer(h.owner).getName();
        m.set(22, Material.SADDLE, "&e" + h.name, null, "&7Rasa: &f" + plugin.horses().breed(h, "name"),
                "&7Właściciel: &f" + owner,
                "&7Prędkość: &f" + Math.round(plugin.horses().stat(h.breed, "speed") * 100),
                "&7Skok: &f" + Math.round(plugin.horses().stat(h.breed, "jump") * 100),
                "&7Stamina: &f" + (int) plugin.horses().maxStamina(h) + " s",
                "&7Zaufanie: &a" + (int) h.trust + "%");
        if (h.mayUse(p.getUniqueId()) || p.getUniqueId().equals(h.thief)) {
            m.set(31, Material.CHEST, "&6Otwórz juki", x -> {
                x.closeInventory();
                HorseData d = plugin.db().horse(h.id);
                Horse horse = d == null ? null : plugin.horses().entityOf(d);
                if (horse != null && horse.getWorld().equals(x.getWorld())
                        && horse.getLocation().distance(x.getLocation()) <= 6
                        && (d.mayUse(x.getUniqueId()) || x.getUniqueId().equals(d.thief))) plugin.bags().open(x, d);
            });
        }
        p.openInventory(m.getInventory());
    }

    private void lost(Player p) {
        Menu m = new Menu("&8Utracone konie");
        int slot = 0;
        for (HorseData h : plugin.db().owned(p.getUniqueId())) {
            if (!h.state.equals("LOST") || slot >= 45) continue;
            m.set(slot++, Material.RECOVERY_COMPASS, "&c" + h.name, x -> {
                x.closeInventory();
                HorseData d = plugin.db().horse(h.id);
                if (d == null || !d.state.equals("LOST") || !pay(x, price("buyback"))) return;
                d.state = "STABLE";
                plugin.db().save(d);
                plugin.msg(x, "recovered", "name", d.name);
            }, "&7Odkup za " + price("buyback") + "$");
        }
        m.set(49, Material.ARROW, "&7Wróć", this::open);
        p.openInventory(m.getInventory());
    }

    public void fence(Player p) {
        Menu m = new Menu("&8Paser koni");
        int slot = 0;
        for (HorseData h : plugin.db().horses()) {
            Horse horse = plugin.horses().entityOf(h);
            if (slot >= 45 || !h.state.equals("STOLEN") || !p.getUniqueId().equals(h.thief)
                    || horse == null || !horse.getWorld().equals(p.getWorld())
                    || horse.getLocation().distance(p.getLocation()) > 12) continue;
            m.set(slot++, Material.GOLD_INGOT, "&6Sprzedaj: " + h.name, x -> sell(x, h.id), "&7Zapłata: " + value(h) + "$");
        }
        m.set(49, Material.SUGAR, "&dNasenna kostka cukru &7(" + price("sugar") + "$)", x -> buyItem(x, "sugar"));
        if (slot == 0) m.set(22, Material.BARRIER, "&7Przyprowadź tu skradzionego konia", null);
        p.openInventory(m.getInventory());
    }

    private int value(HorseData h) {
        double percent = plugin.getConfig().getDouble("theft.fence-percent", 65) / 100;
        return (int) (plugin.getConfig().getInt("breeds." + h.breed + ".price") * percent * (1 + h.trust / 400));
    }

    private void sell(Player p, UUID id) {
        p.closeInventory();
        HorseData h = plugin.db().horse(id);
        if (h == null || !h.state.equals("STOLEN") || !p.getUniqueId().equals(h.thief)) return;
        Horse horse = plugin.horses().entityOf(h);
        if (horse == null || !horse.getWorld().equals(p.getWorld()) || horse.getLocation().distance(p.getLocation()) > 12) return;
        int amount = value(h);
        if (!Economy.give(p, amount)) return;
        Location at = horse.getLocation();
        plugin.horses().despawn(h);
        h.state = "LOST";
        h.thief = null;
        h.shared.clear();
        h.salePrice = 0;
        plugin.db().save(h);
        plugin.msg(p, "fence-sold", "amount", String.valueOf(amount));
        plugin.sheriff().wanted(p, "sell");
        plugin.sheriff().alert(p, h, at);
        Bukkit.getPluginManager().callEvent(new HorseSoldToFenceEvent(p, h, amount));
    }
}

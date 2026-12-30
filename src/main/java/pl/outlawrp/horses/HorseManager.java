package pl.outlawrp.horses;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.entity.AbstractHorse;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Horse;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;
import java.util.UUID;

public final class HorseManager {
    private final OutlawHorses plugin;
    public final NamespacedKey horseKey;
    public final NamespacedKey itemKey;

    public HorseManager(OutlawHorses plugin) {
        this.plugin = plugin;
        horseKey = new NamespacedKey(plugin, "horse");
        itemKey = new NamespacedKey(plugin, "item");
    }

    public String breed(HorseData h, String field) {
        return plugin.getConfig().getString("breeds." + h.breed + "." + field, "");
    }

    public double stat(String breed, String field) {
        return plugin.getConfig().getDouble("breeds." + breed + "." + field);
    }

    public double maxStamina(HorseData h) {
        return Math.max(5, stat(h.breed, "stamina") + plugin.getConfig().getDouble("saddles." + h.saddle + ".stamina"));
    }

    /** Przedmiot własny: whistle albo treat. */
    public ItemStack item(String type) {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        String name = switch (type) {
            case "whistle" -> "&6Gwizdek na konia";
            case "sugar" -> "&dNasenna kostka cukru";
            default -> "&aSmaczek dla konia";
        };
        String hint = switch (type) {
            case "whistle" -> "&7PPM: przywołaj konia";
            case "sugar" -> "&7PPM na cudzym koniu: kradzież";
            default -> "&7PPM na swoim koniu";
        };
        meta.displayName(OutlawHorses.color(name));
        meta.lore(List.of(OutlawHorses.color(hint)));
        meta.setItemModel(new NamespacedKey("outlawhorses", switch (type) {
            case "whistle" -> "whistle";
            case "sugar" -> "sleep_sugar";
            default -> "horse_treat";
        }));
        meta.setMaxStackSize(type.equals("whistle") ? 1 : 16);
        meta.getPersistentDataContainer().set(itemKey, PersistentDataType.STRING, type);
        item.setItemMeta(meta);
        return item;
    }

    public boolean isItem(ItemStack item, String type) {
        return item != null && item.hasItemMeta()
                && type.equals(item.getItemMeta().getPersistentDataContainer().get(itemKey, PersistentDataType.STRING));
    }

    /** Siodło lub derka z własnym wyglądem na koniu (equipment asset z paczki). */
    private ItemStack gear(Material material, EquipmentSlot slot, String asset) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        var equippable = meta.getEquippable();
        equippable.setSlot(slot);
        equippable.setModel(new NamespacedKey("outlawhorses", asset));
        meta.setEquippable(equippable);
        item.setItemMeta(meta);
        return item;
    }

    public void appearance(Horse horse, HorseData h) {
        horse.setColor(Horse.Color.valueOf(h.color));
        horse.setStyle(Horse.Style.valueOf(h.style));
        horse.getInventory().setSaddle(gear(Material.SADDLE, EquipmentSlot.SADDLE, "saddle_" + h.saddle));
        horse.getInventory().setArmor(h.blanket.equals("none") && h.mane.equals("natural") ? null
                : gear(Material.LEATHER_HORSE_ARMOR, EquipmentSlot.BODY, "body_" + h.blanket + "_" + h.mane));
        horse.customName(OutlawHorses.color("&e" + h.name));
    }

    private void stats(Horse horse, String breed) {
        horse.getAttribute(Attribute.MOVEMENT_SPEED).setBaseValue(stat(breed, "speed"));
        horse.getAttribute(Attribute.JUMP_STRENGTH).setBaseValue(stat(breed, "jump"));
        horse.getAttribute(Attribute.MAX_HEALTH).setBaseValue(30);
        horse.setHealth(30);
    }

    /** Koń tymczasowy lub właściwy - bez zapisu. */
    public Horse create(Location at, HorseData h, boolean persistent) {
        return at.getWorld().spawn(at, Horse.class, horse -> {
            horse.setAdult();
            horse.setTamed(true);
            horse.setAware(false); // nie łazi sam
            horse.setPersistent(persistent);
            horse.setRemoveWhenFarAway(false);
            stats(horse, h.breed);
            appearance(horse, h);
        });
    }

    public Horse entityOf(HorseData h) {
        if (h.entity == null) return null;
        Entity e = Bukkit.getEntity(h.entity);
        return e instanceof Horse horse && horse.isValid() ? horse : null;
    }

    public HorseData dataOf(Entity e) {
        if (!(e instanceof AbstractHorse)) return null;
        String id = e.getPersistentDataContainer().get(horseKey, PersistentDataType.STRING);
        return id == null ? null : plugin.db().horse(UUID.fromString(id));
    }

    public void spawn(HorseData h, Location at) {
        despawn(h);
        Horse horse = create(at, h, true);
        horse.getPersistentDataContainer().set(horseKey, PersistentDataType.STRING, h.id.toString());
        h.entity = horse.getUniqueId();
        if (h.state.equals("STABLE")) h.state = "WORLD";
        horse.setInvulnerable(false);
        remember(h, at);
        String command = plugin.getConfig().getString("integrations.npc-model-command", "");
        String model = breed(h, "model_id");
        if (!command.isEmpty() && !model.isEmpty()) {
            plugin.console(command.replace("%uuid%", horse.getUniqueId().toString()).replace("%model%", model));
        }
    }

    /** Encja w niezaładowanym chunku zostanie usunięta przy wczytaniu (inny UUID). */
    public void despawn(HorseData h) {
        Horse old = entityOf(h);
        plugin.bags().close(h.id);
        if (old != null) {
            plugin.riding().removeSeat(old);
            old.eject();
            old.remove();
        }
        h.entity = null;
    }

    /** Usuwa nieaktualne kopie koni po wczytaniu chunka. */
    public void validate(Entity e) {
        if (!e.getPersistentDataContainer().has(horseKey, PersistentDataType.STRING)) return;
        HorseData h = dataOf(e);
        if (h == null || !e.getUniqueId().equals(h.entity) || h.state.equals("STABLE") || h.state.equals("LOST")) e.remove();
    }

    public void remember(HorseData h, Location l) {
        h.world = l.getWorld().getName();
        h.x = l.getX();
        h.y = l.getY();
        h.z = l.getZ();
        plugin.db().save(h);
    }

    public void rememberPositions() {
        for (HorseData h : plugin.db().horses()) {
            Horse horse = entityOf(h);
            if (horse != null) remember(h, horse.getLocation());
        }
    }

    private boolean fits(Block ground) {
        for (int dx = 0; dx < 2; dx++) {
            for (int dz = 0; dz < 2; dz++) {
                Block floor = ground.getRelative(dx, 0, dz);
                Material m = floor.getType();
                if (!m.isSolid() || m == Material.MAGMA_BLOCK || m == Material.CACTUS || m == Material.CAMPFIRE) return false;
                for (int dy = 1; dy <= 2; dy++) {
                    Block air = floor.getRelative(0, dy, 0);
                    if (!air.isPassable() || air.isLiquid() || air.getType() == Material.FIRE) return false;
                }
                // otwarte niebo nad miejscem
                if (floor.getWorld().getHighestBlockYAt(floor.getX(), floor.getZ(), HeightMap.MOTION_BLOCKING) > floor.getY()) return false;
            }
        }
        return true;
    }

    /** Miejsce 2x2x2 na solidnym podłożu ok. 3 kratki od gracza. */
    public Location safeSpot(Player p) {
        Location base = p.getLocation();
        for (int radius : new int[]{3, 4, 2, 5}) {
            for (int step = 0; step < 16; step++) {
                double angle = Math.PI * 2 * step / 16;
                int x = base.getBlockX() + (int) Math.round(Math.cos(angle) * radius);
                int z = base.getBlockZ() + (int) Math.round(Math.sin(angle) * radius);
                for (int dy : new int[]{0, -1, 1, -2, 2}) {
                    Block ground = base.getWorld().getBlockAt(x, base.getBlockY() - 1 + dy, z);
                    if (fits(ground)) return ground.getLocation().add(1, 1, 1);
                }
            }
        }
        return null;
    }
}

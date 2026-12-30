package pl.outlawrp.horses;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.*;

/** Juki konia. Tylko jeden podgląd naraz, zapis przy zamknięciu. */
public final class Bags {
    public static final class Holder implements InventoryHolder {
        final UUID horse;
        Inventory inventory;
        Holder(UUID horse) { this.horse = horse; }
        @Override public Inventory getInventory() { return inventory; }
    }

    private final OutlawHorses plugin;
    private final Map<UUID, Holder> open = new HashMap<>();

    public Bags(OutlawHorses plugin) { this.plugin = plugin; }

    public int capacity(String saddle) {
        int slots = plugin.getConfig().getInt("saddles." + saddle + ".slots", 9);
        return Math.max(9, Math.min(54, slots / 9 * 9));
    }

    public void open(Player p, HorseData h) {
        if (open.containsKey(h.id)) {
            plugin.msg(p, "bags-busy");
            return;
        }
        Holder holder = new Holder(h.id);
        holder.inventory = Bukkit.createInventory(holder, capacity(h.saddle), OutlawHorses.color("&8Juki: " + h.name));
        for (Map.Entry<Integer, ItemStack> e : items(h).entrySet()) {
            if (e.getKey() < holder.inventory.getSize()) holder.inventory.setItem(e.getKey(), e.getValue());
        }
        open.put(h.id, holder);
        p.openInventory(holder.inventory);
    }

    private Map<Integer, ItemStack> items(HorseData h) {
        Map<Integer, ItemStack> out = new TreeMap<>();
        for (String entry : h.bags) {
            String[] parts = entry.split(":", 2);
            out.put(Integer.parseInt(parts[0]), ItemStack.deserializeBytes(Base64.getDecoder().decode(parts[1])));
        }
        return out;
    }

    public void save(Holder holder) {
        HorseData h = plugin.db().horse(holder.horse);
        if (h == null || open.get(holder.horse) != holder) return;
        open.remove(holder.horse);
        h.bags = new ArrayList<>();
        ItemStack[] contents = holder.inventory.getContents();
        for (int i = 0; i < contents.length; i++) {
            if (contents[i] != null && !contents[i].getType().isAir()) {
                h.bags.add(i + ":" + Base64.getEncoder().encodeToString(contents[i].serializeAsBytes()));
            }
        }
        plugin.db().save(h);
    }

    public void close(UUID horse) {
        Holder holder = open.get(horse);
        if (holder == null) return;
        save(holder);
        for (HumanEntity viewer : new ArrayList<>(holder.inventory.getViewers())) viewer.closeInventory();
    }

    public void closeAll() {
        for (UUID id : new ArrayList<>(open.keySet())) close(id);
    }

    public void drop(HorseData h, Location at) {
        close(h.id);
        items(h).values().forEach(item -> at.getWorld().dropItemNaturally(at, item));
        h.bags = new ArrayList<>();
        plugin.db().save(h);
    }
}

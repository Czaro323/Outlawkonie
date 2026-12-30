package pl.outlawrp.horses;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

public final class Menu implements InventoryHolder {
    private final Inventory inventory;
    private final Map<Integer, Consumer<Player>> actions = new HashMap<>();

    public Menu(String title) {
        inventory = Bukkit.createInventory(this, 54, OutlawHorses.color(title));
    }

    public void set(int slot, Material material, String name, Consumer<Player> action, String... lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(OutlawHorses.color(name));
        meta.lore(Arrays.stream(lore).map(OutlawHorses::color).toList());
        item.setItemMeta(meta);
        inventory.setItem(slot, item);
        if (action != null) actions.put(slot, action);
    }

    public void click(Player p, int slot) {
        Consumer<Player> action = actions.get(slot);
        if (action != null) action.accept(p);
    }

    @Override
    public Inventory getInventory() { return inventory; }
}

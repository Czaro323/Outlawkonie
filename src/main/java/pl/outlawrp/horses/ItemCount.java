package pl.outlawrp.horses;

import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.function.Consumer;

/** Numerowane pole w menu (liczba widoczna jako ilość przedmiotu). */
final class ItemCount {
    private ItemCount() {}

    static void set(Menu menu, int slot, int number, Consumer<Player> action) {
        menu.set(slot, Material.STRING, "&eWęzeł " + number, action);
        var item = menu.getInventory().getItem(slot);
        if (item != null) item.setAmount(number);
    }
}

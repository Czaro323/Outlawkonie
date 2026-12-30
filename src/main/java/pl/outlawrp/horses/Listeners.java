package pl.outlawrp.horses;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.entity.AbstractHorse;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Horse;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.PlayerLeashEntityEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.*;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

public final class Listeners implements Listener {
    private final OutlawHorses plugin;

    public Listeners(OutlawHorses plugin) { this.plugin = plugin; }

    @EventHandler(priority = EventPriority.HIGH)
    public void interact(PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        Entity clicked = e.getRightClicked();
        // szeryf: Shift+PPM pokazuje gwiazdki (także zero)
        if (clicked instanceof Player target && p.isSneaking() && plugin.sheriff().isSheriff(p)) {
            int stars = plugin.sheriff().stars(target);
            plugin.msg(p, "stars-check", "player", target.getName(),
                    "stars", "★".repeat(Math.max(0, stars)) + "&8" + "★".repeat(Math.max(0, 5 - stars)));
            return;
        }
        String npc = clicked.getPersistentDataContainer().get(plugin.horses().itemKey, PersistentDataType.STRING);
        if (npc != null) {
            e.setCancelled(true);
            if (npc.equals("paser")) plugin.stable().fence(p);
            else plugin.stable().open(p);
            return;
        }
        if (plugin.stable().isDemo(clicked)) {
            if (!plugin.stable().mayRideDemo(p, clicked)) e.setCancelled(true);
            return;
        }
        HorseData h = plugin.horses().dataOf(clicked);
        if (h == null || !(clicked instanceof Horse horse)) return;
        ItemStack hand = p.getInventory().getItemInMainHand();
        boolean allowed = h.mayUse(p.getUniqueId());
        // lina: zwykłe przywiązanie własnego konia
        if (hand.getType() == Material.LEAD && allowed) return;
        if (horse.isLeashed() && allowed && p.isSneaking()) return;
        e.setCancelled(true);
        if (p.isSneaking()) {
            plugin.stable().stats(p, h);
        } else if (plugin.horses().isItem(hand, "treat")) {
            if (!allowed) plugin.msg(p, "not-yours");
            else feed(p, h, hand);
        } else if (!allowed && plugin.horses().isItem(hand, "sugar")) {
            plugin.theft().start(p, h);
        } else if (!horse.getPassengers().isEmpty()) {
            if (plugin.getConfig().getBoolean("saddles." + h.saddle + ".double") && !horse.getPassengers().contains(p)) {
                plugin.riding().sit(p, horse);
            }
        } else if (allowed) {
            if (h.state.equals("STOLEN")) {
                h.state = "WORLD";
                h.thief = null;
                plugin.db().save(h);
                plugin.msg(p, "recovered", "name", h.name);
            }
            horse.addPassenger(p);
        } else if (h.state.equals("STOLEN") && p.getUniqueId().equals(h.thief)) {
            horse.addPassenger(p);
        } else {
            plugin.msg(p, "not-yours");
        }
    }

    private void feed(Player p, HorseData h, ItemStack hand) {
        long wait = plugin.getConfig().getLong("trust.treat-cooldown-minutes", 60) * 60_000;
        if (System.currentTimeMillis() - h.lastTreat < wait) {
            plugin.msg(p, "treat-wait");
            return;
        }
        h.lastTreat = System.currentTimeMillis();
        hand.setAmount(hand.getAmount() - 1);
        plugin.riding().trust(h, plugin.getConfig().getDouble("trust.treat", 5));
        plugin.msg(p, "treat-ok", "trust", String.valueOf((int) h.trust));
    }

    @EventHandler
    public void use(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND
                || (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK)) return;
        if (plugin.horses().isItem(e.getItem(), "whistle")) {
            e.setCancelled(true);
            plugin.stable().whistle(e.getPlayer());
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void swap(PlayerSwapHandItemsEvent e) {
        if (plugin.parking().key(e.getPlayer())) e.setCancelled(true);
    }

    /** Nikt nie wsiądzie na cudzego konia innym sposobem. */
    @EventHandler
    public void mount(EntityMountEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        HorseData h = plugin.horses().dataOf(e.getMount());
        if (h == null) return;
        if (!h.mayUse(p.getUniqueId()) && !(h.state.equals("STOLEN") && p.getUniqueId().equals(h.thief))) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void sneak(PlayerToggleSneakEvent e) {
        if (e.isSneaking()) plugin.theft().sneak(e.getPlayer());
    }

    /** Zamiast zwykłego ekwipunku konia otwierają się juki; siodła nie da się zdjąć. */
    @EventHandler
    public void open(InventoryOpenEvent e) {
        if (!(e.getInventory().getHolder() instanceof AbstractHorse horse)) return;
        if (plugin.stable().isDemo(horse)) {
            e.setCancelled(true);
            return;
        }
        HorseData h = plugin.horses().dataOf(horse);
        if (h == null) return;
        e.setCancelled(true);
        if (e.getPlayer() instanceof Player p && (h.mayUse(p.getUniqueId()) || p.getUniqueId().equals(h.thief))) {
            plugin.getServer().getScheduler().runTask(plugin, () -> plugin.bags().open(p, h));
        }
    }

    @EventHandler
    public void click(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Menu menu)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() == e.getInventory() && e.getWhoClicked() instanceof Player p) {
            int slot = e.getRawSlot();
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (p.getOpenInventory().getTopInventory().getHolder() == menu) menu.click(p, slot);
            });
        }
    }

    @EventHandler
    public void drag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Menu) e.setCancelled(true);
    }

    @EventHandler
    public void close(InventoryCloseEvent e) {
        if (e.getInventory().getHolder() instanceof Bags.Holder holder) plugin.bags().save(holder);
        else if (e.getInventory().getHolder() instanceof Menu && e.getPlayer() instanceof Player p) plugin.theft().closed(p);
    }

    @EventHandler
    public void damage(EntityDamageEvent e) {
        if (plugin.stable().isDemo(e.getEntity())) e.setCancelled(true);
    }

    @EventHandler
    public void death(EntityDeathEvent e) {
        HorseData h = plugin.horses().dataOf(e.getEntity());
        if (h == null || !(e.getEntity() instanceof Horse horse)) return;
        e.getDrops().clear();
        e.setDroppedExp(0);
        plugin.riding().removeSeat(horse);
        plugin.bags().drop(h, horse.getLocation());
        h.state = "LOST";
        h.entity = null;
        h.thief = null;
        h.salePrice = 0;
        plugin.db().save(h);
        Player owner = plugin.getServer().getPlayer(h.owner);
        if (owner != null) plugin.msg(owner, "horse-died", "name", h.name);
    }

    @EventHandler
    public void leash(PlayerLeashEntityEvent e) {
        HorseData h = plugin.horses().dataOf(e.getEntity());
        if (h != null && !h.mayUse(e.getPlayer().getUniqueId())) e.setCancelled(true);
    }

    @EventHandler
    public void load(EntitiesLoadEvent e) {
        e.getEntities().forEach(plugin.horses()::validate);
    }

    @EventHandler
    public void chat(AsyncChatEvent e) {
        Player p = e.getPlayer();
        if (!plugin.stable().isNaming(p.getUniqueId())) return;
        e.setCancelled(true);
        String text = PlainTextComponentSerializer.plainText().serialize(e.message());
        plugin.getServer().getScheduler().runTask(plugin, () -> plugin.stable().name(p, text));
    }

    @EventHandler
    public void quit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        HorseData h = p.getVehicle() == null ? null : plugin.horses().dataOf(p.getVehicle());
        if (h != null) plugin.horses().remember(h, p.getVehicle().getLocation());
        if (p.getVehicle() != null) p.leaveVehicle();
        plugin.stable().endDemo(p.getUniqueId());
        plugin.stable().cancelNaming(p.getUniqueId());
        plugin.theft().cancel(p.getUniqueId());
        plugin.riding().stop(p);
        plugin.sheriff().forget(p.getUniqueId());
    }
}

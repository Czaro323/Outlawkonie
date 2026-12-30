package pl.outlawrp.horses;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

import java.util.logging.Level;

/** Kliknięcia NPC z FancyNpcs i Citizens - bez zależności przy budowaniu. */
public final class NpcHooks {
    private NpcHooks() {}

    public static void register(OutlawHorses plugin) {
        hook(plugin, "FancyNpcs", "de.oliver.fancynpcs.api.events.NpcInteractEvent", event -> {
            Player p = (Player) call(event, "getPlayer");
            Object data = call(call(event, "getNpc"), "getData");
            open(plugin, p, String.valueOf(call(data, "getName")));
        });
        hook(plugin, "Citizens", "net.citizensnpcs.api.event.NPCRightClickEvent", event -> {
            Player p = (Player) call(event, "getClicker");
            Object npc = call(event, "getNPC");
            open(plugin, p, String.valueOf(call(npc, "getId")));
        });
    }

    private interface Handler {
        void handle(Event event) throws ReflectiveOperationException;
    }

    private static Object call(Object target, String method) throws ReflectiveOperationException {
        return target.getClass().getMethod(method).invoke(target);
    }

    private static void open(OutlawHorses plugin, Player p, String id) {
        // zdarzenie może przyjść spoza głównego wątku
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (id.equalsIgnoreCase(plugin.db().placeText("npc.stajenny"))) plugin.stable().open(p);
            else if (id.equalsIgnoreCase(plugin.db().placeText("npc.paser"))) plugin.stable().fence(p);
        });
    }

    private static void hook(OutlawHorses plugin, String name, String className, Handler handler) {
        Plugin other = Bukkit.getPluginManager().getPlugin(name);
        if (other == null) return;
        try {
            Class<? extends Event> type = Class.forName(className, true, other.getClass().getClassLoader())
                    .asSubclass(Event.class);
            Bukkit.getPluginManager().registerEvent(type, new Listener() {}, EventPriority.NORMAL, (listener, event) -> {
                if (!type.isInstance(event)) return;
                try {
                    handler.handle(event);
                } catch (ReflectiveOperationException ex) {
                    plugin.getLogger().log(Level.WARNING, "Błąd integracji " + name, ex);
                }
            }, plugin);
        } catch (ClassNotFoundException ex) {
            plugin.getLogger().log(Level.WARNING, "Brak eventu " + name, ex);
        }
    }
}

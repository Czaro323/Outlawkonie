package pl.outlawrp.horses;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

public final class HorseStolenEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();
    private final Player player;
    private final HorseData horse;

    public HorseStolenEvent(Player player, HorseData horse) {
        this.player = player;
        this.horse = horse;
    }

    public Player getPlayer() { return player; }
    public HorseData getHorse() { return horse; }
    @Override public HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}

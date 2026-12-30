package pl.outlawrp.horses;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

public final class HorseSoldToFenceEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();
    private final Player player;
    private final HorseData horse;
    private final int amount;

    public int getAmount() { return amount; }

    public HorseSoldToFenceEvent(Player player, HorseData horse, int amount) {
        this.player = player;
        this.horse = horse;
        this.amount = amount;
    }

    public Player getPlayer() { return player; }
    public HorseData getHorse() { return horse; }
    @Override public HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}

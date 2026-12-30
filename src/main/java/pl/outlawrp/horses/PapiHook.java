package pl.outlawrp.horses;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

public final class PapiHook extends PlaceholderExpansion {
    private final OutlawHorses plugin;

    public PapiHook(OutlawHorses plugin) { this.plugin = plugin; }

    @Override public String getIdentifier() { return "outlawhorses"; }
    @Override public String getAuthor() { return "OutlawRP"; }
    @Override public String getVersion() { return "1.0.0"; }
    @Override public boolean persist() { return true; }

    @Override
    public String onRequest(OfflinePlayer p, String params) {
        if (p == null) return "";
        return switch (params) {
            case "theftlevel" -> String.valueOf(plugin.db().profile(p.getUniqueId()).theftLevel);
            case "wanted" -> String.valueOf(plugin.db().profile(p.getUniqueId()).wanted);
            case "horses" -> String.valueOf(plugin.db().owned(p.getUniqueId()).size());
            default -> null;
        };
    }
}

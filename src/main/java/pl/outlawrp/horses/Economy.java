package pl.outlawrp.horses;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.util.logging.Level;

/** Vault przez refleksję - brak zależności przy budowaniu. */
public final class Economy {
    private Economy() {}

    private static boolean transaction(String method, OfflinePlayer p, double amount) {
        if (amount <= 0) return true;
        try {
            Plugin vault = Bukkit.getPluginManager().getPlugin("Vault");
            if (vault == null) return false;
            Class<?> type = Class.forName("net.milkbowl.vault.economy.Economy", true, vault.getClass().getClassLoader());
            RegisteredServiceProvider<?> provider = Bukkit.getServicesManager().getRegistration(type);
            if (provider == null) return false;
            Object response = type.getMethod(method, OfflinePlayer.class, double.class)
                    .invoke(provider.getProvider(), p, amount);
            return (boolean) response.getClass().getMethod("transactionSuccess").invoke(response);
        } catch (Exception ex) {
            Bukkit.getLogger().log(Level.WARNING, "[OutlawHorses] Błąd ekonomii", ex);
            return false;
        }
    }

    public static boolean take(OfflinePlayer p, double amount) { return transaction("withdrawPlayer", p, amount); }

    public static boolean give(OfflinePlayer p, double amount) { return transaction("depositPlayer", p, amount); }
}

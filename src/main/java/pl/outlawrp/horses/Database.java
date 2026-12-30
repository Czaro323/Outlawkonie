package pl.outlawrp.horses;

import org.bukkit.Location;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.logging.Level;

/** Wszystko w pamięci; zapisy w jednym wątku w tle. */
public final class Database {
    public static final class Profile {
        public final UUID id;
        public int theftLevel = 1;
        public int wanted;
        public long wantedAt;
        public int xp;
        public int stolen;
        public int failed;
        public Profile(UUID id) { this.id = id; }
    }

    private final OutlawHorses plugin;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Connection connection;
    private final Map<UUID, HorseData> horses = new ConcurrentHashMap<>();
    private final Map<UUID, Profile> profiles = new ConcurrentHashMap<>();
    private final File placesFile;
    private final YamlConfiguration places;

    public Database(OutlawHorses plugin) {
        this.plugin = plugin;
        plugin.getDataFolder().mkdirs();
        placesFile = new File(plugin.getDataFolder(), "places.yml");
        places = YamlConfiguration.loadConfiguration(placesFile);
        try {
            Class.forName("org.sqlite.JDBC");
            connection = DriverManager.getConnection("jdbc:sqlite:" + new File(plugin.getDataFolder(), "horses.db").getAbsolutePath());
            try (Statement s = connection.createStatement()) {
                s.executeUpdate("CREATE TABLE IF NOT EXISTS horses (id TEXT PRIMARY KEY, data TEXT)");
                s.executeUpdate("CREATE TABLE IF NOT EXISTS skills (id TEXT PRIMARY KEY, theft INT, wanted INT, "
                        + "wantedAt INTEGER, xp INT, stolen INT, failed INT)");
                try (ResultSet r = s.executeQuery("SELECT data FROM horses")) {
                    while (r.next()) {
                        HorseData h = read(r.getString(1));
                        horses.put(h.id, h);
                    }
                }
                try (ResultSet r = s.executeQuery("SELECT id, theft, wanted, wantedAt, xp, stolen, failed FROM skills")) {
                    while (r.next()) {
                        Profile p = new Profile(UUID.fromString(r.getString(1)));
                        p.theftLevel = r.getInt(2);
                        p.wanted = r.getInt(3);
                        p.wantedAt = r.getLong(4);
                        p.xp = r.getInt(5);
                        p.stolen = r.getInt(6);
                        p.failed = r.getInt(7);
                        profiles.put(p.id, p);
                    }
                }
            }
        } catch (Exception ex) {
            throw new IllegalStateException("Nie można otworzyć bazy koni", ex);
        }
    }

    private static UUID uuid(String s) { return s == null || s.isEmpty() ? null : UUID.fromString(s); }

    private static HorseData read(String text) throws Exception {
        YamlConfiguration y = new YamlConfiguration();
        y.loadFromString(text);
        HorseData h = new HorseData();
        h.id = uuid(y.getString("id"));
        h.owner = uuid(y.getString("owner"));
        h.name = y.getString("name");
        h.breed = y.getString("breed");
        h.color = y.getString("color");
        h.style = y.getString("style");
        h.saddle = y.getString("saddle");
        h.blanket = y.getString("blanket");
        h.mane = y.getString("mane");
        h.trust = y.getDouble("trust");
        h.lastTreat = y.getLong("lastTreat");
        h.state = y.getString("state");
        h.entity = uuid(y.getString("entity"));
        h.thief = uuid(y.getString("thief"));
        h.stolenAt = y.getLong("stolenAt");
        h.world = y.getString("world", "");
        h.x = y.getDouble("x");
        h.y = y.getDouble("y");
        h.z = y.getDouble("z");
        y.getStringList("shared").forEach(v -> h.shared.add(UUID.fromString(v)));
        h.bags.addAll(y.getStringList("bags"));
        h.salePrice = y.getInt("salePrice");
        h.weakUntil = y.getLong("weakUntil");
        return h;
    }

    private static String write(HorseData h) {
        YamlConfiguration y = new YamlConfiguration();
        y.set("id", h.id.toString());
        y.set("owner", h.owner.toString());
        y.set("name", h.name);
        y.set("breed", h.breed);
        y.set("color", h.color);
        y.set("style", h.style);
        y.set("saddle", h.saddle);
        y.set("blanket", h.blanket);
        y.set("mane", h.mane);
        y.set("trust", h.trust);
        y.set("lastTreat", h.lastTreat);
        y.set("state", h.state);
        y.set("entity", h.entity == null ? "" : h.entity.toString());
        y.set("thief", h.thief == null ? "" : h.thief.toString());
        y.set("stolenAt", h.stolenAt);
        y.set("world", h.world);
        y.set("x", h.x);
        y.set("y", h.y);
        y.set("z", h.z);
        y.set("shared", h.shared.stream().map(UUID::toString).toList());
        y.set("bags", h.bags);
        y.set("salePrice", h.salePrice);
        y.set("weakUntil", h.weakUntil);
        return y.saveToString();
    }

    public HorseData horse(UUID id) { return horses.get(id); }

    public Collection<HorseData> horses() { return horses.values(); }

    public List<HorseData> owned(UUID owner) {
        return horses.values().stream().filter(h -> h.owner.equals(owner))
                .sorted(Comparator.comparing((HorseData h) -> h.id)).toList();
    }

    public Profile profile(UUID id) { return profiles.computeIfAbsent(id, Profile::new); }

    public void save(HorseData h) {
        horses.put(h.id, h);
        String id = h.id.toString();
        String text = write(h);
        run("INSERT OR REPLACE INTO horses (id, data) VALUES (?, ?)", id, text);
    }

    public void save(Profile p) {
        run("INSERT OR REPLACE INTO skills (id, theft, wanted, wantedAt, xp, stolen, failed) VALUES (?, ?, ?, ?, ?, ?, ?)",
                p.id.toString(), p.theftLevel, p.wanted, p.wantedAt, p.xp, p.stolen, p.failed);
    }

    public void delete(HorseData h) {
        horses.remove(h.id);
        run("DELETE FROM horses WHERE id = ?", h.id.toString());
    }

    private void run(String sql, Object... args) {
        io.execute(() -> {
            try (PreparedStatement s = connection.prepareStatement(sql)) {
                for (int i = 0; i < args.length; i++) s.setObject(i + 1, args[i]);
                s.executeUpdate();
            } catch (SQLException ex) {
                plugin.getLogger().log(Level.SEVERE, "Błąd zapisu", ex);
            }
        });
    }

    public Location place(String key) { return places.getLocation(key); }

    public String placeText(String key) { return places.getString(key, ""); }

    public Set<String> placeKeys(String section) {
        var s = places.getConfigurationSection(section);
        return s == null ? Set.of() : s.getKeys(false);
    }

    public void setPlace(String key, Object value) {
        places.set(key, value);
        String text = places.saveToString();
        io.execute(() -> {
            try {
                java.nio.file.Files.writeString(placesFile.toPath(), text);
            } catch (Exception ex) {
                plugin.getLogger().log(Level.SEVERE, "Błąd zapisu miejsc", ex);
            }
        });
    }

    public void shutdown() {
        io.shutdown();
        try {
            if (!io.awaitTermination(10, TimeUnit.SECONDS)) plugin.getLogger().warning("Zapis nie zdążył się zakończyć.");
            connection.close();
        } catch (Exception ex) {
            plugin.getLogger().log(Level.SEVERE, "Błąd zamykania bazy", ex);
        }
    }
}

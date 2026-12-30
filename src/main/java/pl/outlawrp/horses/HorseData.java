package pl.outlawrp.horses;

import java.util.UUID;

/** Jeden koń. state: WORLD, STABLE, STOLEN, LOST (do odkupienia). */
public final class HorseData {
    public UUID id;
    public UUID owner;
    public String name;
    public String breed;
    public String color;
    public String style = "NONE";
    public String saddle = "classic";
    public String blanket = "none";
    public String mane = "natural";
    public double trust;
    public long lastTreat;
    public String state = "STABLE";
    public UUID entity;
    public UUID thief;
    public long stolenAt;
    public String world = "";
    public double x, y, z;
    public java.util.List<UUID> shared = new java.util.ArrayList<>();
    /** Zawartość juków: "slot:base64". */
    public java.util.List<String> bags = new java.util.ArrayList<>();
    public int salePrice;
    public long weakUntil;

    public boolean mayUse(UUID player) { return owner.equals(player) || shared.contains(player); }
}

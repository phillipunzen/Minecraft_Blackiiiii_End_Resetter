package de.phillipunzen.blackiiiii_End_Resetter;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.EnderDragon;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.scheduler.BukkitRunnable;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.time.LocalDateTime;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import org.bukkit.Material;
import org.bukkit.event.Listener;
import org.bukkit.event.EventHandler;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.block.Block;
import org.bukkit.attribute.Attribute;

public final class Blackiiiii_End_Resetter extends JavaPlugin implements Listener {
    public String prefix;
    private File endFile;
    private YamlConfiguration endConfig;
    private FileConfiguration config;
    private LocalDate lastAutoReset = null;
    private String cronExpression;

    private String getMessage(String key) {
        if (config.isConfigurationSection("messages") && config.getConfigurationSection("messages").isString(key)) {
            return config.getConfigurationSection("messages").getString(key, "");
        }
        return "";
    }
    private String formatMessage(String key, String... replacements) {
        String msg = getMessage(key);
        for (int i = 0; i < replacements.length; i += 2) {
            msg = msg.replace(replacements[i], replacements[i+1]);
        }
        // Farbcodes (& -> §) ersetzen
        String coloredPrefix = prefix.replace('&', '§');
        msg = msg.replace('&', '§');
        return coloredPrefix + " " + msg;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("ber.admin")) {
            sender.sendMessage(formatMessage("no_permission"));
            return true;
        }
        if (command.getName().equalsIgnoreCase("ber")) {
            if (args.length == 1 && args[0].equalsIgnoreCase("registerend")) {
                registerEndCrystals(sender);
                return true;
            } else if (args.length == 1 && args[0].equalsIgnoreCase("resetend")) {
                resetEnd(sender);
                return true;
            } else if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
                reloadPlugin(sender);
                return true;
            } else if (args.length == 1 && args[0].equalsIgnoreCase("status")) {
                showStatus(sender);
                return true;
            } else {
                sender.sendMessage(formatMessage("usage"));
                return true;
            }
        }
        return false;
    }

    private void showStatus(CommandSender sender) {
        LocalDateTime next = getNextCronTime(LocalDateTime.now(), cronExpression);
        String formatted = next != null ? next.format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")) : "unbekannt";
        sender.sendMessage(formatMessage("next_reset", "%date%", formatted));
    }

    private LocalDateTime getNextCronTime(LocalDateTime now, String cron) {
        String[] parts = cron.split(" ");
        if (parts.length != 5) return null;
        int minute = parts[0].equals("*") ? -1 : Integer.parseInt(parts[0]);
        int hour = parts[1].equals("*") ? -1 : Integer.parseInt(parts[1]);
        int day = parts[2].equals("*") ? -1 : Integer.parseInt(parts[2]);
        int month = parts[3].equals("*") ? -1 : Integer.parseInt(parts[3]);
        int weekday = parts[4].equals("*") ? -1 : Integer.parseInt(parts[4]);
        LocalDateTime candidate = now.plusMinutes(1);
        for (int i = 0; i < 525600; i++) { // max 1 Jahr suchen
            boolean match = (minute == -1 || candidate.getMinute() == minute)
                && (hour == -1 || candidate.getHour() == hour)
                && (day == -1 || candidate.getDayOfMonth() == day)
                && (month == -1 || candidate.getMonthValue() == month)
                && (weekday == -1 || candidate.getDayOfWeek().getValue() == weekday);
            if (match) return candidate;
            candidate = candidate.plusMinutes(1);
        }
        return null;
    }

    private void broadcastReset() {
        Bukkit.broadcastMessage(formatMessage("reset_broadcast"));
    }

    private static final int[][] TOWER_POSITIONS = {
        {0, 0, -96}, {96, 0, 0}, {0, 0, 96}, {-96, 0, 0},
        {68, 0, -68}, {68, 0, 68}, {-68, 0, 68}, {-68, 0, -68}
    };
    private static final int[] TOWER_HEIGHTS = {43, 44, 45, 44, 42, 42, 42, 42};

    private void respawnObsidianTowers(World end) {
        Location portal = end.getSpawnLocation();
        for (int i = 0; i < TOWER_POSITIONS.length; i++) {
            int dx = TOWER_POSITIONS[i][0];
            int dz = TOWER_POSITIONS[i][2];
            int baseY = portal.getBlockY();
            int towerHeight = TOWER_HEIGHTS[i];
            int x = portal.getBlockX() + dx;
            int z = portal.getBlockZ() + dz;
            // 3x3 Turm bauen
            for (int y = baseY; y < baseY + towerHeight; y++) {
                for (int tx = -1; tx <= 1; tx++) {
                    for (int tz = -1; tz <= 1; tz++) {
                        Block block = end.getBlockAt(x + tx, y, z + tz);
                        block.setType(Material.OBSIDIAN);
                    }
                }
            }
            // Spitze mit Bedrock (nur in der Mitte)
            end.getBlockAt(x, baseY + towerHeight, z).setType(Material.BEDROCK);
        }
    }

    private void resetEnd(CommandSender sender) {
        World end = Bukkit.getWorld("world_the_end");
        if (end == null) {
            sender.sendMessage(formatMessage("no_end_world"));
            return;
        }
        // Obsidian-Türme respawnen
        respawnObsidianTowers(end);
        int dragonCount = config.getInt("dragon-respawn-count", 1);
        int crystalCount = config.getInt("crystal-respawn-count", 1);
        boolean dragonSpawned = false;
        Location dragonSpawn = end.getSpawnLocation().add(0, 5, 0);
        for (int i = 0; i < dragonCount; i++) {
            try {
                end.getClass().getMethod("respawnDragon").invoke(end);
                dragonSpawned = true;
            } catch (Exception e) {
                EnderDragon dragon = (EnderDragon) end.spawnEntity(dragonSpawn, EntityType.ENDER_DRAGON);
                dragon.setVelocity(dragon.getLocation().getDirection().multiply(0.1));
                dragon.damage(0.1); // Drache "wecken"
                if (dragon.getAttribute(Attribute.MAX_HEALTH) != null) {
                    dragon.setHealth(dragon.getAttribute(Attribute.MAX_HEALTH).getValue()); // Drache wieder voll heilen
                }
                dragonSpawned = true;
            }
        }
        List<String> positions = endConfig.getStringList("crystals");
        if (positions.isEmpty()) {
            sender.sendMessage(formatMessage("no_crystals"));
            return;
        }
        for (int i = 0; i < crystalCount; i++) {
            for (String pos : positions) {
                String[] split = pos.split(",");
                int x = Integer.parseInt(split[0]);
                int y = Integer.parseInt(split[1]);
                int z = Integer.parseInt(split[2]);
                Location loc = new Location(end, x + 0.5, y, z + 0.5);
                end.spawnEntity(loc, EntityType.END_CRYSTAL);
                // Iron Bars 5x5x5 Käfig um Kristall
                for (int dx = -2; dx <= 2; dx++) {
                    for (int dy = -2; dy <= 2; dy++) {
                        for (int dz = -2; dz <= 2; dz++) {
                            // Kristallblock selbst überspringen
                            if (dx == 0 && dy == 0 && dz == 0) continue;
                            Location barLoc = new Location(end, x + dx, y + dy, z + dz);
                            if (end.getBlockAt(barLoc).getType() == Material.AIR) {
                                end.getBlockAt(barLoc).setType(Material.IRON_BARS);
                            }
                        }
                    }
                }
            }
        }
        sender.sendMessage(formatMessage("end_reset"));
        if (dragonSpawned) broadcastReset();
    }

    private void reloadPlugin(CommandSender sender) {
        reloadConfig();
        config = getConfig();
        prefix = config.getString("prefix", "[BER]");
        cronExpression = config.getString("reset-cron", "0 0 1 * *");
        endConfig = YamlConfiguration.loadConfiguration(endFile);
        sender.sendMessage(formatMessage("config_reloaded"));
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        config = getConfig();
        prefix = config.getString("prefix", "[BER]");
        cronExpression = config.getString("reset-cron", "0 0 1 * *");
        this.getLogger().info(prefix + " Enable Blackiiiii's End Resetter...");
        // end.yml vorbereiten
        endFile = new File(getDataFolder(), "end.yml");
        if (!endFile.exists()) {
            try {
                endFile.getParentFile().mkdirs();
                endFile.createNewFile();
            } catch (IOException e) {
                getLogger().warning(prefix + " Fehler beim Erstellen von end.yml!");
            }
        }
        endConfig = YamlConfiguration.loadConfiguration(endFile);
        // Automatischer Reset-Scheduler
        if (config.getBoolean("auto-reset", false)) {
            new BukkitRunnable() {
                @Override
                public void run() {
                    LocalDateTime now = LocalDateTime.now();
                    if (matchesCron(now, cronExpression)) {
                        if (lastAutoReset == null || !lastAutoReset.equals(now.toLocalDate())) {
                            getLogger().info(prefix + " Automatischer End-Reset wird ausgeführt...");
                            resetEnd(Bukkit.getConsoleSender());
                            lastAutoReset = now.toLocalDate();
                        }
                    }
                }
            }.runTaskTimer(this, 0L, 1200L); // alle Minute prüfen
        }
        getServer().getPluginManager().registerEvents(this, this);
    }

    @Override
    public void onDisable() {
        // Plugin shutdown logic
    }

    private boolean match(String field, int value) {
        return field.equals("*") || field.equals(String.valueOf(value));
    }

    private boolean matchesCron(LocalDateTime now, String cron) {
        String[] parts = cron.split(" ");
        if (parts.length != 5) return false;
        int minute = now.getMinute();
        int hour = now.getHour();
        int day = now.getDayOfMonth();
        int month = now.getMonthValue();
        int weekday = now.getDayOfWeek().getValue(); // 1=Montag, 7=Sonntag
        return match(parts[0], minute) && match(parts[1], hour) && match(parts[2], day)
            && match(parts[3], month) && match(parts[4], weekday);
    }

    private void registerEndCrystals(CommandSender sender) {
        World end = Bukkit.getWorld("world_the_end");
        if (end == null) {
            sender.sendMessage(formatMessage("no_end_world"));
            return;
        }
        List<String> positions = new ArrayList<>();
        for (EnderCrystal crystal : end.getEntitiesByClass(EnderCrystal.class)) {
            Location loc = crystal.getLocation();
            positions.add(loc.getBlockX() + "," + loc.getBlockY() + "," + loc.getBlockZ());
        }
        endConfig.set("crystals", positions);
        try {
            endConfig.save(endFile);
            sender.sendMessage(formatMessage("crystals_saved", "%count%", String.valueOf(positions.size())));
        } catch (IOException e) {
            sender.sendMessage(formatMessage("crystals_save_error"));
        }
    }

    @EventHandler
    public void onDragonDeath(EntityDeathEvent event) {
        if (event.getEntity() instanceof EnderDragon) {
            World end = event.getEntity().getWorld();
            Location portal = end.getSpawnLocation();
            // Suche höchsten Block im Portalbereich (Vanilla: 0,0)
            int x = portal.getBlockX();
            int z = portal.getBlockZ();
            int y = portal.getBlockY();
            for (int dy = 0; dy < 10; dy++) {
                Block block = end.getBlockAt(x, y + dy, z);
                if (block.getType() == Material.AIR) {
                    block.setType(Material.DRAGON_EGG);
                    break;
                }
            }
        }
    }
}

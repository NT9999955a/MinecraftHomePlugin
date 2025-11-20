package org.examplea.home;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.*;

public class Home extends JavaPlugin implements CommandExecutor {

    private File dataFolder;
    private final Map<UUID, FileConfiguration> playerData = new HashMap<>();

    @Override
    public void onEnable() {
        // 创建数据文件夹
        dataFolder = new File(getDataFolder(), "playerdata");
        if (!dataFolder.exists()) {
            dataFolder.mkdirs();
        }

        // 保存默认配置
        saveDefaultConfig();

        // 注册命令
        getCommand("home").setExecutor(this);

        getLogger().info("HomeSystem 已成功启用!");
    }

    @Override
    public void onDisable() {
        getLogger().info("HomeSystem 已禁用!");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }

        // 管理员命令处理
        if (args[0].equalsIgnoreCase("op") && sender.hasPermission("homesystem.op")) {
            return handleOpCommand(sender, args);
        }

        // 玩家必须是玩家才能执行以下命令
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "只有玩家才能执行此命令!");
            return true;
        }

        Player player = (Player) sender;

        switch (args[0].toLowerCase()) {
            case "add":
                return handleAddHome(player, args);
            case "remove":
                return handleRemoveHome(player, args);
            case "list":
                return handleListHomes(player);
            default:
                return handleTeleportHome(player, args[0]);
        }
    }

    private boolean handleAddHome(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage(ChatColor.RED + "用法: /home add <名称>");
            return true;
        }

        String homeName = args[1];
        if (homeName.length() > 16) {
            player.sendMessage(ChatColor.RED + "家名称不能超过16个字符!");
            return true;
        }

        // 检查家数量限制
        int maxHomes = getConfig().getInt("max-homes", 5);
        Set<String> homes = getHomes(player.getUniqueId());

        if (maxHomes != -1 && homes.size() >= maxHomes) {
            player.sendMessage(ChatColor.RED + "设置家失败! 你最多只能设置 " + maxHomes + " 个家。");
            return true;
        }

        // 保存玩家名称到数据文件
        savePlayerName(player.getUniqueId(), player.getName());

        if (addHome(player.getUniqueId(), homeName, player.getLocation())) {
            player.sendMessage(ChatColor.GREEN + "成功设置家: " + homeName);
        } else {
            player.sendMessage(ChatColor.RED + "设置家失败!");
        }
        return true;
    }

    private boolean handleRemoveHome(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage(ChatColor.RED + "用法: /home remove <名称>");
            return true;
        }

        String homeName = args[1];
        if (removeHome(player.getUniqueId(), homeName)) {
            player.sendMessage(ChatColor.GREEN + "成功删除家: " + homeName);
        } else {
            player.sendMessage(ChatColor.RED + "未找到名为 '" + homeName + "' 的家!");
        }
        return true;
    }

    private boolean handleListHomes(Player player) {
        Set<String> homes = getHomes(player.getUniqueId());

        if (homes.isEmpty()) {
            player.sendMessage(ChatColor.YELLOW + "你还没有设置任何家。使用 /home add <名称> 来设置一个家。");
        } else {
            player.sendMessage(ChatColor.GOLD + "=== 你的家列表 ===");
            for (String home : homes) {
                player.sendMessage(ChatColor.WHITE + "- " + home);
            }
            int maxHomes = getConfig().getInt("max-homes", 5);
            if (maxHomes == -1) {
                player.sendMessage(ChatColor.GRAY + "(" + homes.size() + "/无限制)");
            } else {
                player.sendMessage(ChatColor.GRAY + "(" + homes.size() + "/" + maxHomes + ")");
            }
        }
        return true;
    }

    private boolean handleTeleportHome(Player player, String homeName) {
        Location homeLocation = getHomeLocation(player.getUniqueId(), homeName);

        if (homeLocation == null) {
            player.sendMessage(ChatColor.RED + "未找到名为 '" + homeName + "' 的家!");
            return true;
        }

        // 添加传送延迟和效果
        int teleportDelay = getConfig().getInt("teleport-delay", 3);
        player.sendMessage(ChatColor.YELLOW + "将在 " + teleportDelay + " 秒后传送... 请不要移动!");

        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (player.isOnline()) {
                player.teleport(homeLocation);
                player.sendMessage(ChatColor.GREEN + "已传送至家: " + homeName);
            }
        }, teleportDelay * 20L);

        return true;
    }

    private boolean handleOpCommand(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(ChatColor.RED + "管理员用法:");
            sender.sendMessage(ChatColor.RED + "/home op <玩家> list - 列出玩家的家");
            sender.sendMessage(ChatColor.RED + "/home op <玩家> <家名称> - 传送到玩家的家");
            sender.sendMessage(ChatColor.RED + "/home op <玩家> remove <家名称> - 删除玩家的家");
            return true;
        }

        String targetPlayerName = args[1];
        UUID targetPlayerId = getPlayerIdByName(targetPlayerName);

        if (targetPlayerId == null) {
            sender.sendMessage(ChatColor.RED + "未找到玩家: " + targetPlayerName);
            return true;
        }

        if (args[2].equalsIgnoreCase("list")) {
            return handleOpList(sender, targetPlayerId, targetPlayerName);
        } else if (args[2].equalsIgnoreCase("remove")) {
            return handleOpRemove(sender, targetPlayerId, targetPlayerName, args);
        } else {
            return handleOpTeleport(sender, targetPlayerId, targetPlayerName, args[2]);
        }
    }

    private boolean handleOpList(CommandSender sender, UUID targetPlayerId, String targetPlayerName) {
        Set<String> homes = getHomes(targetPlayerId);

        if (homes.isEmpty()) {
            sender.sendMessage(ChatColor.YELLOW + "玩家 " + targetPlayerName + " 还没有设置任何家。");
        } else {
            sender.sendMessage(ChatColor.GOLD + "=== " + targetPlayerName + " 的家列表 ===");
            for (String home : homes) {
                sender.sendMessage(ChatColor.WHITE + "- " + home);
            }
        }
        return true;
    }

    private boolean handleOpRemove(CommandSender sender, UUID targetPlayerId, String targetPlayerName, String[] args) {
        if (args.length < 4) {
            sender.sendMessage(ChatColor.RED + "用法: /home op <玩家> remove <家名称>");
            return true;
        }

        String homeName = args[3];
        if (removeHome(targetPlayerId, homeName)) {
            sender.sendMessage(ChatColor.GREEN + "成功删除玩家 " + targetPlayerName + " 的家: " + homeName);
        } else {
            sender.sendMessage(ChatColor.RED + "未找到玩家 " + targetPlayerName + " 名为 '" + homeName + "' 的家!");
        }
        return true;
    }

    private boolean handleOpTeleport(CommandSender sender, UUID targetPlayerId, String targetPlayerName, String homeName) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "只有玩家才能执行传送命令!");
            return true;
        }

        Player player = (Player) sender;
        Location homeLocation = getHomeLocation(targetPlayerId, homeName);

        if (homeLocation == null) {
            sender.sendMessage(ChatColor.RED + "未找到玩家 " + targetPlayerName + " 名为 '" + homeName + "' 的家!");
            return true;
        }

        player.teleport(homeLocation);
        player.sendMessage(ChatColor.GREEN + "已传送至玩家 " + targetPlayerName + " 的家: " + homeName);
        return true;
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage(ChatColor.GOLD + "=== Home 系统帮助 ===");
        sender.sendMessage(ChatColor.WHITE + "/home add <名称> " + ChatColor.GRAY + "- 在当前位置设置家");
        sender.sendMessage(ChatColor.WHITE + "/home <名称> " + ChatColor.GRAY + "- 传送到指定家");
        sender.sendMessage(ChatColor.WHITE + "/home remove <名称> " + ChatColor.GRAY + "- 删除指定家");
        sender.sendMessage(ChatColor.WHITE + "/home list " + ChatColor.GRAY + "- 列出所有家");

        if (sender.hasPermission("homesystem.op")) {
            sender.sendMessage(ChatColor.RED + "管理员命令:");
            sender.sendMessage(ChatColor.WHITE + "/home op <玩家> list " + ChatColor.GRAY + "- 列出玩家的家");
            sender.sendMessage(ChatColor.WHITE + "/home op <玩家> <名称> " + ChatColor.GRAY + "- 传送到玩家的家");
            sender.sendMessage(ChatColor.WHITE + "/home op <玩家> remove <名称> " + ChatColor.GRAY + "- 删除玩家的家");
        }
    }

    // ==================== 数据管理方法 ====================

    private boolean addHome(UUID playerId, String homeName, Location location) {
        FileConfiguration data = getPlayerData(playerId);

        // 保存家的位置信息
        String path = "homes." + homeName.toLowerCase();
        data.set(path + ".world", location.getWorld().getName());
        data.set(path + ".x", location.getX());
        data.set(path + ".y", location.getY());
        data.set(path + ".z", location.getZ());
        data.set(path + ".yaw", location.getYaw());
        data.set(path + ".pitch", location.getPitch());
        data.set(path + ".display-name", homeName);

        return savePlayerData(playerId, data);
    }

    private boolean removeHome(UUID playerId, String homeName) {
        FileConfiguration data = getPlayerData(playerId);

        String path = "homes." + homeName.toLowerCase();
        if (!data.contains(path)) {
            return false;
        }

        data.set(path, null);
        return savePlayerData(playerId, data);
    }

    private Location getHomeLocation(UUID playerId, String homeName) {
        FileConfiguration data = getPlayerData(playerId);
        String path = "homes." + homeName.toLowerCase();

        if (!data.contains(path)) {
            return null;
        }

        String worldName = data.getString(path + ".world");
        double x = data.getDouble(path + ".x");
        double y = data.getDouble(path + ".y");
        double z = data.getDouble(path + ".z");
        float yaw = (float) data.getDouble(path + ".yaw");
        float pitch = (float) data.getDouble(path + ".pitch");

        if (Bukkit.getWorld(worldName) == null) {
            return null;
        }

        return new Location(Bukkit.getWorld(worldName), x, y, z, yaw, pitch);
    }

    private Set<String> getHomes(UUID playerId) {
        FileConfiguration data = getPlayerData(playerId);
        Set<String> homes = new TreeSet<>();

        if (data.contains("homes")) {
            for (String key : data.getConfigurationSection("homes").getKeys(false)) {
                String displayName = data.getString("homes." + key + ".display-name", key);
                homes.add(displayName);
            }
        }

        return homes;
    }

    private FileConfiguration getPlayerData(UUID playerId) {
        if (playerData.containsKey(playerId)) {
            return playerData.get(playerId);
        }

        File file = new File(dataFolder, playerId.toString() + ".yml");
        FileConfiguration data = YamlConfiguration.loadConfiguration(file);
        playerData.put(playerId, data);
        return data;
    }

    private boolean savePlayerData(UUID playerId, FileConfiguration data) {
        try {
            File file = new File(dataFolder, playerId.toString() + ".yml");
            data.save(file);
            return true;
        } catch (IOException e) {
            getLogger().severe("保存玩家数据失败: " + playerId);
            e.printStackTrace();
            return false;
        }
    }

    private UUID getPlayerIdByName(String playerName) {
        Player player = Bukkit.getPlayer(playerName);
        if (player != null) {
            return player.getUniqueId();
        }

        // 如果玩家不在线，尝试从文件系统中查找
        File[] files = dataFolder.listFiles();
        if (files != null) {
            for (File file : files) {
                if (file.getName().endsWith(".yml")) {
                    String fileName = file.getName().replace(".yml", "");
                    try {
                        UUID uuid = UUID.fromString(fileName);
                        FileConfiguration data = YamlConfiguration.loadConfiguration(file);
                        String savedName = data.getString("player-name");
                        if (playerName.equalsIgnoreCase(savedName)) {
                            return uuid;
                        }
                    } catch (IllegalArgumentException e) {
                        // 无效的UUID文件名，跳过
                    }
                }
            }
        }
        return null;
    }

    private void savePlayerName(UUID playerId, String playerName) {
        FileConfiguration data = getPlayerData(playerId);
        data.set("player-name", playerName);
        savePlayerData(playerId, data);
    }
}
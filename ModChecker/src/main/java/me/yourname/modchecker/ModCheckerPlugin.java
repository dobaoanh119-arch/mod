package me.yourname.modchecker;

import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.ProtocolManager;
import com.comphenix.protocol.events.PacketAdapter;
import com.comphenix.protocol.events.PacketEvent;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class ModCheckerPlugin extends JavaPlugin implements TabExecutor {

    private ProtocolManager protocolManager;
    private final Map<UUID, List<String>> playerMods = new ConcurrentHashMap<>();
    private File logFile;

    @Override
    public void onEnable() {
        if (getServer().getPluginManager().getPlugin("ProtocolLib") == null) {
            getLogger().severe("ProtocolLib chưa được cài! ModChecker sẽ tắt.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        protocolManager = ProtocolLibrary.getProtocolManager();

        // Tạo file log
        File dataFolder = getDataFolder();
        if (!dataFolder.exists()) dataFolder.mkdirs();
        logFile = new File(dataFolder, "mod-logs.txt");

        // Packet listener
        protocolManager.addPacketListener(new PacketAdapter(this, PacketType.Play.Client.CUSTOM_PAYLOAD) {
            @Override
            public void onPacketReceiving(PacketEvent event) {
                Player p = event.getPlayer();
                if (p == null) return;

                String channel = event.getPacket().getStrings().read(0);
                if (channel == null) return;

                if ("minecraft:brand".equals(channel) || "MC|Brand".equals(channel)) {
                    try {
                        byte[] data = event.getPacket().getByteArrays().read(0);
                        if (data != null) {
                            String brand = new String(data, StandardCharsets.UTF_8);
                            recordMod(p, "ClientBrand: " + brand);
                        }
                    } catch (Exception e) {
                        getLogger().warning("Không đọc được brand từ " + p.getName() + ": " + e.getMessage());
                    }
                }

                if ("forge:handshake".equals(channel) || "FML|HS".equals(channel) || "fml:handshake".equals(channel)) {
                    try {
                        byte[] data = event.getPacket().getByteArrays().read(0);
                        if (data != null) parseHandshakeMods(p, data);
                    } catch (Exception e) {
                        getLogger().warning("Lỗi parse handshake từ " + p.getName() + ": " + e.getMessage());
                    }
                }
            }
        });

        getCommand("checkmods").setExecutor(this);
        getCommand("checkmods").setTabCompleter(this);

        getLogger().info("ModChecker bật thành công!");
    }

    @Override
    public void onDisable() {
        if (protocolManager != null) {
            protocolManager.removePacketListeners(this);
        }
        getLogger().info("ModChecker đã tắt.");
    }

    private void recordMod(Player p, String modEntry) {
        List<String> list = playerMods.computeIfAbsent(p.getUniqueId(), k -> Collections.synchronizedList(new ArrayList<>()));
        synchronized (list) {
            if (!list.contains(modEntry)) {
                list.add(modEntry);
                logToFile(p.getName() + " -> " + modEntry);
            }
        }
    }

    private void parseHandshakeMods(Player p, byte[] data) {
        String payload = new String(data, StandardCharsets.UTF_8);
        String[] tokens = payload.split("[\\x00-\\x1F\\s]");
        for (String t : tokens) {
            if (t.length() >= 3 && t.length() <= 64) {
                if (t.matches("[A-Za-z0-9_\\-\\.\\:]+")) {
                    String tl = t.toLowerCase();
                    if (tl.contains("minecraft") || tl.contains("forge") || tl.contains("fml")) continue;
                    recordMod(p, "ModToken: " + t);
                }
            }
        }
    }

    private void logToFile(String text) {
        try (FileWriter fw = new FileWriter(logFile, true);
             BufferedWriter bw = new BufferedWriter(fw)) {
            bw.write("[" + new Date() + "] " + text);
            bw.newLine();
        } catch (IOException e) {
            getLogger().warning("Không ghi được log: " + e.getMessage());
        }
    }

    // /checkmods [player]
    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        Player target;
        if (args.length == 0) {
            if (!(sender instanceof Player)) {
                sender.sendMessage("§cDùng: /checkmods <player>");
                return true;
            }
            target = (Player) sender;
        } else {
            target = Bukkit.getPlayerExact(args[0]);
            if (target == null) {
                sender.sendMessage("§cNgười chơi không online.");
                return true;
            }
        }

        List<String> list = playerMods.getOrDefault(target.getUniqueId(), Collections.emptyList());
        sender.sendMessage("§6Mods của §e" + target.getName() + "§6:");
        if (list.isEmpty()) {
            sender.sendMessage("§7(Chưa phát hiện mod)");
        } else {
            for (String s : list) sender.sendMessage("§a- " + s);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        if (args.length == 1) {
            List<String> names = new ArrayList<>();
            for (Player p : Bukkit.getOnlinePlayers()) {
                names.add(p.getName());
            }
            return names;
        }
        return Collections.emptyList();
    }
}

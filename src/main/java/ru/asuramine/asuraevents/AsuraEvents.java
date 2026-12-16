package ru.asuramine.asuraevents;

import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class AsuraEvents extends JavaPlugin implements Listener, CommandExecutor, TabCompleter {
    private final MiniMessage mm = MiniMessage.miniMessage();
    private final Map<UUID, Integer> scores = new HashMap<>();
    private final Set<UUID> participants = new HashSet<>();
    private final Map<String, String> titles = new LinkedHashMap<>();
    private String activeId;
    private long endsAt;
    private BukkitTask endTask;
    private BukkitTask autoTask;

    @Override public void onEnable() {
        saveDefaultConfig();
        registerEvents();
        Objects.requireNonNull(getCommand("ae")).setExecutor(this);
        Objects.requireNonNull(getCommand("ae")).setTabCompleter(this);
        Bukkit.getPluginManager().registerEvents(this, this);
        if (getConfig().getBoolean("settings.auto-start", true)) scheduleAutoStart();
        getLogger().info("AsuraEvents enabled: " + titles.size() + " events loaded.");
    }

    @Override public void onDisable() { stopEvent(false); if (autoTask != null) autoTask.cancel(); }

    private void registerEvents() {
        String[][] data = {
            {"mob_hunt","Охота на мобов"},{"gold_rush","Золотая лихорадка"},{"treasure_chest","Поиск сундука"},
            {"snow_rain","Снежный дождь"},{"xp_rain","Дождь опыта"},{"head_hunt","Охота за головами"},
            {"parkour","Паркур-челлендж"},{"resource_rush","Сбор ресурсов"},{"zombie_slayer","Убийца зомби"},
            {"lucky_block","Счастливый блок"},{"battle_royale","Королевская битва"},{"meteor_shower","Метеоритный дождь"},
            {"point_capture","Захват точки"},{"enderman_hunt","Охота на эндермена"},{"treasure_vault","Сокровищница"},
            {"archer_duel","Битва лучников"},{"pvp_arena","Арена PvP"},{"witch_hunt","Охота на ведьму"},
            {"survival_trial","Испытание на выживание"},{"ice_arena","Ледяная арена"},{"meteor_impact","Падение метеорита"},
            {"monster_invasion","Вторжение монстров"},{"iron_golem_boss","Босс-голем"},{"wither_boss","Босс-иссушитель"},
            {"elder_guardian","Древний страж"},{"fortress_capture","Захват крепости"},{"royal_hunt","Королевская охота"},
            {"treasure_maze","Лабиринт сокровищ"},{"clan_war","Битва кланов"},{"diamond_rush","Алмазная лихорадка"},
            {"ancient_dragon","Пробуждение Древнего дракона"},{"apocalypse","Апокалипсис"},{"clan_warfare","Война кланов"},
            {"ancient_invasion","Вторжение Древних"},{"artifact_battle","Великая битва за артефакт"}
        };
        for (String[] row : data) titles.put(row[0], row[1]);
    }

    private String msg(String key) {
        return getConfig().getString("messages.prefix", "") + getConfig().getString("messages." + key, "<gray>" + key);
    }
    private void tell(CommandSender sender, String raw) { sender.sendMessage(mm.deserialize(raw)); }
    private void broadcast(String raw) { Bukkit.broadcast(mm.deserialize(getConfig().getString("messages.prefix","") + raw)); }
    private boolean admin(CommandSender s) {
        if (s.hasPermission("asuraevents.admin")) return true;
        tell(s, msg("admin-only")); return false;
    }

    private void scheduleAutoStart() {
        long first = Math.max(20L, getConfig().getLong("settings.first-start-delay-seconds", 120) * 20L);
        long interval = Math.max(60L, getConfig().getLong("settings.interval-minutes", 45) * 60L) * 20L;
        autoTask = Bukkit.getScheduler().runTaskTimer(this, () -> {
            if (activeId == null && getConfig().getBoolean("settings.random-events", true)) startRandom();
        }, first, interval);
    }

    private void startRandom() {
        List<String> pool = new ArrayList<>();
        for (String id : titles.keySet()) {
            if (getConfig().getBoolean("events." + id + ".enabled", true))
                for (int i = 0; i < Math.max(1, getConfig().getInt("events." + id + ".weight", 1)); i++) pool.add(id);
        }
        if (!pool.isEmpty()) startEvent(pool.get(ThreadLocalRandom.current().nextInt(pool.size())));
    }

    private boolean startEvent(String id) {
        if (!titles.containsKey(id) || !getConfig().getBoolean("events." + id + ".enabled", true)) return false;
        if (activeId != null) return false;
        activeId = id; participants.clear(); scores.clear();
        int duration = getConfig().getInt("events." + id + ".duration", getConfig().getInt("settings.event-duration-seconds", 180));
        endsAt = System.currentTimeMillis() + duration * 1000L;
        broadcast("<aqua>❄ <bold>НОВОЕ СОБЫТИЕ</bold> ❄");
        broadcast("<white>" + titles.get(id) + "</white> <gray>— присоединяйся: <yellow>/ae join");
        broadcast("<gray>Длительность: <white>" + duration + " сек.");
        endTask = Bukkit.getScheduler().runTaskLater(this, () -> stopEvent(true), duration * 20L);
        return true;
    }

    private void stopEvent(boolean reward) {
        if (endTask != null) endTask.cancel();
        if (activeId == null) return;
        String old = activeId;
        if (reward && !scores.isEmpty()) {
            UUID winner = scores.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow().getKey();
            Player p = Bukkit.getPlayer(winner);
            if (p != null && getConfig().getBoolean("settings.reward.enabled", true)) {
                for (String command : getConfig().getStringList("settings.reward.commands"))
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command.replace("%player%", p.getName()));
                tell(p, "<green>Ты победил в событии и получил награду!");
            }
            broadcast("<gold>Победитель: <white>" + (p == null ? "игрок вышел" : p.getName()) + "</white> <gray>(очки: " + scores.get(winner) + ")");
        }
        broadcast("<gray>Событие <white>" + titles.get(old) + "</white> завершено.");
        activeId = null; participants.clear(); scores.clear();
    }

    private void addScore(Player p, int amount) {
        if (activeId == null || !participants.contains(p.getUniqueId())) return;
        scores.merge(p.getUniqueId(), amount, Integer::sum);
        int goal = getConfig().getInt("events." + activeId + ".goal", 10);
        if (scores.get(p.getUniqueId()) >= goal) {
            broadcast("<green>" + p.getName() + " выполнил цель события!");
            stopEvent(true);
        }
    }

    @EventHandler public void onMobDeath(EntityDeathEvent e) {
        Player killer = e.getEntity().getKiller();
        if (killer == null || activeId == null) return;
        String id = activeId;
        EntityType type = e.getEntityType();
        if (id.contains("zombie") && type == EntityType.ZOMBIE) addScore(killer, 1);
        else if (id.contains("enderman") && type == EntityType.ENDERMAN) addScore(killer, 1);
        else if (id.contains("witch") && type == EntityType.WITCH) addScore(killer, 1);
        else if (id.contains("mob") || id.contains("invasion") || id.contains("apocalypse") || id.contains("hunt"))
            addScore(killer, 1);
        else if (id.contains("boss") || id.contains("dragon") || id.equals("ancient_dragon"))
            if (type == EntityType.ENDER_DRAGON || type == EntityType.WITHER || type == EntityType.IRON_GOLEM || type == EntityType.ELDER_GUARDIAN) addScore(killer, 5);
    }

    @EventHandler public void onQuit(PlayerQuitEvent e) { participants.remove(e.getPlayer().getUniqueId()); }
    @EventHandler public void onJoin(PlayerJoinEvent e) {
        if (activeId != null) tell(e.getPlayer(), "<aqua>Сейчас идёт событие <white>" + titles.get(activeId) + "</white>. <yellow>/ae join");
    }

    @Override public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        if (a.length == 0) { tell(s, "<aqua>AsuraEvents <gray>| <white>/ae list, start, stop, join, info, reload"); return true; }
        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "list" -> titles.forEach((id, title) -> tell(s, "<gray>• <white>" + id + " <dark_gray>— <aqua>" + title));
            case "start" -> {
                if (!admin(s)) return true;
                if (a.length < 2) { tell(s, msg("usage")); return true; }
                if (!titles.containsKey(a[1])) { tell(s, msg("unknown-event")); return true; }
                if (!startEvent(a[1])) tell(s, "<red>Не удалось запустить: событие уже идёт или отключено.");
            }
            case "stop" -> { if (admin(s)) stopEvent(false); }
            case "join" -> {
                if (!(s instanceof Player p)) { tell(s, "<red>Команда доступна игроку."); return true; }
                if (activeId == null) tell(p, msg("not-running"));
                else if (participants.contains(p.getUniqueId())) tell(p, msg("already-joined"));
                else if (participants.size() >= getConfig().getInt("settings.max-participants",100)) tell(p, msg("full"));
                else { participants.add(p.getUniqueId()); scores.put(p.getUniqueId(),0); tell(p,msg("joined").replace("%event%",titles.get(activeId))); }
            }
            case "info" -> {
                if (activeId == null) tell(s, msg("not-running"));
                else tell(s, "<aqua>Активное событие: <white>" + titles.get(activeId) + " <gray>| участников: <white>" + participants.size() + " <gray>| осталось: <white>" + Math.max(0,(endsAt-System.currentTimeMillis())/1000) + " сек.");
            }
            case "reload" -> { if (admin(s)) { reloadConfig(); tell(s,"<green>Конфигурация AsuraEvents перезагружена."); } }
            default -> tell(s, msg("usage"));
        }
        return true;
    }

    @Override public List<String> onTabComplete(CommandSender s, Command c, String a, String[] args) {
        if (args.length == 1) return Arrays.asList("list","start","stop","join","info","reload");
        if (args.length == 2 && args[0].equalsIgnoreCase("start")) return titles.keySet().stream().toList();
        return Collections.emptyList();
    }
}

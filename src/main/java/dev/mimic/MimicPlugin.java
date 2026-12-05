package dev.mimic;

import de.maxhenkel.voicechat.api.BukkitVoicechatService;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;

public final class MimicPlugin extends JavaPlugin implements TabExecutor {

    private Settings settings;
    private PhraseStore phrases;
    private VoiceBridge voice;
    private SkinService skins;
    private MimicManager manager;
    private NamespacedKey key;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        key = new NamespacedKey(this, "mimic");
        settings = Settings.load(getConfig());
        phrases = new PhraseStore(settings);

        voice = new VoiceBridge(this, phrases);
        BukkitVoicechatService service = getServer().getServicesManager().load(BukkitVoicechatService.class);
        if (service != null) {
            service.registerPlugin(voice);
            getLogger().info("Подключено к Simple Voice Chat.");
        } else {
            getLogger().severe("Simple Voice Chat не найден — мимик будет молчать.");
        }

        skins = new SkinService(this);
        manager = new MimicManager(this);
        manager.cleanupLeftovers();
        manager.restartTimer();

        getServer().getPluginManager().registerEvents(new MimicListener(this), this);
        PluginCommand cmd = getCommand("mimic");
        if (cmd != null) {
            cmd.setExecutor(this);
            cmd.setTabCompleter(this);
        }
        // завершаем фразы, после которых игрок замолчал
        Bukkit.getScheduler().runTaskTimer(this, () -> phrases.flushIdle(System.currentTimeMillis()), 10L, 10L);
    }

    @Override
    public void onDisable() {
        if (manager != null) manager.removeAll();
    }

    // ---------------------------------------------------------------- команды

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("roll")) {
            if (!sender.hasPermission("mimic.roll")) {
                sender.sendMessage("§cНет прав.");
                return true;
            }
            Player target = args.length > 1 && sender.hasPermission("mimic.admin") ? resolve(sender, args)
                    : (sender instanceof Player p ? p : null);
            if (target == null) {
                if (!(sender instanceof Player)) sender.sendMessage("§cУкажите игрока.");
                return true;
            }
            if (manager.byTarget(target.getUniqueId()) != null) {
                sender.sendMessage("§cМимик уже рядом...");
                return true;
            }
            double roll = java.util.concurrent.ThreadLocalRandom.current().nextDouble();
            int percent = (int) Math.round(settings.chance * 100);
            if (roll < settings.chance) {
                sender.sendMessage("§4Выпало! §7(шанс " + percent + "%) §8Прислушайся...");
                manager.trySpawn(target, null);
            } else {
                sender.sendMessage("§7Не выпало (шанс " + percent + "%). Мимик пока не появился.");
            }
            return true;
        }
        if (!sender.hasPermission("mimic.admin")) {
            sender.sendMessage("§cНет прав.");
            return true;
        }
        if (args.length == 0) {
            sender.sendMessage("§e/mimic roll §7— бросить шанс: заспавнится ли мимик возле тебя");
            sender.sendMessage("§e/mimic spawn [игрок] §7— вызвать мимика");
            sender.sendMessage("§e/mimic remove [игрок|all] §7— убрать мимика");
            sender.sendMessage("§e/mimic info [игрок] §7— сколько фраз записано");
            sender.sendMessage("§e/mimic reload §7— перезагрузить конфиг");
            return true;
        }
        switch (args[0].toLowerCase()) {
            case "spawn" -> {
                Player target = resolve(sender, args);
                if (target != null) manager.trySpawn(target, sender);
            }
            case "remove" -> {
                if (args.length > 1 && args[1].equalsIgnoreCase("all")) {
                    sender.sendMessage("§aУдалено мимиков: " + manager.removeAll());
                    return true;
                }
                Player target = resolve(sender, args);
                if (target == null) return true;
                Mimic m = manager.byTarget(target.getUniqueId());
                if (m == null) sender.sendMessage("§cУ игрока нет мимика.");
                else {
                    m.despawn(true);
                    sender.sendMessage("§aМимик удалён.");
                }
            }
            case "info" -> {
                Player target = resolve(sender, args);
                if (target == null) return true;
                Mimic m = manager.byTarget(target.getUniqueId());
                sender.sendMessage("§e" + target.getName() + "§7: фраз за час — §f" + phrases.count(target.getUniqueId())
                        + "§7, мимик — §f" + (m == null ? "нет" : m.state().name() + " (облик: " + m.disguiseName() + ")")
                        + "§7, голосовой чат — §f" + (voice.ready() ? "подключён" : "не готов"));
            }
            case "reload" -> {
                reloadConfig();
                settings = Settings.load(getConfig());
                phrases.setSettings(settings);
                manager.restartTimer();
                sender.sendMessage("§aКонфиг перезагружен.");
            }
            default -> sender.sendMessage("§cНеизвестная подкоманда.");
        }
        return true;
    }

    private Player resolve(CommandSender sender, String[] args) {
        if (args.length > 1) {
            Player p = Bukkit.getPlayerExact(args[1]);
            if (p == null) sender.sendMessage("§cИгрок не найден.");
            return p;
        }
        if (sender instanceof Player p) return p;
        sender.sendMessage("§cУкажите игрока.");
        return null;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String s : List.of("roll", "spawn", "remove", "info", "reload")) if (s.startsWith(args[0].toLowerCase())) out.add(s);
        } else if (args.length == 2 && !args[0].equalsIgnoreCase("reload")) {
            if (args[0].equalsIgnoreCase("remove")) out.add("all");
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase().startsWith(args[1].toLowerCase())) out.add(p.getName());
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- доступ

    public Settings settings() { return settings; }
    public PhraseStore phrases() { return phrases; }
    public VoiceBridge voice() { return voice; }
    public SkinService skins() { return skins; }
    public MimicManager manager() { return manager; }
    public NamespacedKey key() { return key; }
}

package dev.lovelace.loveleaderboards.commands;

import dev.lovelace.loveleaderboards.LoveLeaderboards;
import dev.lovelace.loveleaderboards.models.Category;
import dev.lovelace.loveleaderboards.models.LeaderboardStand;
import dev.lovelace.loveleaderboards.utils.TextUtil;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;

/**
 * Единая административная команда плагина: {@code /loveleaderboardsadmin <subcommand>}.
 * <p>
 * Раньше все эти подкоманды (reload, stand, add, set и т.д.) жили под именем
 * {@code /leaderboardadmin}, которое не соответствует принятому в экосистеме Love* стилю
 * единой родительской admin-команды {@code love<plugin>admin}. Старое имя (и его алиасы
 * {@code lba}, {@code lbadmin}) оставлено зарегистрированным — см. {@link LeaderboardAdminRedirectCommand} —
 * и просто перенаправляет игрока сюда, а не пропадает без объяснений.
 */
public class LoveLeaderboardsAdminCommand implements TabExecutor {
    private final LoveLeaderboards plugin;

    public LoveLeaderboardsAdminCommand(LoveLeaderboards plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        // Silent on purpose: a command the sender cannot use is simply not theirs.
        if (!sender.hasPermission("loveleaderboards.admin")) {
            return true;
        }

        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            sendHelp(sender);
            return true;
        }

        String sub = args[0].toLowerCase();

        switch (sub) {
            case "stand" -> handleStandSubcommand(sender, args);
            case "reload" -> {
                plugin.reloadConfig();
                if (plugin.getHeadManager() != null) {
                    plugin.getHeadManager().reloadHeads();
                }
                plugin.getCategoryManager().loadCategories();
                if (plugin.getLeaderboardManager() != null) {
                    plugin.getLeaderboardManager().invalidateAllCaches();
                }
                dev.lovelace.loveleaderboards.utils.ItemBuilder.clearCaches();
                dev.lovelace.loveleaderboards.gui.GuiNavigationManager.clearAllHistory();
                if (plugin.getHallOfFameManager() != null) {
                    plugin.getHallOfFameManager().updateAllStands();
                }
                sender.sendMessage("§a[LoveLeaderboards] Конфигурация (config.yml и heads.yml), категории, кэши и стенды Зала Славы успешно перезагружены.");
            }
            case "add" -> handleAdd(sender, args);
            case "set" -> handleSet(sender, args);
            case "createstand" -> handleCreateStand(sender, args);
            case "removestand" -> handleRemoveStand(sender, args);
            case "reloadstands" -> {
                if (plugin.getHallOfFameManager() != null) {
                    plugin.getHallOfFameManager().updateAllStands();
                }
                sender.sendMessage("§a[LoveLeaderboards] Стенды Зала Славы обновлены.");
            }
            case "cache-clear" -> {
                if (plugin.getLeaderboardManager() != null) {
                    plugin.getLeaderboardManager().invalidateAllCaches();
                }
                dev.lovelace.loveleaderboards.utils.ItemBuilder.clearCaches();
                dev.lovelace.loveleaderboards.gui.GuiNavigationManager.clearAllHistory();
                sender.sendMessage("§a[LoveLeaderboards] Все кэши лидербордов и интерфейсов очищены.");
            }
            case "reset-monthly" -> {
                Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                    plugin.getDatabaseManager().resetMonthlyLeaderboards();
                    sender.sendMessage("§a[LoveLeaderboards] Месячные лидерборды сброшены.");
                });
            }
            case "give-rewards" -> {
                Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                    boolean paid = plugin.getRewardsManager().issueMonthlyRewards();
                    sender.sendMessage(paid ? "§a[LoveLeaderboards] Ежемесячные награды за прошлый месяц выданы."
                            : "§e[LoveLeaderboards] Награды за прошлый месяц уже выданы или отключены.");
                });
            }
            case "removeclan" -> {
                if (args.length < 2) {
                    sender.sendMessage("§cИспользование: /loveleaderboardsadmin removeclan <имя_клана/UUID>");
                    return true;
                }
                String clanTarget = args[1];
                plugin.getLeaderboardManager().removeClan(clanTarget, clanTarget);
                sender.sendMessage("§a[LoveLeaderboards] Клан '" + clanTarget + "' удален из базы данных и кэша лидербордов.");
            }
            case "cleanup-clans" -> {
                Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                    plugin.getLeaderboardManager().invalidateAllCaches();
                    sender.sendMessage("§a[LoveLeaderboards] Очистка распущенных кланов выполнена.");
                });
            }
            default -> sendHelp(sender);
        }

        return true;
    }

    private void handleStandSubcommand(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sendStandHelp(sender);
            return;
        }

        String action = args[1].toLowerCase();
        switch (action) {
            case "create" -> {
                String[] createArgs = new String[args.length - 1];
                System.arraycopy(args, 1, createArgs, 0, createArgs.length);
                handleCreateStand(sender, createArgs);
            }
            case "remove" -> {
                if (args.length < 3) {
                    sender.sendMessage("§cИспользование: /loveleaderboardsadmin stand remove <id>");
                    return;
                }
                String id = args[2];
                if (plugin.getHallOfFameManager().removeStand(id)) {
                    sender.sendMessage("§a✔ Стенд '" + id + "' успешно удален.");
                } else {
                    sender.sendMessage("§cСтенд '" + id + "' не найден.");
                }
            }
            case "list" -> {
                Collection<LeaderboardStand> stands = plugin.getHallOfFameManager().getAllStands();
                if (stands.isEmpty()) {
                    sender.sendMessage("§e[Зал Славы] Стенды еще не созданы.");
                    return;
                }
                sender.sendMessage("§6===========================================");
                sender.sendMessage("§6★ Список стендов Зала Славы (" + stands.size() + ") ★");
                for (LeaderboardStand s : stands) {
                    Location loc = s.getLocation();
                    String catName = plugin.getCategoryManager().getCategory(s.getCategory())
                        .map(Category::displayName).orElse(s.getCategory());
                    sender.sendMessage("§e• " + s.getId() + " §7| Категория: §a" + catName + " §7| Место в топе: §e#" + s.getPosition()
                        + " §7| Период: §f" + s.getCurrentPeriod() + " §7(Мир: " + loc.getWorld().getName() + " X:" + loc.getBlockX() + " Y:" + loc.getBlockY() + " Z:" + loc.getBlockZ() + ")");
                }
                sender.sendMessage("§6===========================================");
            }
            case "move" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage("§cТолько игроки могут переносить стенды.");
                    return;
                }
                if (args.length < 3) {
                    player.sendMessage("§cИспользование: /loveleaderboardsadmin stand move <id> — стенд переедет на вашу позицию");
                    return;
                }
                if (plugin.getHallOfFameManager().moveStand(args[2], player.getLocation())) {
                    player.sendMessage("§a✔ Стенд '" + args[2] + "' перенесён сюда.");
                } else {
                    player.sendMessage("§cСтенд '" + args[2] + "' не найден.");
                }
            }
            case "tp" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage("§cТолько игроки могут телепортироваться к стенду.");
                    return;
                }
                if (args.length < 3) {
                    player.sendMessage("§cИспользование: /loveleaderboardsadmin stand tp <id>");
                    return;
                }
                String id = args[2];
                LeaderboardStand s = plugin.getHallOfFameManager().getStandById(id);
                if (s == null) {
                    player.sendMessage("§cСтенд '" + id + "' не найден!");
                    return;
                }
                player.teleport(s.getLocation());
                player.sendMessage("§aТелепортированы к стенду '" + id + "'.");
            }
            case "info" -> {
                if (args.length < 3) {
                    sender.sendMessage("§cИспользование: /loveleaderboardsadmin stand info <id>");
                    return;
                }
                String id = args[2];
                LeaderboardStand s = plugin.getHallOfFameManager().getStandById(id);
                if (s == null) {
                    sender.sendMessage("§cСтенд '" + id + "' не найден.");
                    return;
                }
                Location loc = s.getLocation();
                sender.sendMessage("§6=== Данные стенда: " + id + " ===");
                sender.sendMessage("§f• Категория: §a" + s.getCategory());
                sender.sendMessage("§f• Позиция (место): §e#" + s.getPosition());
                sender.sendMessage("§f• Текущий период: §b" + s.getCurrentPeriod());
                sender.sendMessage("§f• Оформление: §e" + (plugin.getHallOfFameManager().isClanStand(s) ? "знамя клана"
                        : s.hasNpc() ? "NPC " + s.getNpcProvider() + ":" + s.getNpcKey() : "без NPC"));
                sender.sendMessage("§f• Локация: §7" + loc.getWorld().getName() + " (" + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ() + ")");
            }
            case "reload" -> {
                plugin.getHallOfFameManager().updateAllStands();
                if (plugin.getStandVisibility() != null) plugin.getStandVisibility().start();
                sender.sendMessage("§aСтенды Зала Славы обновлены.");
            }
            default -> sendStandHelp(sender);
        }
    }

    private void handleCreateStand(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("§cТолько игроки могут создавать стенды.");
            return;
        }
        if (args.length < 2) {
            player.sendMessage("§cИспользование: /loveleaderboardsadmin stand create <категория> [место] [alltime|temporary|all]");
            player.sendMessage("§7Пример: /loveleaderboardsadmin stand create kills — первое свободное место, тип all");
            player.sendMessage("§7Старая форма тоже работает: createstand <alltime|temporary|all> <категория> [место]");
            return;
        }

        // Old form: <type> <category> [position]; new form: <category> [position] [type].
        boolean oldForm = isStandType(args[1]) && args.length >= 3;
        String type = "all";
        String category;
        Integer wanted = null;
        if (oldForm) {
            type = args[1].toLowerCase();
            category = args[2].toLowerCase();
            if (args.length >= 4) wanted = parsePosition(args[3]);
        } else {
            category = args[1].toLowerCase();
            for (int i = 2; i < args.length; i++) {
                if (isStandType(args[i])) {
                    type = args[i].toLowerCase();
                } else {
                    wanted = parsePosition(args[i]);
                    if (wanted == null) {
                        player.sendMessage("§cНе понял '" + args[i] + "': нужно место (целое от 1) или тип alltime/temporary/all.");
                        return;
                    }
                }
            }
        }

        if (plugin.getCategoryManager().getCategory(category).isEmpty()) {
            player.sendMessage("§cКатегория '" + category + "' не найдена! Доступные категории:");
            player.sendMessage("§7" + plugin.getCategoryManager().getAllCategories().stream().map(Category::name).toList());
            return;
        }
        int position = wanted != null ? wanted : plugin.getHallOfFameManager().nextFreePosition(category);
        if (position < 1) {
            player.sendMessage("§cМесто в топе должно быть от 1.");
            return;
        }

        String id = plugin.getHallOfFameManager().nextFreeId();

        boolean created = plugin.getHallOfFameManager().createStand(id, player.getLocation(), category, position, type);
        if (created) {
            String catDisplayName = plugin.getCategoryManager().getCategory(category).map(Category::displayName).orElse(category);
            player.sendMessage("§6===========================================");
            player.sendMessage("§a✔ Стенд Зала Славы '§e" + id + "§a' успешно создан!");
            player.sendMessage("§f• Категория: §a" + catDisplayName + " §7(" + category + ")");
            player.sendMessage("§f• Тип: §e" + type);
            player.sendMessage("§f• Позиция в топе: §e#" + position + " §7(например, #1 = 1-е место на пьедестале)");
            player.sendMessage("§f• Локация: §7" + player.getLocation().getWorld().getName() + " (" + player.getLocation().getBlockX() + ", " + player.getLocation().getBlockY() + ", " + player.getLocation().getBlockZ() + ")");
            player.sendMessage("§7(Игроки могут нажимать ПКМ по стенду/NPC для открытия главного меню лидерборда)");
            player.sendMessage("§6===========================================");
        } else {
            player.sendMessage("§cОшибка при создании стенда!");
        }
    }

    private static boolean isStandType(String s) {
        return s.equalsIgnoreCase("alltime") || s.equalsIgnoreCase("temporary") || s.equalsIgnoreCase("all");
    }

    /** Position from an argument; null for anything that is not a positive whole number. */
    private static Integer parsePosition(String s) {
        try {
            int n = Integer.parseInt(s);
            return n >= 1 ? n : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void handleRemoveStand(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage("§cИспользование: /loveleaderboardsadmin removestand <id>");
            return;
        }
        String id = args[1];
        if (plugin.getHallOfFameManager().removeStand(id)) {
            sender.sendMessage("§a[LoveLeaderboards] Стенд Зала Славы '" + id + "' удален!");
        } else {
            sender.sendMessage("§cСтенд с ID '" + id + "' не найден.");
        }
    }

    private void handleAdd(CommandSender sender, String[] args) {
        if (args.length < 5) {
            sender.sendMessage("§cИспользование: /loveleaderboardsadmin add <player|clan> <ник/id> <категория> <количество>");
            return;
        }
        String type = args[1].toLowerCase();
        String id = args[2];
        String category = args[3].toLowerCase();
        double amount;
        try {
            amount = Double.parseDouble(args[4]);
            if (Double.isNaN(amount) || Double.isInfinite(amount)) {
                sender.sendMessage("§cЗначение не может быть NaN или бесконечностью!");
                return;
            }
        } catch (NumberFormatException e) {
            sender.sendMessage("§cНекорректное значение количества!");
            return;
        }

        if (plugin.getCategoryManager().getCategory(category).isEmpty()) {
            sender.sendMessage("§cКатегория '" + category + "' не найдена!");
            return;
        }

        if (type.equals("player")) {
            // Cached profiles only: the String overload may block the main thread on Mojang and invents a UUID for an unknown name.
            OfflinePlayer target = Bukkit.getOfflinePlayerIfCached(id);
            if (target == null) {
                sender.sendMessage("§cИгрок '" + id + "' не найден!");
                return;
            }
            plugin.getLeaderboardManager().updatePlayerScore(target.getUniqueId(), target.getName() == null ? id : target.getName(), category, amount);
            sender.sendMessage("§a[LoveLeaderboards] Игроку §e" + id + " §aдобавлено §e" + amount + " §aв категорию §e" + category + "§a.");
        } else if (type.equals("clan")) {
            plugin.getLeaderboardManager().updateClanScore(id, id, category, amount);
            sender.sendMessage("§a[LoveLeaderboards] Клану §e" + id + " §aдобавлено §e" + amount + " §aв категорию §e" + category + "§a.");
        } else {
            sender.sendMessage("§cТип должен быть 'player' или 'clan'!");
        }
    }

    private void handleSet(CommandSender sender, String[] args) {
        if (args.length < 5) {
            sender.sendMessage("§cИспользование: /loveleaderboardsadmin set <player|clan> <ник/id> <категория> <значение>");
            return;
        }
        String type = args[1].toLowerCase();
        String id = args[2];
        String category = args[3].toLowerCase();
        double score;
        try {
            score = Double.parseDouble(args[4]);
            if (Double.isNaN(score) || Double.isInfinite(score)) {
                sender.sendMessage("§cЗначение не может быть NaN или бесконечностью!");
                return;
            }
        } catch (NumberFormatException e) {
            sender.sendMessage("§cНекорректное значение счета!");
            return;
        }

        if (plugin.getCategoryManager().getCategory(category).isEmpty()) {
            sender.sendMessage("§cКатегория '" + category + "' не найдена!");
            return;
        }

        if (type.equals("player")) {
            // Cached profiles only: the String overload may block the main thread on Mojang and invents a UUID for an unknown name.
            OfflinePlayer target = Bukkit.getOfflinePlayerIfCached(id);
            if (target == null) {
                sender.sendMessage("§cИгрок '" + id + "' не найден!");
                return;
            }
            plugin.getLeaderboardManager().setPlayerScore(target.getUniqueId(), target.getName() == null ? id : target.getName(), category, score);
            sender.sendMessage("§a[LoveLeaderboards] Игроку §e" + id + " §aустановлен счет §e" + score + " §aв категории §e" + category + "§a.");
        } else if (type.equals("clan")) {
            plugin.getLeaderboardManager().setClanScore(id, id, category, score);
            sender.sendMessage("§a[LoveLeaderboards] Клану §e" + id + " §aустановлен счет §e" + score + " §aв категории §e" + category + "§a.");
        } else {
            sender.sendMessage("§cТип должен быть 'player' или 'clan'!");
        }
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage(TextUtil.helpHeader("LoveLeaderboards Admin Помощь"));
        sender.sendMessage(TextUtil.helpLine("/loveleaderboardsadmin createstand <alltime|temporary|all> <категория> [место]", "Создать NPC/стенд"));
        sender.sendMessage(TextUtil.helpLine("/loveleaderboardsadmin stand list", "Посмотреть список созданных стендов"));
        sender.sendMessage(TextUtil.helpLine("/loveleaderboardsadmin stand remove <id>", "Удалить стенд"));
        sender.sendMessage(TextUtil.helpLine("/loveleaderboardsadmin stand tp <id>", "Телепортироваться к стенду"));
        sender.sendMessage(TextUtil.helpLine("/loveleaderboardsadmin stand info <id>", "Подробная информация о стенде"));
        sender.sendMessage(TextUtil.helpLine("/loveleaderboardsadmin add <player|clan> <ник/id> <категория> <кол-во>", "Добавить очки"));
        sender.sendMessage(TextUtil.helpLine("/loveleaderboardsadmin set <player|clan> <ник/id> <категория> <счет>", "Установить очки"));
        sender.sendMessage(TextUtil.helpLine("/loveleaderboardsadmin reset-monthly", "Сбросить месячные топы"));
        sender.sendMessage(TextUtil.helpLine("/loveleaderboardsadmin give-rewards", "Выдать ежемесячные награды"));
        sender.sendMessage(TextUtil.helpLine("/loveleaderboardsadmin cache-clear", "Очистить кэш в памяти"));
        sender.sendMessage(TextUtil.helpLine("/loveleaderboardsadmin reload", "Перезагрузить конфиг и стенды"));
        sender.sendMessage(TextUtil.helpFooter());
    }

    private void sendStandHelp(CommandSender sender) {
        sender.sendMessage(TextUtil.helpHeader("LoveLeaderboards Стенды Помощь"));
        sender.sendMessage(TextUtil.helpLine("/loveleaderboardsadmin stand create <категория> [место] [alltime|temporary|all]", "Создать стенд на вашей позиции (место по умолчанию — первое свободное)"));
        sender.sendMessage(TextUtil.helpLine("/loveleaderboardsadmin stand move <id>", "Перенести стенд на вашу позицию"));
        sender.sendMessage(TextUtil.helpLine("/loveleaderboardsadmin stand list", "Список всех стендов"));
        sender.sendMessage(TextUtil.helpLine("/loveleaderboardsadmin stand info <id>", "Информация о стенде"));
        sender.sendMessage(TextUtil.helpLine("/loveleaderboardsadmin stand tp <id>", "Телепорт к стенду"));
        sender.sendMessage(TextUtil.helpLine("/loveleaderboardsadmin stand remove <id>", "Удалить стенд"));
        sender.sendMessage(TextUtil.helpLine("/loveleaderboardsadmin stand reload", "Обновить визуалы стендов"));
        sender.sendMessage(TextUtil.helpFooter());
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (!sender.hasPermission("loveleaderboards.admin")) {
            return List.of();
        }

        if (args.length == 1) {
            return filter(Arrays.asList("stand", "add", "set", "createstand", "removestand", "reloadstands", "reset-monthly", "give-rewards", "cache-clear", "reload", "help"), args[0]);
        }

        String sub = args[0].toLowerCase();

        if (sub.equals("stand")) {
            if (args.length == 2) {
                return filter(Arrays.asList("create", "remove", "list", "tp", "info", "move", "reload"), args[1]);
            }
            String action = args[1].toLowerCase();
            if (action.equals("create")) {
                if (args.length == 3) {
                    List<String> first = new ArrayList<>(plugin.getCategoryManager().getAllCategories().stream().map(Category::name).toList());
                    first.addAll(List.of("alltime", "temporary", "all"));
                    return filter(first, args[2]);
                }
                boolean oldForm = isStandType(args[2]);
                if (args.length == 4) return oldForm
                        ? filter(plugin.getCategoryManager().getAllCategories().stream().map(Category::name).toList(), args[3])
                        : filter(Arrays.asList("1", "2", "3", "alltime", "temporary", "all"), args[3]);
                if (args.length == 5) return oldForm ? filter(Arrays.asList("1", "2", "3"), args[4]) : filter(List.of("alltime", "temporary", "all"), args[4]);
            }
            if (action.equals("remove") || action.equals("tp") || action.equals("info") || action.equals("move")) {
                if (args.length == 3) {
                    return filter(plugin.getHallOfFameManager().getAllStands().stream().map(LeaderboardStand::getId).toList(), args[2]);
                }
            }
        }

        if (sub.equals("add") || sub.equals("set")) {
            if (args.length == 2) {
                return filter(Arrays.asList("player", "clan"), args[1]);
            }
            if (args.length == 3) {
                if (args[1].equalsIgnoreCase("player")) {
                    return filter(Bukkit.getOnlinePlayers().stream().map(Player::getName).toList(), args[2]);
                }
                return filter(List.of("<clan_id>"), args[2]);
            }
            if (args.length == 4) {
                return filter(plugin.getCategoryManager().getAllCategories().stream().map(Category::name).toList(), args[3]);
            }
            if (args.length == 5) {
                return filter(Arrays.asList("1", "5", "10", "50", "100", "500", "1000"), args[4]);
            }
        }

        if (sub.equals("createstand")) {
            if (args.length == 2) {
                return filter(List.of("alltime", "temporary", "all"), args[1]);
            }
            if (args.length == 3) {
                return filter(plugin.getCategoryManager().getAllCategories().stream().map(Category::name).toList(), args[2]);
            }
            if (args.length == 4) {
                return filter(Arrays.asList("1", "2", "3"), args[3]);
            }
        }

        if (sub.equals("removestand")) {
            if (args.length == 2) {
                return filter(plugin.getHallOfFameManager().getAllStands().stream().map(LeaderboardStand::getId).toList(), args[1]);
            }
        }

        return List.of();
    }

    private List<String> filter(List<String> list, String input) {
        String lower = input.toLowerCase();
        List<String> result = new ArrayList<>();
        for (String s : list) {
            if (s.toLowerCase().startsWith(lower)) {
                result.add(s);
            }
        }
        return result;
    }
}

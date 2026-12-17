package ru.BirkaSQ.command.commands;

import ru.BirkaSQ.GrimAPI;
import ru.BirkaSQ.command.BuildableCommand;
import ru.BirkaSQ.platform.api.manager.cloud.CloudPlatformCommandArguments;
import ru.BirkaSQ.platform.api.sender.Sender;
import ru.BirkaSQ.platform.api.Platform;
import ru.BirkaSQ.utils.anticheat.AdminMessageFormatter;
import net.kyori.adventure.text.event.ClickEvent;
import java.util.Map;
import java.util.regex.Pattern;
import ru.BirkaSQ.utils.anticheat.MessageUtil;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.description.Description;
import org.jetbrains.annotations.NotNull;

public class GrimHelp implements BuildableCommand {
    private static final Pattern COMMAND = Pattern.compile("^/banticheat (\\w+)");
    private static final Map<String, String> PERMISSIONS = Map.of(
            "brands", "brand", "perf", "performance", "stopspectating", "spectate"
    );
    @Override
    public void register(CommandManager<Sender> commandManager, CloudPlatformCommandArguments arguments) {
        commandManager.command(
                commandManager.commandBuilder("banticheat", "bac")
                        .permission("banticheat.help")
                        .handler(this::handleHelp)
        );
        commandManager.command(
                commandManager.commandBuilder("banticheat", "bac")
                        .literal("help", Description.of("Display help information"))
                        .permission("banticheat.help")
                        .handler(this::handleHelp)
        );
    }

    private void handleHelp(@NotNull CommandContext<Sender> context) {
        Sender sender = context.sender();

        sender.sendMessage(AdminMessageFormatter.message("admin.help.title", "{prefix}&fКоманды модерации"));
        sendEntry(sender, "status", "status", "Статус античита");
        sendEntry(sender, "inspect", "inspect <игрок>", "Карточка игрока");
        if (sender.isPlayer() && sender.hasPermission("banticheat.alerts")) {
            sendEntry(sender, "watch", "watch <игрок|stop>", "Фильтр оповещений по одному игроку");
        }
        sendEntry(sender, "alerts", "alerts <all|off>", "Управление оповещениями");
        sendEntry(sender, "train", "train", "Разметка тренировочных боёв KillAura");
        sendEntry(sender, "reload", "reload", "Проверка и перезагрузка настроек");
        if (GrimAPI.INSTANCE.getPlatform() != Platform.FABRIC && sender.isPlayer()) {
            sendEntry(sender, "menu", "menu", "Меню модерации");
            sendEntry(sender, "suspects", "suspects", "Список подозреваемых");
        }

        for (String string : GrimAPI.INSTANCE.getConfigManager().getConfig().getStringList("help")) {
            if (string == null) continue;
            var matcher = COMMAND.matcher(string);
            if (matcher.find()) {
                String command = matcher.group(1);
                if (!sender.hasPermission("banticheat." + PERMISSIONS.getOrDefault(command, command))) continue;
            }
            string = MessageUtil.replacePlaceholders(sender, string);
            sender.sendMessage(MessageUtil.miniMessage(string));
        }
    }
    private static void sendEntry(Sender sender, String permission, String usage, String description) {
        if (!sender.hasPermission("banticheat." + permission)) return;
        String suffix = usage.split(" ", 2)[0];
        sender.sendMessage(AdminMessageFormatter.message("admin.help.entry", "&8» &e{command} &8— &7{description}",
                        "command", "/bac " + usage, "description", description)
                .clickEvent(ClickEvent.suggestCommand("/bac " + suffix + " ")));
    }
}

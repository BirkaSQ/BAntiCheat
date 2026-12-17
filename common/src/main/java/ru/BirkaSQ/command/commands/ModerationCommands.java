package ru.BirkaSQ.command.commands;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.parser.standard.StringParser;
import org.incendo.cloud.suggestion.Suggestion;
import org.incendo.cloud.suggestion.SuggestionProvider;
import ru.BirkaSQ.GrimAPI;
import ru.BirkaSQ.command.BuildableCommand;
import ru.BirkaSQ.checks.impl.combat.KillAura;
import ru.BirkaSQ.manager.SuspectTracker.Suspect;
import ru.BirkaSQ.platform.api.manager.cloud.CloudPlatformCommandArguments;
import ru.BirkaSQ.platform.api.player.PlatformPlayer;
import ru.BirkaSQ.platform.api.sender.Sender;
import ru.BirkaSQ.player.GrimPlayer;
import ru.BirkaSQ.utils.anticheat.AdminMessageFormatter;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.UUID;

public final class ModerationCommands implements BuildableCommand {
    @Override
    public void register(CommandManager<Sender> manager, CloudPlatformCommandArguments arguments) {
        var targets = SuggestionProvider.<Sender>blocking((context, input) -> {
            var names = new LinkedHashSet<String>();
            GrimAPI.INSTANCE.getPlayerDataManager().getEntries().forEach(player -> names.add(player.getName()));
            GrimAPI.INSTANCE.getSuspectTracker().snapshot().forEach(suspect -> names.add(suspect.name()));
            String remaining = input.remainingInput();
            String prefix = remaining == null ? "" : remaining.toLowerCase(Locale.ROOT);
            return names.stream().filter(name -> name != null && name.toLowerCase(Locale.ROOT).startsWith(prefix))
                    .limit(30).map(Suggestion::suggestion).toList();
        });
        manager.command(manager.commandBuilder("banticheat", "bac").literal("status")
                .permission("banticheat.status").handler(context -> status(context.sender())));
        manager.command(manager.commandBuilder("banticheat", "bac").literal("inspect")
                .permission("banticheat.inspect").required("target", StringParser.stringParser(), targets)
                .handler(context -> inspect(context.sender(), context.get("target"))));
        manager.command(manager.commandBuilder("banticheat", "bac").literal("watch").literal("stop")
                .permission("banticheat.watch").handler(context -> stopWatch(context.sender())));
        manager.command(manager.commandBuilder("banticheat", "bac").literal("watch")
                .permission("banticheat.watch").required("target", StringParser.stringParser(), targets)
                .handler(context -> watch(context.sender(), context.get("target"))));
    }

    private void status(Sender sender) {
        GrimAPI api = GrimAPI.INSTANCE;
        boolean experimental = api.getConfigManager().getConfig().getBooleanElse("experimental-checks", false);
        sender.sendMessage(AdminMessageFormatter.message("admin.status", "{prefix} &fСтатус сервера")
                .append(Component.text("\nВерсия: " + api.getExternalAPI().getGrimVersion()
                        + "\nИгроков под проверкой: " + api.getPlayerDataManager().size()
                        + "\nЭкспериментальные проверки: " + (experimental ? "включены" : "выключены")
                        + "\nВ списке подозреваемых: " + api.getSuspectTracker().snapshot().size(), NamedTextColor.GRAY)));
    }

    private void inspect(Sender sender, String target) {
        Target player = find(target);
        if (player == null) {
            unknown(sender);
            return;
        }
        GrimPlayer online = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(player.uuid());
        Suspect suspect = player.suspect();
        Component card = AdminMessageFormatter.message("admin.inspect", "{prefix}&7Карточка игрока &f{player}", "player", player.name())
                .append(Component.text(online == null ? "\nДанные клиента сейчас недоступны"
                        : "\nПинг: " + online.getTransactionPing() + " мс · Клиент: " + online.getClientVersion().getReleaseName(), NamedTextColor.GRAY))
                .append(Component.text("\nСрабатываний в списке: " + (suspect == null ? 0 : suspect.flags()), NamedTextColor.GRAY));
        if (suspect != null) {
            card = card.append(Component.text("\nПоследняя проверка: " + suspect.lastCheck()
                    + " · " + AdminMessageFormatter.formatDate(suspect.lastFlag()), NamedTextColor.GRAY));
        }
        if (online != null) {
            KillAura detector = online.checkManager.get(KillAura.class);
            KillAura.RotationReport report = detector.recentRotation();
            if (report != null) {
                var motion = report.motion();
                Component details = AdminMessageFormatter.designMessage("rotation.details",
                        "aim", report.aim(), "hitbox", report.hitbox(), "switch", report.switching(),
                        "speed", decimal(motion.speed(), 1), "acceleration", decimal(motion.acceleration(), 1),
                        "jerk", decimal(motion.jerk(), 1), "error", decimal(motion.aimError(), 2), "ping", report.ping());
                if (motion.normalizedStep() >= 0) {
                    details = details.append(AdminMessageFormatter.designMessage("rotation.normalized",
                            "steps", decimal(motion.normalizedStep(), 1)));
                }
                card = card.append(AdminMessageFormatter.designMessage("rotation.title")
                        .hoverEvent(HoverEvent.showText(details)));
            }
        }
        if (sender.hasPermission("banticheat.history")) {
            card = card.append(button("admin.buttons.history", "История", "/banticheat history player " + player.uuid()));
        }
        if (sender.isPlayer() && sender.hasPermission("banticheat.watch") && sender.hasPermission("banticheat.alerts")) {
            card = card.append(button("admin.buttons.watch", "Оповещения об игроке", "/banticheat watch " + player.uuid()));
        }
        if (sender.hasPermission("banticheat.train")) {
            var recording = GrimAPI.INSTANCE.getCombatTraining().recording(player.uuid(), System.nanoTime());
            if (recording != null) {
                card = card.append(Component.text("\nЗапись боя: " + recording.label() + " · " + recording.id(), NamedTextColor.YELLOW));
            }
        }
        sender.sendMessage(card);
    }

    private static String decimal(double number, int places) {
        return String.format(Locale.ROOT, "%." + places + "f", number);
    }

    private static Component button(String key, String label, String command) {
        return AdminMessageFormatter.message(key, " &8[&e" + label + "&8]").clickEvent(ClickEvent.runCommand(command));
    }

    private void watch(Sender sender, String target) {
        PlatformPlayer viewer = sender.getPlatformPlayer();
        if (viewer == null || !sender.hasPermission("banticheat.alerts")) {
            sender.sendMessage(AdminMessageFormatter.message("admin.watch-unavailable",
                    "{prefix} &cПодписка доступна игрокам с правом banticheat.alerts."));
            return;
        }
        Target player = find(target);
        if (player == null) {
            unknown(sender);
            return;
        }
        GrimAPI.INSTANCE.getAlertManager().watch(viewer, player.uuid());
        sender.sendMessage(AdminMessageFormatter.message("admin.watch",
                        "{prefix}&7Оповещения только об игроке &f{player}", "player", player.name())
                .append(button("admin.buttons.unwatch", "Снять фильтр", "/banticheat watch stop")));
    }

    private void stopWatch(Sender sender) {
        PlatformPlayer viewer = sender.getPlatformPlayer();
        if (viewer == null || !GrimAPI.INSTANCE.getAlertManager().isWatching(viewer)) {
            sender.sendMessage(AdminMessageFormatter.message("admin.watch-none", "{prefix} &7Активной подписки нет."));
            return;
        }
        GrimAPI.INSTANCE.getAlertManager().clearWatch(viewer);
        sender.sendMessage(AdminMessageFormatter.message("admin.watch-stopped", "{prefix} &fФильтр оповещений снят."));
    }

    private static void unknown(Sender sender) {
        sender.sendMessage(AdminMessageFormatter.message("admin.player-not-found",
                "{prefix} &cИгрок не найден среди проверяемых игроков и недавних срабатываний."));
    }

    private static Target find(String input) {
        GrimAPI api = GrimAPI.INSTANCE;
        var suspects = api.getSuspectTracker().snapshot();
        for (GrimPlayer player : api.getPlayerDataManager().getEntries()) {
            UUID uuid = player.getUniqueId();
            if (uuid.toString().equalsIgnoreCase(input) || player.getName().equalsIgnoreCase(input)) {
                Suspect suspect = suspects.stream().filter(entry -> entry.uuid().equals(uuid)).findFirst().orElse(null);
                return new Target(uuid, player.getName(), suspect);
            }
        }
        for (Suspect suspect : suspects) {
            if (suspect.uuid().toString().equalsIgnoreCase(input) || suspect.name().equalsIgnoreCase(input)) {
                return new Target(suspect.uuid(), suspect.name(), suspect);
            }
        }
        return null;
    }

    private record Target(UUID uuid, String name, Suspect suspect) {}
}

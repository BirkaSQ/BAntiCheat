package ru.BirkaSQ.command.commands;

import ru.BirkaSQ.GrimAPI;
import ru.BirkaSQ.command.BuildableCommand;
import ru.BirkaSQ.manager.AlertManagerImpl;
import ru.BirkaSQ.manager.datastore.PlayerToggleStore;
import ru.BirkaSQ.platform.api.manager.cloud.CloudPlatformCommandArguments;
import ru.BirkaSQ.platform.api.player.PlatformPlayer;
import ru.BirkaSQ.platform.api.sender.Sender;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.description.Description;
import org.jetbrains.annotations.NotNull;

import java.util.Objects;

import ru.BirkaSQ.utils.anticheat.AdminMessageFormatter;

public class GrimAlerts implements BuildableCommand {
    @Override
    public void register(CommandManager<Sender> commandManager, CloudPlatformCommandArguments arguments) {
        commandManager.command(
                commandManager.commandBuilder("banticheat", "bac")
                        .literal("alerts", Description.of("Toggle alerts for the sender"))
                        .permission("banticheat.alerts")
                        .handler(this::handleAlerts)
        );
        commandManager.command(commandManager.commandBuilder("banticheat", "bac")
                .literal("alerts").literal("all").permission("banticheat.alerts")
                .handler(context -> setAlerts(context.sender(), true)));
        commandManager.command(commandManager.commandBuilder("banticheat", "bac")
                .literal("alerts").literal("off").permission("banticheat.alerts")
                .handler(context -> setAlerts(context.sender(), false)));
    }

    private void setAlerts(Sender sender, boolean enabled) {
        AlertManagerImpl alerts = GrimAPI.INSTANCE.getAlertManager();
        PlatformPlayer player = sender.getPlatformPlayer();
        if (player != null) {
            alerts.clearWatch(player);
            alerts.setAlertsEnabled(player, enabled, true);
            GrimAPI.INSTANCE.getDataStoreLifecycle().playerToggleStore()
                    .applyUserToggle(player.getUniqueId(), PlayerToggleStore.KEY_ALERTS, enabled);
        } else if (sender.isConsole()) {
            alerts.setConsoleAlertsEnabled(enabled, true);
        } else {
            return;
        }
        sender.sendMessage(enabled
                ? AdminMessageFormatter.message("admin.alerts-all", "{prefix}&aОповещения: все игроки.")
                : AdminMessageFormatter.message("admin.alerts-off", "{prefix}&7Оповещения выключены."));
    }

    private void handleAlerts(@NotNull CommandContext<Sender> context) {
        Sender sender = context.sender();
        if (sender.isPlayer()) {
            PlatformPlayer player = Objects.requireNonNull(context.sender().getPlatformPlayer(), "player");
            AlertManagerImpl am = GrimAPI.INSTANCE.getAlertManager();
            boolean newState = !am.hasAlertsEnabled(player);
            am.setAlertsEnabled(player, newState, false);
            GrimAPI.INSTANCE.getDataStoreLifecycle().playerToggleStore()
                    .applyUserToggle(player.getUniqueId(), PlayerToggleStore.KEY_ALERTS, newState);
        } else if (sender.isConsole()) {
            GrimAPI.INSTANCE.getAlertManager().toggleConsoleAlerts();
        }
    }
}

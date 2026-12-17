package ru.BirkaSQ.command.commands;

import ru.BirkaSQ.GrimAPI;
import ru.BirkaSQ.command.BuildableCommand;
import ru.BirkaSQ.platform.api.manager.cloud.CloudPlatformCommandArguments;
import ru.BirkaSQ.platform.api.sender.Sender;
import ru.BirkaSQ.utils.anticheat.MessageUtil;
import net.kyori.adventure.text.Component;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.parser.standard.StringParser;
import org.jetbrains.annotations.NotNull;

public class GrimSendAlert implements BuildableCommand {
    @Override
    public void register(CommandManager<Sender> commandManager, CloudPlatformCommandArguments arguments) {
        commandManager.command(
                commandManager.commandBuilder("banticheat", "bac")
                        .literal("sendalert")
                        .permission("banticheat.sendalert")
                        .required("message", StringParser.greedyStringParser())
                        .handler(this::handleSendAlert)
        );
    }

    private void handleSendAlert(@NotNull CommandContext<Sender> context) {
        String string = context.get("message");
        string = MessageUtil.replacePlaceholders((Sender) null, string);
        Component message = MessageUtil.miniMessage(string);
        GrimAPI.INSTANCE.getAlertManager().sendAlert(message, null);
    }
}

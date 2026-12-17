package ru.BirkaSQ.command.commands;

import org.incendo.cloud.Command;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.parser.standard.StringParser;
import org.incendo.cloud.suggestion.SuggestionProvider;
import ru.BirkaSQ.GrimAPI;
import ru.BirkaSQ.checks.impl.combat.killaura.CombatTraining;
import ru.BirkaSQ.command.BuildableCommand;
import ru.BirkaSQ.platform.api.manager.cloud.CloudPlatformCommandArguments;
import ru.BirkaSQ.platform.api.sender.Sender;
import ru.BirkaSQ.player.GrimPlayer;
import ru.BirkaSQ.utils.anticheat.AdminMessageFormatter;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

public final class CombatTrainingCommand implements BuildableCommand {
    @Override
    public void register(CommandManager<Sender> manager, CloudPlatformCommandArguments arguments) {
        var online = arguments.onlinePlayerSuggestions();
        manager.command(root(manager).handler(ctx -> reply(ctx.sender(),
                "/bac train mark <игрок> <cheat|clean> [причина]\n"
                        + "/bac train status [игрок] · /bac train stop <игрок>\n"
                        + "/bac train calibrate · /bac train models · /bac train apply <версия> · /bac train rollback\n"
                        + "/bac train restore · /bac train discard <запись>")));
        manager.command(root(manager).literal("mark")
                .required("player", StringParser.stringParser(), online)
                .required("label", StringParser.stringParser(),
                        SuggestionProvider.blockingStrings((ctx, input) -> List.of("cheat", "clean")))
                .optional("reason", StringParser.greedyStringParser())
                .handler(this::mark));
        manager.command(root(manager).literal("status")
                .optional("player", StringParser.stringParser(), online)
                .handler(this::status));
        manager.command(root(manager).literal("stop").required("player", StringParser.stringParser(), online)
                .handler(ctx -> withPlayerId(ctx, "player", id -> training().finish(id, response(ctx)))));
        manager.command(root(manager).literal("discard").required("capture", StringParser.stringParser())
                .handler(ctx -> withUuid(ctx, "capture", id -> training().discard(id, response(ctx)))));
        manager.command(root(manager).literal("models").handler(ctx -> training().models(response(ctx))));
        manager.command(root(manager).literal("calibrate").handler(ctx -> training().calibrate(response(ctx))));
        manager.command(root(manager).literal("apply").required("version", StringParser.stringParser())
                .handler(ctx -> withUuid(ctx, "version", id -> training().apply(id, response(ctx)))));
        manager.command(root(manager).literal("restore").handler(ctx -> training().restorePrevious(response(ctx))));
        manager.command(root(manager).literal("rollback").handler(ctx -> training().rollback(response(ctx))));
    }

    private static Command.Builder<Sender> root(CommandManager<Sender> manager) {
        return manager.commandBuilder("banticheat", "bac").literal("train").permission("banticheat.train");
    }

    private void mark(CommandContext<Sender> ctx) {
        String target = ctx.get("player");
        GrimPlayer player = find(target);
        if (player == null || !player.supportsEndTick() || player.disableGrim) {
            reply(ctx.sender(), "Нужен подключённый игрок, которого Grim проверяет на Java 1.21.2+.");
            return;
        }

        String label = ctx.get("label");
        if (!label.equalsIgnoreCase("cheat") && !label.equalsIgnoreCase("clean")) {
            reply(ctx.sender(), "Укажите метку cheat или clean.");
            return;
        }
        String reason = ctx.getOrDefault("reason", "");
        if (reason.length() > 200) {
            reply(ctx.sender(), "Причина должна содержать не больше 200 символов.");
            return;
        }
        reply(ctx.sender(), training().mark(player.uuid, player.getName(), ctx.sender().getUniqueId(),
                label.equalsIgnoreCase("cheat"), reason));
        if (GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(player.uuid) != player) training().finish(player.uuid);
    }

    private void status(CommandContext<Sender> ctx) {
        if (ctx.optional("player").isEmpty()) {
            training().status(null, response(ctx));
        } else {
            withPlayerId(ctx, "player", id -> training().status(id, response(ctx)));
        }
    }

    private static void withPlayerId(CommandContext<Sender> ctx, String key, Consumer<UUID> action) {
        String input = ctx.get(key);
        GrimPlayer player = find(input);
        if (player != null) action.accept(player.uuid);
        else withUuid(ctx, key, action);
    }

    private static void withUuid(CommandContext<Sender> ctx, String key, Consumer<UUID> action) {
        UUID id;
        try {
            id = UUID.fromString(ctx.get(key));
        } catch (IllegalArgumentException ex) {
            reply(ctx.sender(), "Игрок не найден или указан неверный UUID.");
            return;
        }
        action.accept(id);
    }

    private static GrimPlayer find(String input) {
        for (GrimPlayer player : GrimAPI.INSTANCE.getPlayerDataManager().getEntries()) {
            if (player.uuid.toString().equalsIgnoreCase(input) || input.equalsIgnoreCase(player.getName())) {
                return player;
            }
        }
        return null;
    }

    private static CombatTraining training() {
        return GrimAPI.INSTANCE.getCombatTraining();
    }

    private static Consumer<String> response(CommandContext<Sender> ctx) {
        Sender sender = ctx.sender();
        return message -> {
            if (sender.isValid()) reply(sender, message);
        };
    }

    private static void reply(Sender sender, String message) {
        sender.sendMessage(AdminMessageFormatter.message("admin.training.message", "{prefix}&7{message}",
                "message", message));
    }
}

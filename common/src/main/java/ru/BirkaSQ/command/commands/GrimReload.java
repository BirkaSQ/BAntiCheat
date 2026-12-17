package ru.BirkaSQ.command.commands;

import ru.BirkaSQ.GrimAPI;
import ru.BirkaSQ.command.BuildableCommand;
import ru.BirkaSQ.manager.config.ConfigManagerFileImpl;
import ru.BirkaSQ.platform.api.manager.cloud.CloudPlatformCommandArguments;
import ru.BirkaSQ.platform.api.sender.Sender;
import ru.BirkaSQ.utils.anticheat.AdminMessageFormatter;
import ru.BirkaSQ.utils.anticheat.LogUtil;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.jetbrains.annotations.NotNull;

import java.util.concurrent.atomic.AtomicBoolean;

public class GrimReload implements BuildableCommand {
    private final AtomicBoolean reloading = new AtomicBoolean();
    @Override
    public void register(CommandManager<Sender> commandManager, CloudPlatformCommandArguments arguments) {
        commandManager.command(
                commandManager.commandBuilder("banticheat", "bac")
                        .literal("reload")
                        .permission("banticheat.reload")
                        .handler(this::handleReload)
        );
    }

    private void handleReload(@NotNull CommandContext<Sender> context) {
        Sender sender = context.sender();

        if (!reloading.compareAndSet(false, true)) {
            sender.sendMessage(AdminMessageFormatter.message("admin.reload.busy", "{prefix}&7Перезагрузка уже выполняется."));
            return;
        }

        sender.sendMessage(AdminMessageFormatter.message("admin.reload.start", "{prefix}&7Проверяю файлы конфигурации..."));
        GrimAPI api = GrimAPI.INSTANCE;
        api.getScheduler().getAsyncScheduler().runNow(api.getGrimPlugin(), () -> {
            try {
                String invalid = ConfigManagerFileImpl.findInvalidYaml();
                if (invalid != null) {
                    reloading.set(false);
                    sender.sendMessage(AdminMessageFormatter.message("admin.reload.invalid",
                            "{prefix}&cОшибка YAML в &f{file}&c. Загруженные настройки сохранены.", "file", invalid));
                    return;
                }
                api.getExternalAPI().reloadAsync().whenComplete((success, error) -> {
                    reloading.set(false);
                    if (error != null) LogUtil.error("Failed to reload BAntiCheat", error);
                    sender.sendMessage(Boolean.TRUE.equals(success)
                            ? AdminMessageFormatter.message("admin.reload.success",
                                    "{prefix}&aКонфигурация и сообщения перезагружены.")
                            : AdminMessageFormatter.message("admin.reload.failed",
                                    "{prefix}&cПерезагрузка не завершилась. Подробности в консоли."));
                });
            } catch (Exception e) {
                reloading.set(false);
                LogUtil.error("Failed to reload BAntiCheat", e);
                sender.sendMessage(AdminMessageFormatter.message("admin.reload.failed",
                        "{prefix}&cПерезагрузка не завершилась. Подробности в консоли."));
            }
        });
    }
}

package ru.BirkaSQ.platform.api;

import ac.grim.grimac.api.plugin.GrimPlugin;
import ru.BirkaSQ.platform.api.command.CommandService;
import ru.BirkaSQ.platform.api.manager.ItemResetHandler;
import ru.BirkaSQ.platform.api.manager.MessagePlaceHolderManager;
import ru.BirkaSQ.platform.api.manager.PermissionRegistrationManager;
import ru.BirkaSQ.platform.api.manager.PlatformPluginManager;
import ru.BirkaSQ.platform.api.player.PlatformPlayerFactory;
import ru.BirkaSQ.platform.api.scheduler.PlatformScheduler;
import ru.BirkaSQ.platform.api.sender.SenderFactory;
import com.github.retrooper.packetevents.PacketEventsAPI;
import org.jetbrains.annotations.NotNull;

public interface PlatformLoader {
    PlatformScheduler getScheduler();

    PlatformPlayerFactory getPlatformPlayerFactory();

    PacketEventsAPI<?> getPacketEvents();

    ItemResetHandler getItemResetHandler();

    CommandService getCommandService();

    SenderFactory<?> getSenderFactory();

    GrimPlugin getPlugin();

    PlatformPluginManager getPluginManager();

    PlatformServer getPlatformServer();

    // Intended for use for platform specific service/API bringup
    // Method will be called when InitManager.load() is called
    void registerAPIService();

    // Used to replace text placeholders in messages
    // Currently only supports PlaceHolderAPI on Bukkit
    @NotNull
    MessagePlaceHolderManager getMessagePlaceHolderManager();

    PermissionRegistrationManager getPermissionManager();
}

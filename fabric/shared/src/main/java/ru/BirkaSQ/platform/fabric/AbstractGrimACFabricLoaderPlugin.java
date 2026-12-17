package ru.BirkaSQ.platform.fabric;

import ru.BirkaSQ.GrimAPI;
import ac.grim.grimac.api.GrimAPIProvider;
import ac.grim.grimac.api.plugin.GrimPlugin;
import ac.grim.grimac.internal.plugin.resolver.GrimExtensionManager;
import ru.BirkaSQ.platform.api.PlatformLoader;
import ru.BirkaSQ.platform.api.PlatformServer;
import ru.BirkaSQ.platform.api.command.CommandService;
import ru.BirkaSQ.platform.api.manager.cloud.CloudPlatformCommandArguments;
import ru.BirkaSQ.platform.api.manager.ItemResetHandler;
import ru.BirkaSQ.platform.api.manager.MessagePlaceHolderManager;
import ru.BirkaSQ.platform.api.manager.PermissionRegistrationManager;
import ru.BirkaSQ.platform.api.manager.PlatformPluginManager;
import ru.BirkaSQ.platform.api.player.PlatformPlayerFactory;
import ru.BirkaSQ.platform.api.scheduler.PlatformScheduler;
import ru.BirkaSQ.platform.api.sender.SenderFactory;
import ru.BirkaSQ.platform.fabric.command.FabricCommandServiceFactory;
import ru.BirkaSQ.platform.fabric.manager.FabricMessagePlaceHolderManager;
import ru.BirkaSQ.platform.fabric.manager.FabricPlatformPluginManager;
import ru.BirkaSQ.platform.fabric.resolver.FabricResolverRegistrar;
import ru.BirkaSQ.platform.fabric.utils.convert.IFabricConversionUtil;
import ru.BirkaSQ.platform.fabric.utils.message.IFabricMessageUtil;
import ru.BirkaSQ.utils.anticheat.LogUtil;
import ru.BirkaSQ.utils.lazy.LazyHolder;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.PacketEventsAPI;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import lombok.Getter;

public abstract class AbstractGrimACFabricLoaderPlugin<
        P extends PlatformPlayerFactory,
        S extends PlatformServer,
        H extends PlatformScheduler,
        F extends SenderFactory<?>,
        I extends ItemResetHandler,
        A extends CloudPlatformCommandArguments
        > implements PlatformLoader {

    protected final LazyHolder<H> scheduler;
    protected final PacketEventsAPI<?> packetEvents = PacketEvents.getAPI();
    protected final LazyHolder<F> senderFactory;
    protected final LazyHolder<I> itemResetHandler;
    protected final LazyHolder<A> commandArguments;
    protected final LazyHolder<CommandService> commandService = LazyHolder.simple(this::createCommandService);
    protected final LazyHolder<? extends PermissionRegistrationManager> permissionManager;
    protected final GrimPlugin plugin;
    @Getter
    protected final PlatformPluginManager pluginManager = new FabricPlatformPluginManager();
    @Getter
    protected final MessagePlaceHolderManager messagePlaceHolderManager = new FabricMessagePlaceHolderManager();
    protected final P playerFactory;
    protected final S platformServer;
    protected final IFabricMessageUtil fabricMessageUtil;
    @Getter
    protected final IFabricConversionUtil fabricConversionUtil;

    protected AbstractGrimACFabricLoaderPlugin(
            LazyHolder<H> scheduler,
            LazyHolder<F> senderFactory,
            LazyHolder<I> itemResetHandler,
            LazyHolder<A> commandArguments,
            LazyHolder<? extends PermissionRegistrationManager> permissionManager,
            P playerFactory,
            S platformServer,
            IFabricMessageUtil fabricMessageUtil,
            IFabricConversionUtil fabricConversionUtil
    ) {
        this.scheduler = scheduler;
        this.senderFactory = senderFactory;
        this.itemResetHandler = itemResetHandler;
        this.commandArguments = commandArguments;
        this.permissionManager = permissionManager;
        this.playerFactory = playerFactory;
        this.platformServer = platformServer;
        this.fabricMessageUtil = fabricMessageUtil;
        this.fabricConversionUtil = fabricConversionUtil;

        FabricResolverRegistrar resolverRegistrar = new FabricResolverRegistrar();
        GrimExtensionManager extensionManager = GrimAPI.INSTANCE.getExtensionManager();
        resolverRegistrar.registerAll(extensionManager);
        plugin = extensionManager.getPlugin("banticheat");
    }

    @Override
    public H getScheduler() {
        return scheduler.get();
    }

    @Override
    public PacketEventsAPI<?> getPacketEvents() {
        return packetEvents;
    }

    @Override
    public I getItemResetHandler() {
        return itemResetHandler.get();
    }

    @Override
    public CommandService getCommandService() {
        return commandService.get();
    }

    @Override
    public SenderFactory<?> getSenderFactory() {
        return senderFactory.get();
    }

    @Override
    public GrimPlugin getPlugin() {
        return plugin;
    }

    @Override
    public void registerAPIService() {
        GrimAPIProvider.init(GrimAPI.INSTANCE.getExternalAPI());
    }

    @Override
    public PermissionRegistrationManager getPermissionManager() {
        return permissionManager.get();
    }

    @Override
    public P getPlatformPlayerFactory() {
        return playerFactory;
    }

    @Override
    public S getPlatformServer() {
        return platformServer;
    }

    public IFabricMessageUtil getFabricMessageUtils() {
        return fabricMessageUtil;
    }

    private CommandService createCommandService() {
        try {
            return createPlatformCommandService();
        } catch (Throwable t) {
            LogUtil.warn("IMPORTANT: Command Framework failed to load (Missing Cloud Library?). \n" +
                    "Grim will run without commands enabled!");
            if (t instanceof NoClassDefFoundError) {
                LogUtil.warn("This usually means the bundled cloud-fabric is incompatible with your " +
                        "Minecraft version. Install a build of cloud-fabric that supports this server " +
                        "version to re-enable Grim commands.");
            } else {
                LogUtil.error(t);
            }
            return () -> {};
        }
    }

    protected CommandService createPlatformCommandService() {
        return FabricCommandServiceFactory.create(commandArguments.get());
    }

    public abstract ServerVersion getNativeVersion();
}

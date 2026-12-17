package ru.BirkaSQ.platform.fabric;

import ru.BirkaSQ.platform.fabric.manager.FabricItemResetHandler;
import ru.BirkaSQ.platform.fabric.manager.FabricCloudPlatformCommandArguments;
import ru.BirkaSQ.platform.fabric.manager.FabricPermissionRegistrationManager;
import ru.BirkaSQ.platform.fabric.command.FabricPlayerSelectorParser;
import ru.BirkaSQ.platform.fabric.player.FabricPlatformPlayerFactory;
import ru.BirkaSQ.platform.fabric.scheduler.FabricPlatformScheduler;
import ru.BirkaSQ.platform.fabric.sender.AbstractFabricSenderFactory;
import ru.BirkaSQ.platform.fabric.sender.FabricOfficialSenderFactory;
import me.lucko.fabric.api.permissions.v0.Permissions;
import ru.BirkaSQ.platform.fabric.utils.FabricOfficialPolymerHook;
import ru.BirkaSQ.platform.fabric.utils.convert.IFabricConversionUtil;
import ru.BirkaSQ.platform.fabric.utils.message.IFabricMessageUtil;
import ru.BirkaSQ.utils.lazy.LazyHolder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

public abstract class GrimACFabricOfficialLoaderPlugin extends AbstractGrimACFabricLoaderPlugin<
        FabricPlatformPlayerFactory,
        AbstractFabricPlatformServer,
        FabricPlatformScheduler,
        FabricOfficialSenderFactory,
        FabricItemResetHandler,
        FabricCloudPlatformCommandArguments
        > {
    public static MinecraftServer FABRIC_SERVER;
    public static GrimACFabricOfficialLoaderPlugin LOADER;

    public GrimACFabricOfficialLoaderPlugin(
            FabricPlatformPlayerFactory playerFactory,
            AbstractFabricPlatformServer platformServer,
            IFabricMessageUtil fabricMessageUtil,
            IFabricConversionUtil fabricConversionUtil
    ) {
        super(
                LazyHolder.simple(FabricPlatformScheduler::new),
                LazyHolder.simple(FabricOfficialSenderFactory::new),
                LazyHolder.simple(() -> new FabricItemResetHandler(fabricConversionUtil)),
                LazyHolder.simple(GrimACFabricOfficialLoaderPlugin::createCommandArguments),
                LazyHolder.simple(() -> new FabricPermissionRegistrationManager(
                        LOADER.getFabricSenderFactory(),
                        name -> {
                            if (AbstractFabricSenderFactory.HAS_PERMISSIONS_API) {
                                Permissions.check(FABRIC_SERVER.createCommandSourceStack(), name);
                            }
                        })),
                playerFactory,
                platformServer,
                fabricMessageUtil,
                fabricConversionUtil
        );
        FabricPlatformServices.configure(
                playerFactory::getPlatformInventory,
                playerFactory::getPlatformEntity,
                player -> FabricOfficialPolymerHook.createTranslator((ServerPlayer) player),
                fabricMessageUtil::textLiteral,
                platformServer::getProfileByName,
                fabricConversionUtil
        );
    }

    public FabricOfficialSenderFactory getFabricSenderFactory() {
        return senderFactory.get();
    }

    public static FabricCloudPlatformCommandArguments createCommandArguments() {
        return new FabricCloudPlatformCommandArguments(new FabricPlayerSelectorParser<>(
                selector -> LOADER.getFabricSenderFactory().wrap(selector.single().createCommandSourceStack()),
                selector -> selector.inputString()
        ));
    }

}

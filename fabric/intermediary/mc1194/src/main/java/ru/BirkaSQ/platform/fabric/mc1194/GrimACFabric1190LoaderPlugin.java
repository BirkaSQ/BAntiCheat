package ru.BirkaSQ.platform.fabric.mc1194;

import ru.BirkaSQ.platform.fabric.AbstractFabricPlatformServer;
import ru.BirkaSQ.platform.api.manager.cloud.CloudPlatformCommandArguments;
import ru.BirkaSQ.platform.fabric.GrimACFabricIntermediaryLoaderPlugin;
import ru.BirkaSQ.platform.fabric.mc1171.GrimACFabric1170LoaderPlugin;
import ru.BirkaSQ.platform.fabric.mc1171.player.Fabric1170PlatformPlayer;
import ru.BirkaSQ.platform.fabric.mc1194.convert.Fabric1190MessageUtil;
import ru.BirkaSQ.platform.fabric.mc1194.entity.Fabric1194GrimEntity;
import ru.BirkaSQ.platform.fabric.mc1194.player.Fabric1193PlatformInventory;
import ru.BirkaSQ.platform.fabric.mc1161.player.Fabric1161PlatformInventory;
import ru.BirkaSQ.platform.fabric.mc1161.util.convert.Fabric1140ConversionUtil;
import ru.BirkaSQ.platform.fabric.player.FabricPlatformPlayerFactory;
import ru.BirkaSQ.platform.fabric.utils.convert.IFabricConversionUtil;
import ru.BirkaSQ.platform.fabric.utils.message.IFabricMessageUtil;
import ru.BirkaSQ.utils.lazy.LazyHolder;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.manager.server.ServerVersion;


public class GrimACFabric1190LoaderPlugin extends GrimACFabric1170LoaderPlugin {

    public GrimACFabric1190LoaderPlugin() {
        this(
            GrimACFabricIntermediaryLoaderPlugin::createCommandArguments,
            new FabricPlatformPlayerFactory(
                    Fabric1170PlatformPlayer::new,
                    Fabric1194GrimEntity::new,
                    PacketEvents.getAPI().getServerManager().getVersion().isNewerThan(ServerVersion.V_1_19_2)
                            ? Fabric1193PlatformInventory::new : Fabric1161PlatformInventory::new
            ),
            new Fabric1190PlatformServer(),
            new Fabric1190MessageUtil(),
            new Fabric1140ConversionUtil()
        );
    }

    protected GrimACFabric1190LoaderPlugin(
            LazyHolder<CloudPlatformCommandArguments> commandArguments,
            FabricPlatformPlayerFactory platformPlayerFactory,
            AbstractFabricPlatformServer platformServer,
            IFabricMessageUtil fabricMessageUtil,
            IFabricConversionUtil fabricConversionUtil) {
        super(commandArguments, platformPlayerFactory, platformServer, fabricMessageUtil, fabricConversionUtil);
    }

    @Override
    public ServerVersion getNativeVersion() {
        return ServerVersion.V_1_19_4;
    }
}

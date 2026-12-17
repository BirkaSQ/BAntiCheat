package ru.BirkaSQ.platform.fabric.mc261;

import ru.BirkaSQ.platform.api.sender.Sender;
import ru.BirkaSQ.platform.fabric.utils.message.IFabricMessageUtil;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;

public class Fabric261MessageUtil implements IFabricMessageUtil {
    @Override
    public Object textLiteral(String message) {
        return Component.literal(message);
    }

    @Override
    public void sendMessage(Sender target, Object message, boolean overlay) {
        ((CommandSourceStack) (Object) target).sendSuccess(() -> (Component) message, overlay);
    }
}

package ru.BirkaSQ.platform.fabric.utils.message;

import ru.BirkaSQ.platform.api.sender.Sender;

public interface IFabricMessageUtil {
    Object textLiteral(String message);

    void sendMessage(Sender target, Object message, boolean overlay);
}

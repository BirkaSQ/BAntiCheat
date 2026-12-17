package ru.BirkaSQ.checks.debug;

import ru.BirkaSQ.checks.GrimProcessor;
import ru.BirkaSQ.player.GrimPlayer;

public abstract class AbstractDebugHandler extends GrimProcessor {
    public AbstractDebugHandler(GrimPlayer player) {
        super(player);
    }

    public abstract void toggleListener(GrimPlayer player);

    public abstract boolean toggleConsoleOutput();
}

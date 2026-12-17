package ru.BirkaSQ.manager.init.stop;

import ru.BirkaSQ.manager.init.Initable;

public interface StoppableInitable extends Initable {
    void stop();
}

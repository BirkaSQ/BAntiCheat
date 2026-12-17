package ru.BirkaSQ.platform.api.manager.cloud;

import ru.BirkaSQ.platform.api.command.PlayerSelector;
import ru.BirkaSQ.platform.api.sender.Sender;
import org.incendo.cloud.parser.ParserDescriptor;
import org.incendo.cloud.suggestion.SuggestionProvider;

public interface CloudPlatformCommandArguments {
    ParserDescriptor<Sender, PlayerSelector> singlePlayerSelectorParser();

    SuggestionProvider<Sender> onlinePlayerSuggestions();
}

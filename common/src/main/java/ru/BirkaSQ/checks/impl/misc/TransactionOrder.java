package ru.BirkaSQ.checks.impl.misc;

import ru.BirkaSQ.checks.Check;
import ru.BirkaSQ.checks.CheckData;
import ru.BirkaSQ.player.GrimPlayer;

@CheckData(name = "TransactionOrder", stableKey = "grim.ping.invalid_transaction_order", description = "Sent transaction or ping responses in an invalid order")
public class TransactionOrder extends Check {
    public TransactionOrder(GrimPlayer player) {
        super(player);
    }
}

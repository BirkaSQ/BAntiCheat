package ru.BirkaSQ.utils.anticheat;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DesignTextTest {
    @Test
    void convertsBothHexAndLegacyCodesWithoutTrimmingTheIndent() {
        assertEquals(" §x§F§F§C§9§0§0● §fТекст", DesignText.legacy(" &#FFC900● &fТекст"));
    }

    @Test
    void titleDoesNotCutAnRgbSequenceOrSurrogatePair() {
        String prefix = "A".repeat(31);
        assertEquals(prefix, DesignText.title(prefix + DesignText.legacy("&#FFFFFFA")));
        assertEquals(prefix, DesignText.title(prefix + "🔒"));
        assertEquals("⏏ Модерация", DesignText.title("⏏ Модерация"));
    }
}

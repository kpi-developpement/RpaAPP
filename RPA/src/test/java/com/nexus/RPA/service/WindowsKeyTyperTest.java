package com.nexus.RPA.service;

import com.nexus.RPA.service.WindowsKeyTyper.KeyEvent;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.nexus.RPA.service.WindowsKeyTyper.*;
import static org.junit.jupiter.api.Assertions.*;

class WindowsKeyTyperTest {

    @Test
    void azertyDigitHoldsShift() {
        // On AZERTY "1" is Shift + the 1 key
        assertEquals(List.of(new KeyEvent(VK_SHIFT, true), new KeyEvent(0x31, true),
                new KeyEvent(0x31, false), new KeyEvent(VK_SHIFT, false)), plan('1', (short) 0x0131));
    }

    @Test
    void atSignUsesAltGrAndReleasesInReverseOrder() {
        assertEquals(List.of(new KeyEvent(VK_CONTROL, true), new KeyEvent(VK_RMENU, true),
                new KeyEvent(0x30, true), new KeyEvent(0x30, false),
                new KeyEvent(VK_RMENU, false), new KeyEvent(VK_CONTROL, false)), plan('@', (short) 0x0630));
    }

    @Test
    void deadKeysAndMissingCharactersUseTheNumericPad() {
        assertEquals(new KeyEvent(VK_MENU, true), plan('^', (short) 0x00DD).get(0));
        // É = Alt + 0201
        List<Integer> pressed = plan('É', (short) -1).stream().filter(KeyEvent::down).map(KeyEvent::virtualKey).toList();
        assertEquals(List.of(VK_MENU, VK_NUMPAD0, VK_NUMPAD0 + 2, VK_NUMPAD0, VK_NUMPAD0 + 1), pressed);
    }

    @Test
    void untypeableCharacterIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> plan('م', (short) -1));
    }
}

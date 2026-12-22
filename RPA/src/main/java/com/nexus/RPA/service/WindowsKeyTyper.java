package com.nexus.RPA.service;

import com.sun.jna.Native;
import com.sun.jna.Platform;
import com.sun.jna.Pointer;
import com.sun.jna.win32.StdCallLibrary;
import org.springframework.stereotype.Component;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Types text one real key at a time, without the clipboard, so it also works in
 * a Citrix session that blocks paste. Keys come from the active keyboard layout
 * (AZERTY, QWERTY...) and carry scan codes, which is what Citrix forwards.
 */
@Component
public class WindowsKeyTyper {

    interface User32 extends StdCallLibrary {
        short VkKeyScanExW(char ch, Pointer layout);
        int MapVirtualKeyExW(int code, int mapType, Pointer layout);
        Pointer GetKeyboardLayout(int threadId);
        Pointer GetForegroundWindow();
        int GetWindowThreadProcessId(Pointer window, Pointer processId);
        short GetKeyState(int virtualKey);
        void keybd_event(byte virtualKey, byte scanCode, int flags, Pointer extraInfo);
    }

    /** One key going down or up. */
    record KeyEvent(int virtualKey, boolean down) {}

    static final int VK_TAB = 0x09, VK_RETURN = 0x0D, VK_SHIFT = 0x10, VK_CONTROL = 0x11, VK_MENU = 0x12;
    static final int VK_CAPITAL = 0x14, VK_NUMPAD0 = 0x60, VK_RMENU = 0xA5;
    private static final int FLAG_EXTENDED = 1, FLAG_UP = 2;
    private static final long KEY_PAUSE_MS = 12;
    private static final Charset ANSI = Charset.forName("windows-1252");
    /** Dead keys on many layouts: typed alone they wait for the next letter. */
    private static final String DEAD_KEYS = "^`~¨´";

    public boolean isSupported() {
        return Platform.isWindows();
    }

    /**
     * Turns one character into key events.
     *
     * @param scan result of VkKeyScanEx: low byte = key, high byte = 1 Shift, 2 Ctrl, 4 Alt; -1 = not on this layout
     */
    static List<KeyEvent> plan(char c, short scan) {
        if (c == '\r') return List.of();
        if (c == '\n') return press(VK_RETURN);
        if (c == '\t') return press(VK_TAB);
        if (scan == -1 || DEAD_KEYS.indexOf(c) >= 0) return altCode(c);

        int modifiers = (scan >> 8) & 0xFF;
        List<Integer> held = new ArrayList<>();
        if ((modifiers & 1) != 0) held.add(VK_SHIFT);
        if ((modifiers & 2) != 0) held.add(VK_CONTROL);
        if ((modifiers & 4) != 0) held.add(VK_RMENU);

        List<KeyEvent> events = new ArrayList<>();
        held.forEach(k -> events.add(new KeyEvent(k, true)));
        events.addAll(press(scan & 0xFF));
        for (int i = held.size() - 1; i >= 0; i--) events.add(new KeyEvent(held.get(i), false));
        return events;
    }

    private static List<KeyEvent> press(int key) {
        return List.of(new KeyEvent(key, true), new KeyEvent(key, false));
    }

    /** Alt + 0nnn on the numeric pad: independent of the keyboard layout. */
    private static List<KeyEvent> altCode(char c) {
        int code;
        try {
            ByteBuffer bytes = ANSI.newEncoder().encode(CharBuffer.wrap(new char[]{c}));
            code = bytes.get() & 0xFF;
        } catch (CharacterCodingException e) {
            throw new IllegalArgumentException("Cannot type the character '" + c + "' with the keyboard");
        }
        List<KeyEvent> events = new ArrayList<>();
        events.add(new KeyEvent(VK_MENU, true));
        for (char digit : String.format("%04d", code).toCharArray()) {
            events.addAll(press(VK_NUMPAD0 + (digit - '0')));
        }
        events.add(new KeyEvent(VK_MENU, false));
        return events;
    }

    public void type(String text, BooleanSupplier keepGoing) {
        User32 user32 = Native.load("user32", User32.class);
        Pointer layout = user32.GetKeyboardLayout(user32.GetWindowThreadProcessId(user32.GetForegroundWindow(), null));

        // Plan everything first: an untypeable character fails before any key is sent
        List<List<KeyEvent>> plans = new ArrayList<>();
        for (char c : text.toCharArray()) plans.add(plan(c, user32.VkKeyScanExW(c, layout)));

        boolean capsLock = (user32.GetKeyState(VK_CAPITAL) & 1) != 0;
        if (capsLock) sendAll(user32, layout, press(VK_CAPITAL));
        try {
            for (List<KeyEvent> events : plans) {
                if (!keepGoing.getAsBoolean()) return;
                sendAll(user32, layout, events);
            }
        } finally {
            if (capsLock) sendAll(user32, layout, press(VK_CAPITAL));
        }
    }

    private void sendAll(User32 user32, Pointer layout, List<KeyEvent> events) {
        for (KeyEvent event : events) {
            int key = event.virtualKey();
            int flags = (key == VK_RMENU ? FLAG_EXTENDED : 0) | (event.down() ? 0 : FLAG_UP);
            int scanCode = user32.MapVirtualKeyExW(key, 0, layout);
            user32.keybd_event((byte) key, (byte) scanCode, flags, null);
            try {
                Thread.sleep(KEY_PAUSE_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }
}

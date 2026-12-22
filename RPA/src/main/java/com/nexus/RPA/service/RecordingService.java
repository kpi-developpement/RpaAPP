package com.nexus.RPA.service;

import com.github.kwhat.jnativehook.GlobalScreen;
import com.github.kwhat.jnativehook.keyboard.NativeKeyEvent;
import com.github.kwhat.jnativehook.keyboard.NativeKeyListener;
import com.github.kwhat.jnativehook.mouse.NativeMouseEvent;
import com.github.kwhat.jnativehook.mouse.NativeMouseInputListener;
import com.nexus.RPA.dto.RpaDtos.StepDto;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Service;

import java.awt.GraphicsEnvironment;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

@Service
public class RecordingService implements NativeMouseInputListener, NativeKeyListener {

    private boolean isRecording = false;
    private long lastActionTime = 0;
    private final List<StepDto> currentRecording = new ArrayList<>();
    private int stepCounter = 0;

    private StringBuilder textBuffer = new StringBuilder();
    private boolean ctrlPressed = false;
    private boolean winPressed = false;
    private boolean altPressed = false;
    private boolean shiftPressed = false;

    private boolean isSingleClickCapture = false;
    private CompletableFuture<ClickTarget> singleClickFuture;

    private final ScreenEye eye;
    /** The screen when the button went down: once released, the click may already have changed the page. */
    private String pressedImage;

    public record ClickTarget(int x, int y, String image) {}

    private final PlaybackService playback;

    public RecordingService(ScreenEye eye, PlaybackService playback) {
        this.eye = eye;
        this.playback = playback;
    }

    @PostConstruct
    public void init() {
        if (GraphicsEnvironment.isHeadless()) {
            System.out.println("[!] Headless mode: JNativeHook disabled (Master Server).");
            return;
        }
        try {
            GlobalScreen.registerNativeHook();
            GlobalScreen.addNativeMouseListener(this);
            GlobalScreen.addNativeKeyListener(this);
            System.out.println("[+] JNativeHook registered successfully (Mouse & Keyboard).");
        } catch (Exception e) {
            System.err.println("Failed to register JNativeHook: " + e.getMessage());
        }
    }

    @PreDestroy
    public void cleanup() {
        if (GraphicsEnvironment.isHeadless()) return;
        try {
            GlobalScreen.unregisterNativeHook();
        } catch (Exception e) {}
    }

    public CompletableFuture<ClickTarget> captureSingleClick() {
        this.isSingleClickCapture = true;
        this.singleClickFuture = new CompletableFuture<>();
        System.out.println("[🎯] Sniper Mode Activated: Waiting for 1 click...");
        return this.singleClickFuture;
    }

    public void startRecording() {
        currentRecording.clear();
        textBuffer.setLength(0);
        stepCounter = 0;
        ctrlPressed = false;
        winPressed = false;
        altPressed = false;
        shiftPressed = false;
        isRecording = true;
        lastActionTime = System.currentTimeMillis();
        System.out.println("[+] Recording Started...");
    }

    public List<StepDto> stopRecording() {
        isRecording = false;
        flushTextBuffer();

        if (!currentRecording.isEmpty() && "CLICK".equals(currentRecording.get(currentRecording.size() - 1).getType())) {
            currentRecording.remove(currentRecording.size() - 1);
        }

        System.out.println("[+] Recording Stopped. Total steps: " + currentRecording.size());
        return new ArrayList<>(currentRecording);
    }

    private void flushTextBuffer() {
        if (textBuffer.length() > 0) {
            StepDto step = new StepDto();
            step.setOrderIndex(stepCounter++);
            step.setType("ACTION");
            step.setActionName("TYPE_TEXT");
            step.setParameter(textBuffer.toString());
            step.setDelay(1.0);
            currentRecording.add(step);
            textBuffer.setLength(0);
        }
    }

    @Override
    public void nativeMousePressed(NativeMouseEvent e) {
        if (isRecording || isSingleClickCapture) pressedImage = eye.remember(e.getX(), e.getY());
    }

    @Override
    public void nativeMouseClicked(NativeMouseEvent e) {
        if (isSingleClickCapture) {
            isSingleClickCapture = false;
            if (singleClickFuture != null) {
                singleClickFuture.complete(new ClickTarget(e.getX(), e.getY(), pressedImage));
                System.out.println("[🎯] Target Acquired -> X: " + e.getX() + " | Y: " + e.getY());
            }
            return;
        }

        if (isRecording) {
            boolean rightClick = e.getButton() == NativeMouseEvent.BUTTON2;
            if (!rightClick && e.getClickCount() == 2 && turnLastClickIntoDoubleClick(e.getX(), e.getY())) return;

            flushTextBuffer();
            long currentTime = System.currentTimeMillis();
            double delay = (currentTime - lastActionTime) / 1000.0;
            lastActionTime = currentTime;

            StepDto step = new StepDto();
            step.setOrderIndex(stepCounter++);
            step.setType("CLICK");
            step.setXCoordinate(e.getX());
            step.setYCoordinate(e.getY());
            step.setImage(pressedImage);
            if (rightClick) step.setActionName("RIGHT_CLICK");
            step.setDelay(Math.round(delay * 10.0) / 10.0);

            currentRecording.add(step);
        }
    }

    /** A double click is one step: two separate clicks would be replayed seconds apart. */
    private boolean turnLastClickIntoDoubleClick(int x, int y) {
        if (textBuffer.length() > 0 || currentRecording.isEmpty()) return false;
        StepDto last = currentRecording.get(currentRecording.size() - 1);
        if (!"CLICK".equals(last.getType()) || last.getActionName() != null) return false;
        if (Math.abs(last.getXCoordinate() - x) > 4 || Math.abs(last.getYCoordinate() - y) > 4) return false;
        last.setActionName("DOUBLE_CLICK");
        lastActionTime = System.currentTimeMillis();
        return true;
    }

    /** Keys that become their own step. AltGr (Ctrl + Alt) is typing, not a shortcut. */
    private String actionForKey(int key) {
        boolean ctrl = ctrlPressed && !altPressed;
        if (ctrl) {
            switch (key) {
                case NativeKeyEvent.VC_C: return "CTRL_C";
                case NativeKeyEvent.VC_V: return "CTRL_V";
                case NativeKeyEvent.VC_A: return "CTRL_A";
                case NativeKeyEvent.VC_L: return "CTRL_L";
                case NativeKeyEvent.VC_S: return "CTRL_S";
                case NativeKeyEvent.VC_F: return "CTRL_F";
                case NativeKeyEvent.VC_R: return "CTRL_R";
                case NativeKeyEvent.VC_J: return "CTRL_J";
                case NativeKeyEvent.VC_HOME: return "CTRL_HOME";
                case NativeKeyEvent.VC_T: return shiftPressed ? "CTRL_SHIFT_T" : "CTRL_T";
                case NativeKeyEvent.VC_W: return shiftPressed ? "CTRL_SHIFT_W" : "CTRL_W";
                case NativeKeyEvent.VC_N: return shiftPressed ? "CTRL_SHIFT_N" : null;
                default: return null;
            }
        }
        if (winPressed) return key == NativeKeyEvent.VC_UP ? "WIN_UP" : null;
        if (altPressed) {
            if (key == NativeKeyEvent.VC_TAB) return "ALT_TAB";
            return key == NativeKeyEvent.VC_F4 ? "ALT_F4" : null;
        }
        switch (key) {
            case NativeKeyEvent.VC_ENTER: return "ENTER";
            case NativeKeyEvent.VC_ESCAPE: return "ESC";
            case NativeKeyEvent.VC_TAB: return shiftPressed ? "SHIFT_TAB" : "TAB";
            case NativeKeyEvent.VC_BACKSPACE: return "BACKSPACE";
            case NativeKeyEvent.VC_DELETE: return "DELETE_KEY";
            case NativeKeyEvent.VC_UP: return "ARROW_UP";
            case NativeKeyEvent.VC_DOWN: return "ARROW_DOWN";
            case NativeKeyEvent.VC_PAGE_UP: return "PAGE_UP";
            case NativeKeyEvent.VC_PAGE_DOWN: return "PAGE_DOWN";
            case NativeKeyEvent.VC_F5: return "F5_REFRESH";
            default: return null;
        }
    }

    @Override
    public void nativeKeyPressed(NativeKeyEvent e) {
        // Pauses without leaving the app the robot works in. The robot itself never presses F9
        if (e.getKeyCode() == NativeKeyEvent.VC_F9 && !isRecording) playback.togglePause();
        if (!isRecording || isSingleClickCapture) return;

        if (e.getKeyCode() == NativeKeyEvent.VC_CONTROL) ctrlPressed = true;
        if (e.getKeyCode() == NativeKeyEvent.VC_META) winPressed = true;
        if (e.getKeyCode() == NativeKeyEvent.VC_ALT) altPressed = true;
        if (e.getKeyCode() == NativeKeyEvent.VC_SHIFT) shiftPressed = true;

        // Correcting a typo while typing: fix the text instead of recording the key
        if (e.getKeyCode() == NativeKeyEvent.VC_BACKSPACE && textBuffer.length() > 0) {
            textBuffer.setLength(textBuffer.length() - 1);
            return;
        }

        String actionToRecord = actionForKey(e.getKeyCode());

        if (actionToRecord != null) {
            flushTextBuffer();
            long currentTime = System.currentTimeMillis();
            double delay = (currentTime - lastActionTime) / 1000.0;
            lastActionTime = currentTime;

            StepDto step = new StepDto();
            step.setOrderIndex(stepCounter++);
            step.setType("ACTION");
            step.setActionName(actionToRecord);
            step.setDelay(Math.round(delay * 10.0) / 10.0);
            currentRecording.add(step);
        }
    }

    @Override
    public void nativeKeyReleased(NativeKeyEvent e) {
        if (e.getKeyCode() == NativeKeyEvent.VC_CONTROL) ctrlPressed = false;
        if (e.getKeyCode() == NativeKeyEvent.VC_META) winPressed = false;
        if (e.getKeyCode() == NativeKeyEvent.VC_ALT) altPressed = false;
        if (e.getKeyCode() == NativeKeyEvent.VC_SHIFT) shiftPressed = false;
    }

    @Override
    public void nativeKeyTyped(NativeKeyEvent e) {
        if (!isRecording || isSingleClickCapture) return;
        boolean shortcut = ctrlPressed != altPressed; // both together = AltGr, which types @ # { on AZERTY
        if (!shortcut && !winPressed && e.getKeyChar() != NativeKeyEvent.CHAR_UNDEFINED && !Character.isISOControl(e.getKeyChar())) {
            textBuffer.append(e.getKeyChar());
        }
    }
}
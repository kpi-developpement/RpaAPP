package com.nexus.RPA.service;

import com.nexus.RPA.dto.RpaDtos.StepDto;
import com.nexus.RPA.dto.RpaDtos.TemplateDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.awt.Point;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class PlaybackServiceTest {

    private final TemplateService templates = mock(TemplateService.class);
    private final RobotActionExecutor robot = mock(RobotActionExecutor.class);
    private final RpaContextManager context = mock(RpaContextManager.class);
    private final ScreenEye eye = mock(ScreenEye.class);
    private final ExcelPartsCopier excel = mock(ExcelPartsCopier.class);
    private final PlaybackService playback = new PlaybackService(templates, robot, context, eye, excel);

    @BeforeEach
    void actionsExist() {
        when(robot.executeSpecialAction(anyString())).thenReturn(true);
    }

    static StepDto step(String type, String action, String parameter, double delay) {
        StepDto s = new StepDto();
        s.setType(type);
        s.setActionName(action);
        s.setParameter(parameter);
        s.setDelay(delay);
        s.setXCoordinate(10);
        s.setYCoordinate(20);
        return s;
    }

    static TemplateDto template(String name, StepDto... steps) {
        TemplateDto t = new TemplateDto();
        t.setName(name);
        t.setSteps(List.of(steps));
        return t;
    }

    private void awaitIdle() throws InterruptedException {
        Thread.sleep(300);
        long end = System.currentTimeMillis() + 15_000;
        while (playback.isCurrentlyPlaying() && System.currentTimeMillis() < end) Thread.sleep(50);
        assertFalse(playback.isCurrentlyPlaying());
    }

    @Test
    void stableTimingKeepsTheOldRuleAndExactTimingKeepsTheUserDelay() {
        assertEquals(1.8, PlaybackService.settleDelay(0.3, false));
        assertEquals(1.8, PlaybackService.settleDelay(1.0, false));
        assertEquals(1.1, PlaybackService.settleDelay(1.1, false));
        assertEquals(1.8, PlaybackService.settleDelay(null, false));
        assertEquals(0.3, PlaybackService.settleDelay(0.3, true));
    }

    @Test
    void runsEveryStepInOrderIncludingMacrosAndReportsMissingOnes() throws Exception {
        when(templates.getTemplateByNameAndUser("PROC_A", "u")).thenReturn(template("PROC_A", step("ACTION", "ENTER", null, 0)));
        when(templates.getTemplateByNameAndUser("PROC_GONE", "u")).thenThrow(new RuntimeException("Template not found"));
        when(robot.executeSpecialAction("CUSTOM_PROC_PROC_GONE")).thenReturn(false);

        playback.enqueueOrPlay(template("T",
                step("CLICK", null, null, 0),
                step("CLICK", "RIGHT_CLICK", null, 0),
                step("CLICK", "DOUBLE_CLICK", null, 0),
                step("ACTION", "CUSTOM_PROC_PROC_A", null, 0),
                step("ACTION", "CUSTOM_PROC_PROC_GONE", null, 0),
                step("ACTION", "TYPE_KEYS", "abc", 0),
                step("ACTION", "TYPE_TEXT", "pasted", 0)), "u", true, false);
        awaitIdle();

        InOrder order = inOrder(robot);
        order.verify(robot).mouseClick(10, 20);
        order.verify(robot).rightClick(10, 20);
        order.verify(robot).doubleClick(10, 20);
        order.verify(robot).executeSpecialAction("ENTER");
        order.verify(robot).typeKeyByKey(org.mockito.ArgumentMatchers.eq("abc"), any(BooleanSupplier.class));
        order.verify(robot).pasteText("pasted");
        assertTrue(playback.getStatus().getLastError().contains("PROC_GONE"));
    }

    @Test
    void failedStepStopsTheRun() throws Exception {
        doThrow(new IllegalStateException("boom")).when(robot).mouseClick(anyInt(), anyInt());
        playback.enqueueOrPlay(template("T", step("CLICK", null, null, 0), step("ACTION", "ENTER", null, 0)), "u", true, false);
        awaitIdle();
        verify(robot, never()).executeSpecialAction("ENTER");
        assertTrue(playback.getStatus().getLastError().contains("Step 1"));
    }

    @Test
    void stoppedRunDoesNotResumeWhenAnotherOneIsLaunched() throws Exception {
        CountDownLatch inAction = new CountDownLatch(1), finishAction = new CountDownLatch(1);
        when(robot.executeSpecialAction("SLOW")).thenAnswer(i -> {
            inAction.countDown();
            finishAction.await(10, TimeUnit.SECONDS);
            return true;
        });
        playback.enqueueOrPlay(template("OLD", step("ACTION", "SLOW", null, 0), step("ACTION", "OLD_NEXT", null, 0)), "u", true, false);
        assertTrue(inAction.await(8, TimeUnit.SECONDS));

        playback.stop();
        playback.enqueueOrPlay(template("NEW", step("ACTION", "NEW_STEP", null, 0)), "u", true, false);
        Thread.sleep(200);
        finishAction.countDown();
        awaitIdle();

        verify(robot, never()).executeSpecialAction("OLD_NEXT");
        verify(robot).executeSpecialAction("NEW_STEP");
    }

    private static StepDto withImage(StepDto step, String parameter) {
        step.setImage("80,32,xxx");
        step.setParameter(parameter);
        return step;
    }

    @Test
    void clicksWhereThePictureIsAndStopsWhenItNeverShowsUp() throws Exception {
        when(eye.waitFor(anyString(), eq(10), eq(20), eq(60.0), any())).thenReturn(new Point(15, 90));
        when(eye.waitFor(anyString(), eq(10), eq(20), eq(5.0), any())).thenReturn(null);
        playback.enqueueOrPlay(template("T",
                withImage(step("CLICK", null, null, 0), null),
                withImage(step("CLICK", "RIGHT_CLICK", null, 0), "{\"wait\":5,\"missing\":\"continue\"}"),
                withImage(step("ACTION", "WAIT_FOR_IMAGE", null, 0), "{\"wait\":5}"),
                step("ACTION", "ENTER", null, 0)), "u", true, false);
        awaitIdle();
        verify(robot).mouseClick(15, 90);
        verify(robot).rightClick(10, 20);
        verify(robot, never()).executeSpecialAction("ENTER");
        assertTrue(playback.getStatus().getLastError().contains("Step 3"));
    }

    @Test
    void failedSaveStopsBeforeThePreviousFileIsUploaded() throws Exception {
        when(context.saveClipboardToFile(any(), any())).thenReturn(false);
        playback.enqueueOrPlay(template("T",
                step("ACTION", "SAVE_CLIPBOARD_TO_MOTHER_DESTINATION", null, 0),
                step("ACTION", "TYPE_LAST_SAVED_FILE", null, 0)), "u", true, false);
        awaitIdle();
        verify(robot, never()).pasteText(any());
        assertTrue(playback.getStatus().getLastError().contains("Step 1"));
    }

    @Test
    void learningKeepsOnlyPlacesThatLookTheSameEachTime() throws Exception {
        StepDto steady = step("CLICK", null, null, 0), changing = step("CLICK", null, null, 0);
        steady.setId(1L);
        changing.setId(2L);
        changing.setXCoordinate(500);
        when(templates.getTemplateByNameAndUser("PROC_A", "u")).thenReturn(template("PROC_A", steady, changing));
        when(eye.rememberUnderMouse(anyInt(), anyInt())).thenReturn("80,32,xxx");
        when(eye.looksLike(anyString(), eq(10), anyInt())).thenReturn(true);
        when(eye.looksLike(anyString(), eq(500), anyInt())).thenReturn(false);
        when(templates.saveImages(any())).thenReturn(1);

        StepDto macro = step("ACTION", "CUSTOM_PROC_PROC_A", null, 0);
        playback.enqueueOrPlay(template("T", macro, macro), "u", true, true);
        awaitIdle();

        verify(templates).saveImages(Map.of(1L, "80,32,xxx"));
        verify(robot, times(4)).mouseClick(anyInt(), anyInt());
        assertTrue(playback.getStatus().getLastNotice().startsWith("Learned 1 click. 1 kept on X/Y"));
    }

    @Test
    void learningSavesNothingWhenTheRunFails() throws Exception {
        StepDto click = step("CLICK", null, null, 0);
        click.setId(1L);
        when(eye.rememberUnderMouse(anyInt(), anyInt())).thenReturn("80,32,xxx");
        when(robot.executeSpecialAction("BOOM")).thenThrow(new IllegalStateException("boom"));
        playback.enqueueOrPlay(template("T", click, step("ACTION", "BOOM", null, 0)), "u", true, true);
        awaitIdle();
        verify(templates, never()).saveImages(any());
    }
}

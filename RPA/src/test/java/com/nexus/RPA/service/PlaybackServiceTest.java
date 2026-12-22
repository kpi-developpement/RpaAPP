package com.nexus.RPA.service;

import com.nexus.RPA.dto.RpaDtos.ReviewDto;
import com.nexus.RPA.dto.RpaDtos.ReviewStepDto;
import com.nexus.RPA.dto.RpaDtos.StepDto;
import com.nexus.RPA.dto.RpaDtos.StepFixDto;
import com.nexus.RPA.dto.RpaDtos.TemplateDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.awt.Point;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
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
    void learningSavesNothingWhenTheRunIsStopped() throws Exception {
        StepDto click = step("CLICK", null, null, 0);
        click.setId(1L);
        when(eye.rememberUnderMouse(anyInt(), anyInt())).thenReturn("80,32,xxx");
        when(robot.executeSpecialAction("BOOM")).thenThrow(new IllegalStateException("boom"));
        playback.enqueueOrPlay(template("T", click, step("ACTION", "BOOM", null, 0)), "u", true, true);
        pausedReview();
        playback.stop();
        awaitIdle();
        verify(templates, never()).saveImages(any());
    }

    private ReviewDto pausedReview() throws InterruptedException {
        long end = System.currentTimeMillis() + 10_000;
        while (!playback.getReview().isReady() && System.currentTimeMillis() < end) Thread.sleep(20);
        assertTrue(playback.getReview().isReady());
        return playback.getReview();
    }

    private StepFixDto moveTo(int position, int x, int y, String image) {
        StepDto step = playback.getReviewStep(position);
        step.setXCoordinate(x);
        step.setYCoordinate(y);
        step.setImage(image);
        return fix(step, null);
    }

    private static StepFixDto fix(StepDto step, Integer pickedOn) {
        StepFixDto fix = new StepFixDto();
        fix.setStep(step);
        fix.setPickedOn(pickedOn);
        return fix;
    }

    /** A step as read from the database. */
    private static StepDto row(long id, int order, StepDto step) {
        step.setId(id);
        step.setOrderIndex(order);
        step.setSavedDelay(step.getDelay());
        step.setTemplateName("PROC_A");
        return step;
    }

    private void pauseAt(String action) {
        when(robot.executeSpecialAction(action)).thenAnswer(i -> {
            playback.pause();
            return true;
        }).thenReturn(true);
    }

    @Test
    void aWrongStepCanBeCorrectedAndDoneAgainWhilePaused() throws Exception {
        StepDto wrong = step("CLICK", null, null, 0);
        wrong.setId(7L);
        wrong.setOrderIndex(4);
        wrong.setTemplateName("PROC_A");
        when(templates.updateStep(any())).thenReturn(true);
        when(eye.rememberUnderMouse(anyInt(), anyInt())).thenReturn("80,32,xxx");
        when(robot.executeSpecialAction("PAUSE_HERE")).thenAnswer(i -> {
            playback.pause();
            return true;
        }).thenReturn(true);

        playback.enqueueOrPlay(template("T", wrong, step("ACTION", "PAUSE_HERE", null, 0), step("ACTION", "ENTER", null, 0), wrong), "u", true, true);
        ReviewDto review = pausedReview();
        assertTrue(review.isLearning());
        assertEquals(3, review.getNext());
        assertEquals(List.of("LEARNED", "DONE"), review.getSteps().stream().limit(2).map(ReviewStepDto::getVerdict).toList());
        assertNull(review.getSteps().get(2).getVerdict());
        verify(robot, never()).executeSpecialAction("ENTER");

        assertTrue(playback.fixStep(1, moveTo(1, 99, 88, null)));
        assertEquals("CORRECTED", playback.getReview().getSteps().get(0).getVerdict());
        playback.resume(1, 0);
        awaitIdle();

        InOrder order = inOrder(robot);
        order.verify(robot).mouseClick(10, 20);
        order.verify(robot).mouseClick(99, 88);
        order.verify(robot).executeSpecialAction("ENTER");
        order.verify(robot).mouseClick(99, 88); // the same macro step, later in the run
        verify(templates).updateStep(argThat(s -> s.getId() != null && s.getId() == 7L && s.getXCoordinate() == 99));
        assertEquals("", playback.getStatus().getLastError());
    }

    @Test
    void aPauseWhileWaitingForTheScreenHoldsAndCanSkipTheStep() throws Exception {
        when(eye.waitFor(anyString(), anyInt(), anyInt(), anyDouble(), any())).thenAnswer(i -> {
            BooleanSupplier keepGoing = i.getArgument(4);
            playback.pause();
            assertFalse(keepGoing.getAsBoolean());
            return null;
        });
        playback.enqueueOrPlay(template("T", withImage(step("CLICK", null, null, 0), null), step("ACTION", "ENTER", null, 0)), "u", true, false);
        ReviewDto review = pausedReview();
        assertEquals(1, review.getNext());
        assertEquals("NOT_DISPLAYED", review.getSteps().get(0).getVerdict());

        playback.resume(2, 0);
        awaitIdle();
        verify(robot, never()).mouseClick(anyInt(), anyInt());
        verify(robot).executeSpecialAction("ENTER");
        assertEquals("", playback.getStatus().getLastError());
    }

    @Test
    void aFailureWhileLearningPausesInsteadOfLosingTheRun() throws Exception {
        when(eye.waitFor(anyString(), eq(10), anyInt(), anyDouble(), any())).thenReturn(null);
        when(eye.waitFor(anyString(), eq(50), anyInt(), anyDouble(), any())).thenReturn(new Point(50, 60));
        playback.enqueueOrPlay(template("T", withImage(step("CLICK", null, null, 0), null)), "u", true, true);
        assertEquals("FAILED", pausedReview().getSteps().get(0).getVerdict());
        assertTrue(playback.getStatus().getLastError().contains("paused so you can correct it"));

        playback.fixStep(1, moveTo(1, 50, 60, "80,32,new"));
        playback.resume(null, 0);
        awaitIdle();
        verify(robot).mouseClick(50, 60);
        assertEquals("", playback.getStatus().getLastError());
    }

    @Test
    void theLastStepCanBeDoneAgainAndNothingCanBeChangedWhileRunning() throws Exception {
        when(robot.executeSpecialAction("PAUSE_HERE")).thenAnswer(i -> {
            assertThrows(IllegalStateException.class, () -> playback.fixStep(1, fix(step("ACTION", "ENTER", null, 0), null)));
            playback.pause();
            assertThrows(IllegalStateException.class, () -> playback.resume(1, 0));
            return true;
        }).thenReturn(true);
        playback.enqueueOrPlay(template("T", step("ACTION", "PAUSE_HERE", null, 0)), "u", true, false);
        assertEquals(2, pausedReview().getNext());
        playback.resume(1, 0);
        awaitIdle();
        verify(robot, times(2)).executeSpecialAction("PAUSE_HERE");
    }

    @Test
    void aMissingStepAddedInAMacroRunsEverywhereItIsStillToRun() throws Exception {
        pauseAt("PAUSE_HERE");
        when(templates.insertStep(eq(1L), eq(false), any())).thenReturn(List.of(1L, 9L, 2L));
        when(eye.remember(any(), eq(300), eq(200))).thenReturn("80,32,cropped");
        when(eye.waitFor(eq("80,32,cropped"), anyInt(), anyInt(), anyDouble(), any())).thenReturn(new Point(300, 200));
        when(eye.photograph(any(), any())).thenReturn(new ScreenEye.Shot(0, 0, 10, 10, CompletableFuture.completedFuture(new byte[]{1})));
        playback.enqueueOrPlay(template("T",
                row(1, 0, step("ACTION", "PAUSE_HERE", null, 0)), row(2, 1, step("ACTION", "ENTER", null, 0)),
                row(1, 0, step("ACTION", "PAUSE_HERE", null, 0)), row(2, 1, step("ACTION", "ENTER", null, 0))), "u", true, false);
        assertEquals(2, pausedReview().getNext());
        assertEquals("AQ==", playback.getScreen(0).getImage());

        StepDto download = step("CLICK", null, null, 0);
        download.setXCoordinate(300);
        download.setYCoordinate(200);
        assertTrue(playback.insertStep(1, false, fix(download, 0)));
        ReviewDto review = playback.getReview();
        assertEquals(6, review.getSteps().size());
        assertEquals(2, review.getNext());
        assertEquals(List.of(1, 2, 3, 1, 2, 3), review.getSteps().stream().map(ReviewStepDto::getStepNumber).toList());

        playback.resume(null, 0);
        awaitIdle();
        InOrder order = inOrder(robot);
        for (int i = 0; i < 2; i++) {
            order.verify(robot).executeSpecialAction("PAUSE_HERE");
            order.verify(robot).mouseClick(300, 200);
            order.verify(robot).executeSpecialAction("ENTER");
        }
    }

    @Test
    void removingAStepAlreadyDoneKeepsThePlaceInTheRun() throws Exception {
        pauseAt("PAUSE_HERE");
        when(templates.removeStep(1L)).thenReturn(List.of(2L, 3L));
        playback.enqueueOrPlay(template("T", row(1, 0, step("ACTION", "ESC", null, 0)), row(2, 1, step("ACTION", "PAUSE_HERE", null, 0)),
                row(3, 2, step("ACTION", "ENTER", null, 0))), "u", true, false);
        assertEquals(3, pausedReview().getNext());
        assertTrue(playback.removeStep(1));
        assertEquals(2, playback.getReview().getNext());
        playback.resume(null, 0);
        awaitIdle();
        verify(robot, times(1)).executeSpecialAction("PAUSE_HERE");
        verify(robot, times(1)).executeSpecialAction("ENTER");
    }

    @Test
    void theDelayIsShownAndSavedAsWrittenNotAsAdjusted() throws Exception {
        pauseAt("PAUSE_HERE");
        playback.enqueueOrPlay(template("T", row(1, 0, step("ACTION", "PAUSE_HERE", null, 0.3)), row(2, 1, step("ACTION", "ENTER", null, 60))), "u", false, false);
        pausedReview();
        StepDto first = playback.getReviewStep(1), next = playback.getReviewStep(2);
        assertEquals(0.3, first.getDelay());
        next.setDelay(0.5);
        playback.fixStep(2, fix(next, null));
        verify(templates).updateStep(argThat(s -> s.getSavedDelay() == 0.5));
        playback.resume(null, 0);
        awaitIdle();
        verify(robot).executeSpecialAction("ENTER");
    }

    @Test
    void anIncompleteStepIsRefused() throws Exception {
        pauseAt("PAUSE_HERE");
        playback.enqueueOrPlay(template("T", row(1, 0, step("ACTION", "PAUSE_HERE", null, 0))), "u", true, false);
        pausedReview();
        StepDto nowhere = step("CLICK", null, null, 0);
        nowhere.setXCoordinate(null);
        assertThrows(IllegalStateException.class, () -> playback.insertStep(1, false, fix(nowhere, null)));
        assertThrows(IllegalStateException.class, () -> playback.insertStep(1, false, fix(step("ACTION", "CUSTOM_PROC_X", null, 0), null)));
        verify(templates, never()).insertStep(any(), anyBoolean(), any());
        playback.stop();
    }
}

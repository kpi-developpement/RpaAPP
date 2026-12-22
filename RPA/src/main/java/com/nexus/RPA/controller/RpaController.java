package com.nexus.RPA.controller;

import com.nexus.RPA.dto.RpaDtos.PlayTriggerResponseDto;
import com.nexus.RPA.dto.RpaDtos.PlaybackStatusDto;
import com.nexus.RPA.dto.RpaDtos.ReviewDto;
import com.nexus.RPA.dto.RpaDtos.ScreenDto;
import com.nexus.RPA.dto.RpaDtos.StepDto;
import com.nexus.RPA.dto.RpaDtos.StepFixDto;
import com.nexus.RPA.dto.RpaDtos.TemplateDto;
import com.nexus.RPA.service.PlaybackService;
import com.nexus.RPA.service.RecordingService;
import com.nexus.RPA.service.TemplateService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.security.Principal;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;

@RestController
@RequestMapping("/api/v1/rpa")
public class RpaController {

    private final RecordingService recordingService;
    private final PlaybackService playbackService;
    private final TemplateService templateService;

    public RpaController(RecordingService recordingService, PlaybackService playbackService, TemplateService templateService) {
        this.recordingService = recordingService;
        this.playbackService = playbackService;
        this.templateService = templateService;
    }

    private String getUsername(Principal principal) {
        return (principal != null) ? principal.getName() : "admin";
    }

    @PostMapping("/record/start")
    public ResponseEntity<String> startRecording() {
        recordingService.startRecording();
        return ResponseEntity.ok("Recording started");
    }

    @PostMapping("/record/stop")
    public ResponseEntity<List<StepDto>> stopRecording() {
        return ResponseEntity.ok(recordingService.stopRecording());
    }

    @GetMapping("/record/single-click")
    public ResponseEntity<RecordingService.ClickTarget> captureSingleClick() throws ExecutionException, InterruptedException {
        return ResponseEntity.ok(recordingService.captureSingleClick().get());
    }

    @PostMapping("/templates")
    public ResponseEntity<TemplateDto> saveTemplate(@RequestBody TemplateDto templateDto, Principal principal) {
        return ResponseEntity.ok(templateService.saveTemplate(templateDto, getUsername(principal)));
    }

    @GetMapping("/templates")
    public ResponseEntity<List<TemplateDto>> getTemplates(Principal principal) {
        return ResponseEntity.ok(templateService.getAllTemplatesByUser(getUsername(principal)));
    }

    @GetMapping("/templates/all")
    public ResponseEntity<List<TemplateDto>> getAllSystemTemplates() {
        return ResponseEntity.ok(templateService.getAllSystemTemplatesForAdmin());
    }

    @DeleteMapping("/templates/{id}")
    public ResponseEntity<String> deleteTemplate(@PathVariable Long id, Principal principal) {
        templateService.deleteTemplate(id, getUsername(principal));
        return ResponseEntity.ok("Template deleted successfully");
    }

    /** Tells the web page whether this machine can drive a screen (a PC) or not (the headless master). */
    @GetMapping("/agent")
    public ResponseEntity<Map<String, Object>> getAgentInfo() {
        return ResponseEntity.ok(Map.of("canExecute", playbackService.canExecute()));
    }

    /** Address the caller's PC is seen under, so the web page can find the robot running on it. */
    @GetMapping("/whoami")
    public ResponseEntity<Map<String, String>> whoAmI(HttpServletRequest request) {
        return ResponseEntity.ok(Map.of("ip", request.getRemoteAddr()));
    }

    @PostMapping("/play/{templateName}")
    public ResponseEntity<PlayTriggerResponseDto> playTemplate(@PathVariable String templateName,
                                                               @RequestParam(defaultValue = "false") boolean exactTiming,
                                                               @RequestParam(defaultValue = "false") boolean learn,
                                                               Principal principal) {
        if (!playbackService.canExecute()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "This machine has no screen to run the robot on");
        }
        String user = getUsername(principal);
        TemplateDto template = templateService.getTemplateByNameAndUser(templateName, user);
        PlayTriggerResponseDto response = playbackService.enqueueOrPlay(template, user, exactTiming, learn);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/play/batch/{templateName}")
    public ResponseEntity<String> playBatchTemplate(@PathVariable String templateName, @RequestBody List<String> filePaths, Principal principal) {
        TemplateDto template = templateService.getTemplateByNameAndUser(templateName, getUsername(principal));
        new Thread(() -> playbackService.playBatch(template.getSteps(), filePaths, getUsername(principal))).start();
        return ResponseEntity.ok("Batch Playback initiated");
    }

    @GetMapping("/play/status")
    public ResponseEntity<PlaybackStatusDto> getPlaybackStatus() {
        return ResponseEntity.ok(playbackService.getStatus());
    }

    @DeleteMapping("/play/queue/{jobId}")
    public ResponseEntity<String> cancelQueuedJob(@PathVariable String jobId) {
        playbackService.removeJobFromQueue(jobId);
        return ResponseEntity.ok("Queued job removed");
    }

    @PostMapping("/play/pause")
    public ResponseEntity<String> pausePlayback() {
        playbackService.pause();
        return ResponseEntity.ok("Paused");
    }

    /** Pictures of the screen and changes to the workflow: only for a signed-in admin. */
    private void requireAdmin(Principal principal) {
        if (principal == null || !"admin".equalsIgnoreCase(principal.getName())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the administrator can check a paused run");
        }
    }

    @GetMapping("/play/review")
    public ResponseEntity<ReviewDto> getReview(Principal principal) {
        requireAdmin(principal);
        return ResponseEntity.ok(playbackService.getReview());
    }

    @GetMapping("/play/review/{position}")
    public ResponseEntity<StepDto> getReviewStep(@PathVariable int position, Principal principal) {
        requireAdmin(principal);
        return ResponseEntity.ok(whilePaused(() -> playbackService.getReviewStep(position)));
    }

    /** @param position 0 for the screen when the run was paused */
    @GetMapping("/play/review/{position}/screen")
    public ResponseEntity<ScreenDto> getReviewScreen(@PathVariable int position, Principal principal) {
        requireAdmin(principal);
        ScreenDto screen = whilePaused(() -> playbackService.getScreen(position));
        return screen != null ? ResponseEntity.ok(screen) : ResponseEntity.noContent().build();
    }

    @PostMapping("/play/review/screen")
    public ResponseEntity<Void> retakeScreen(@RequestParam(defaultValue = "0") int wait, Principal principal) {
        requireAdmin(principal);
        whilePaused(() -> {
            playbackService.retakeScreen(wait);
            return null;
        });
        return ResponseEntity.noContent().build();
    }

    // Changes to the paused run also go into the saved workflow; "saved" is false when it was edited meanwhile

    @PutMapping("/play/review/{position}")
    public ResponseEntity<Map<String, Boolean>> fixStep(@PathVariable int position, @RequestBody StepFixDto fix, Principal principal) {
        requireAdmin(principal);
        return ResponseEntity.ok(Map.of("saved", whilePaused(() -> playbackService.fixStep(position, fix))));
    }

    @PostMapping("/play/review/{position}")
    public ResponseEntity<Map<String, Boolean>> insertStep(@PathVariable int position, @RequestParam(defaultValue = "false") boolean before,
                                                           @RequestBody StepFixDto fix, Principal principal) {
        requireAdmin(principal);
        return ResponseEntity.ok(Map.of("saved", whilePaused(() -> playbackService.insertStep(position, before, fix))));
    }

    @DeleteMapping("/play/review/{position}")
    public ResponseEntity<Map<String, Boolean>> removeStep(@PathVariable int position, Principal principal) {
        requireAdmin(principal);
        return ResponseEntity.ok(Map.of("saved", whilePaused(() -> playbackService.removeStep(position))));
    }

    /** Spring leaves the reason out of its own error answers. */
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> tellReason(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode()).body(Map.of("message", String.valueOf(e.getReason())));
    }

    /** A refused change is told to the user in plain words. */
    private <T> T whilePaused(Callable<T> change) {
        try {
            return change.call();
        } catch (IllegalStateException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage());
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "The change failed", e);
        }
    }

    /**
     * @param from place in the run to go on from, to redo or skip a step; by default where it was paused
     * @param wait seconds to bring the app back to the front
     */
    @PostMapping("/play/resume")
    public ResponseEntity<String> resumePlayback(@RequestParam(required = false) Integer from, @RequestParam(defaultValue = "0") int wait) {
        try {
            playbackService.resume(from, wait);
        } catch (IllegalStateException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage());
        }
        return ResponseEntity.ok("Resumed");
    }

    @PostMapping("/play/stop")
    public ResponseEntity<String> stopPlayback() {
        playbackService.stop();
        return ResponseEntity.ok("Stopped");
    }

    @PostMapping("/templates/{id}/dispatch/{targetUsername}")
    public ResponseEntity<String> dispatchTemplate(@PathVariable Long id, @PathVariable String targetUsername) {
        templateService.dispatchTemplate(id, targetUsername);
        return ResponseEntity.ok("Template dispatched successfully to " + targetUsername);
    }
}
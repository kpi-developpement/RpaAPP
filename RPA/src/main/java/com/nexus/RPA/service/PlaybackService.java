package com.nexus.RPA.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexus.RPA.dto.RpaDtos.PlayTriggerResponseDto;
import com.nexus.RPA.dto.RpaDtos.PlaybackStatusDto;
import com.nexus.RPA.dto.RpaDtos.QueueItemDto;
import com.nexus.RPA.dto.RpaDtos.StepDto;
import com.nexus.RPA.dto.RpaDtos.TemplateDto;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.awt.Point;
import java.awt.datatransfer.StringSelection;
import java.awt.Toolkit;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class PlaybackService {

    private static class QueuedJob {
        final String jobId;
        final String templateName;
        final String username;
        final List<StepDto> steps;
        final List<String> batchFiles;
        final double estimatedDuration;
        final boolean learn;

        QueuedJob(String templateName, String username, List<StepDto> steps, List<String> batchFiles, double estimatedDuration, boolean learn) {
            this.learn = learn;
            this.jobId = UUID.randomUUID().toString().substring(0, 8);
            this.templateName = templateName;
            this.username = username;
            this.steps = steps;
            this.batchFiles = batchFiles;
            this.estimatedDuration = estimatedDuration;
        }
    }

    private final AtomicBoolean isPlaying = new AtomicBoolean(false);
    private volatile boolean isPaused = false;
    private final Object executionLock = new Object();
    private final ConcurrentLinkedQueue<QueuedJob> jobQueue = new ConcurrentLinkedQueue<>();

    private final TemplateService templateService;
    private final RobotActionExecutor robotExecutor;
    private final RpaContextManager contextManager;
    private final ScreenEye eye;
    private final ExcelPartsCopier excelCopier;
    private final ObjectMapper objectMapper = new ObjectMapper();

    // STATUS TRACKING
    private String currentTemplateName = "";
    private String currentTriggeredBy = "";
    private int currentStepIndex = 0;
    private int totalStepsCount = 0;
    private String currentStepDescription = "Idle";
    private double currentRemainingSeconds = 0.0;
    private volatile String lastError = "";
    private volatile String lastNotice = "";

    /** Pictures taken by a learning run, by step row. An empty one marks a place that does not always look the same. */
    private Map<Long, String> learned;

    // Each Stop starts a new generation: a run from an older one can never come back to life
    // when the user launches again while its last action is still finishing.
    private final AtomicLong generation = new AtomicLong();
    private final ThreadLocal<Long> runGeneration = new ThreadLocal<>();

    public PlaybackService(@Lazy TemplateService templateService,
                           RobotActionExecutor robotExecutor,
                           RpaContextManager contextManager,
                           ScreenEye eye,
                           ExcelPartsCopier excelCopier) {
        this.eye = eye;
        this.excelCopier = excelCopier;
        this.templateService = templateService;
        this.robotExecutor = robotExecutor;
        this.contextManager = contextManager;
    }

    public boolean isCurrentlyPlaying() {
        return this.isPlaying.get();
    }

    public boolean canExecute() {
        return robotExecutor.isAvailable();
    }

    private boolean isRunActive() {
        Long mine = runGeneration.get();
        return isPlaying.get() && mine != null && mine == generation.get();
    }

    private void finishRun() {
        Long mine = runGeneration.get();
        if (mine != null && mine == generation.get()) {
            this.isPlaying.set(false);
            this.isPaused = false;
            resetStatus();
        }
        runGeneration.remove();
    }

    private void reportProblem(String message) {
        System.err.println("[-] " + message);
        this.lastError = message;
    }

    public void pause() { if (isPlaying.get()) this.isPaused = true; }
    public void resume() { if (isPlaying.get()) this.isPaused = false; }

    public void stop() {
        this.generation.incrementAndGet();
        this.jobQueue.clear();
        this.isPlaying.set(false);
        this.isPaused = false;
        resetStatus();
        System.out.println("[🛑] Playback and Queue forcibly STOPPED.");
    }

    public void removeJobFromQueue(String jobId) {
        jobQueue.removeIf(job -> job.jobId.equals(jobId));
    }

    private void resetStatus() {
        this.currentTemplateName = "";
        this.currentTriggeredBy = "";
        this.currentStepIndex = 0;
        this.totalStepsCount = 0;
        this.currentStepDescription = "Idle";
        this.currentRemainingSeconds = 0.0;
    }

    public PlaybackStatusDto getStatus() {
        int progress = 0;
        if (totalStepsCount > 0) {
            progress = (int) Math.round(((double) currentStepIndex / (double) totalStepsCount) * 100);
        }

        double activeRem = Math.max(0, Math.round(this.currentRemainingSeconds * 10.0) / 10.0);
        double cumulativeWait = activeRem;

        List<QueueItemDto> queueDtos = new ArrayList<>();
        int pos = 1;
        for (QueuedJob q : jobQueue) {
            queueDtos.add(QueueItemDto.builder()
                    .jobId(q.jobId)
                    .templateName(q.templateName)
                    .requestedBy(q.username)
                    .estimatedDurationSeconds(Math.round(q.estimatedDuration * 10.0) / 10.0)
                    .estimatedWaitSecondsBeforeStart(Math.round(cumulativeWait * 10.0) / 10.0)
                    .position(pos++)
                    .build());
            cumulativeWait += q.estimatedDuration;
        }

        return PlaybackStatusDto.builder()
                .playing(this.isPlaying.get())
                .paused(this.isPaused)
                .templateName(this.currentTemplateName)
                .triggeredByUser(this.currentTriggeredBy)
                .currentStep(this.currentStepIndex)
                .totalSteps(this.totalStepsCount)
                .stepDescription(this.currentStepDescription)
                .remainingSeconds(activeRem)
                .totalQueueWaitSeconds(Math.round(cumulativeWait * 10.0) / 10.0)
                .progressPercent(Math.min(100, progress))
                .queueSize(queueDtos.size())
                .lastError(this.lastError)
                .lastNotice(this.lastNotice)
                .queue(queueDtos)
                .build();
    }

    /** @param learn also take a picture at every click that has none, saved if the run gets to the end */
    public PlayTriggerResponseDto enqueueOrPlay(TemplateDto template, String username, boolean exactTiming, boolean learn) {
        List<StepDto> fullyExpandedSteps = prepareSteps(template.getSteps(), username, exactTiming);
        double estDuration = calculateTotalDuration(fullyExpandedSteps) + 5.0;

        if (!isPlaying.get() && jobQueue.isEmpty()) {
            new Thread(() -> play(fullyExpandedSteps, template.getName(), username, learn)).start();
            return PlayTriggerResponseDto.builder()
                    .status("STARTED")
                    .message("Robot execution started immediately!")
                    .queuePosition(0)
                    .estimatedWaitSeconds(0)
                    .build();
        } else {
            double waitTime = Math.max(0, this.currentRemainingSeconds);
            for (QueuedJob q : jobQueue) {
                waitTime += q.estimatedDuration;
            }
            QueuedJob newJob = new QueuedJob(template.getName(), username, fullyExpandedSteps, null, estDuration, learn);
            jobQueue.add(newJob);
            int position = jobQueue.size();

            if (isPlaying.compareAndSet(false, true)) {
                new Thread(this::processQueueLoop).start();
            }

            return PlayTriggerResponseDto.builder()
                    .status("QUEUED")
                    .message("Robot is busy! Your task is #" + position + " in queue.")
                    .queuePosition(position)
                    .estimatedWaitSeconds(Math.round(waitTime))
                    .build();
        }
    }

    private void processQueueLoop() {
        runGeneration.set(generation.get());
        synchronized (executionLock) {
            try {
                drainQueue();
            } finally {
                finishRun();
            }
        }
    }

    private void drainQueue() {
        while (isRunActive()) {
            QueuedJob nextJob = jobQueue.poll();
            if (nextJob == null) return;
            if (nextJob.batchFiles != null) runBatchInternal(nextJob.steps, nextJob.batchFiles, nextJob.username);
            else runSingleJobInternal(nextJob.steps, nextJob.templateName, nextJob.username, nextJob.learn);
        }
    }

    public void playBatch(List<StepDto> steps, List<String> filePaths, String username) {
        List<StepDto> fullyExpandedSteps = prepareSteps(steps, username, false);

        if (!isPlaying.compareAndSet(false, true)) {
            double est = (calculateTotalDuration(fullyExpandedSteps) * filePaths.size()) + 5.0;
            jobQueue.add(new QueuedJob("BATCH (" + filePaths.size() + " files)", username, fullyExpandedSteps, filePaths, est, false));
            return;
        }

        runGeneration.set(generation.get());
        synchronized (executionLock) {
            try {
                runBatchInternal(fullyExpandedSteps, filePaths, username);
                drainQueue();
            } finally {
                finishRun();
            }
        }
    }

    private void runBatchInternal(List<StepDto> steps, List<String> filePaths, String username) {
        this.isPaused = false;
        this.lastError = "";
        this.lastNotice = "";
        this.learned = null;
        this.currentTemplateName = "BATCH (1/" + filePaths.size() + ")";
        this.currentTriggeredBy = username;
        this.totalStepsCount = steps.size() * filePaths.size();
        this.currentStepIndex = 0;
        this.currentStepDescription = "Starting Batch (5s prep)...";
        this.currentRemainingSeconds = calculateTotalDuration(steps) * filePaths.size() + 5.0;

        if (!smartSleep(5000)) return;

        for (int i = 0; i < filePaths.size(); i++) {
            if (!isRunActive()) return;
            this.currentTemplateName = "BATCH (" + (i + 1) + "/" + filePaths.size() + ")";
            executeSteps(steps, filePaths.get(i));
            if (i < filePaths.size() - 1 && !smartSleep(2000)) return;
        }
    }

    private void play(List<StepDto> preparedSteps, String templateName, String username, boolean learn) {
        if (!isPlaying.compareAndSet(false, true)) {
            double est = calculateTotalDuration(preparedSteps) + 5.0;
            jobQueue.add(new QueuedJob(templateName, username, preparedSteps, null, est, learn));
            System.out.println("[⏳ QUEUED] Added " + templateName + " for user " + username + " to execution queue.");
            return;
        }

        runGeneration.set(generation.get());
        synchronized (executionLock) {
            try {
                runSingleJobInternal(preparedSteps, templateName, username, learn);
                drainQueue();
            } finally {
                finishRun();
            }
        }
    }

    private void runSingleJobInternal(List<StepDto> steps, String templateName, String username, boolean learn) {
        this.isPaused = false;
        this.lastError = "";
        this.lastNotice = "";
        this.learned = null;
        this.currentTemplateName = templateName != null ? templateName : "Sequence";
        this.currentTriggeredBy = username != null ? username : "admin";
        this.totalStepsCount = steps.size();
        this.currentStepIndex = 0;
        this.currentStepDescription = "Preparing Desktop Robot (5s)...";
        this.currentRemainingSeconds = calculateTotalDuration(steps) + 5.0;

        System.out.println("[▶️ MAIN START] " + templateName + " by [" + this.currentTriggeredBy + "] (Total steps: " + steps.size() + ")");

        if (!smartSleep(5000)) {
            return;
        }

        if (learn) this.learned = new HashMap<>();
        if (executeSteps(steps, null) && learn) saveLearned();
        System.out.println("[✅ MAIN FINISHED] " + templateName + (lastError.isEmpty() ? " completed" : " ended with a problem: " + lastError));
    }

    /**
     * Expands macros and settles the wait before each step.
     *
     * Stable timing (default, unchanged for existing workflows): any delay of 1s or less waits 1.8s.
     * Exact timing: every step waits exactly the delay the user typed.
     */
    private List<StepDto> prepareSteps(List<StepDto> steps, String username, boolean exactTiming) {
        List<StepDto> expanded = expandPipelineSteps(steps, username, 0, exactTiming);
        expanded.forEach(s -> s.setDelay(settleDelay(s.getDelay(), exactTiming)));
        return expanded;
    }

    static double settleDelay(Double delay, boolean exactTiming) {
        double d = delay != null ? delay : 1.0;
        if (exactTiming) return Math.max(0, d);
        return d <= 1.0 ? 1.8 : d;
    }

    /**
     * Recursively flattens any macro / procedure inside the steps pipeline
     * so it executes synchronously step-by-step without skipping.
     */
    private List<StepDto> expandPipelineSteps(List<StepDto> rawSteps, String username, int depth, boolean exactTiming) {
        if (rawSteps == null) return new ArrayList<>();
        if (depth > 5) {
            System.err.println("[-] Circular macro reference detected (max depth 5). Stopping expansion.");
            return new ArrayList<>();
        }

        List<StepDto> expanded = new ArrayList<>();

        for (StepDto step : rawSteps) {
            String actionName = step.getActionName();

            // Only treat as macro if it explicitly starts with CUSTOM_PROC_ or type is MACRO.
            boolean isMacro = "MACRO".equalsIgnoreCase(step.getType())
                    || (actionName != null && actionName.startsWith("CUSTOM_PROC_"));

            if (isMacro) {
                String subName = actionName;
                if (actionName != null && actionName.startsWith("CUSTOM_PROC_")) {
                    subName = actionName.substring("CUSTOM_PROC_".length());
                }

                // Fallback to parameter if actionName is generic
                if ((subName == null || subName.isEmpty() || "MACRO".equalsIgnoreCase(subName)) && step.getParameter() != null) {
                    subName = step.getParameter();
                }

                try {
                    TemplateDto subTemplate = templateService.getTemplateByNameAndUser(subName, username);
                    if (subTemplate != null && subTemplate.getSteps() != null && !subTemplate.getSteps().isEmpty()) {
                        List<StepDto> subStepsExpanded = expandPipelineSteps(subTemplate.getSteps(), username, depth + 1, exactTiming);

                        // If user put a post-delay on the macro step itself, add it to the final step of the macro
                        if (exactTiming && !subStepsExpanded.isEmpty()) {
                            // Exact timing: the macro's own delay is the wait before the macro starts
                            StepDto first = subStepsExpanded.get(0);
                            first.setDelay(settleDelay(step.getDelay(), true) + settleDelay(first.getDelay(), true));
                        } else if (!subStepsExpanded.isEmpty()) {
                            StepDto lastSub = subStepsExpanded.get(subStepsExpanded.size() - 1);
                            StepDto cloneLast = cloneStep(lastSub);

                            // Apply the 1.8s rule to the macro transition delay
                            double parentDelay = step.getDelay() != null ? step.getDelay() : 1.0;
                            if (parentDelay <= 1.0) parentDelay = 1.8;

                            double lastSubDelay = lastSub.getDelay() != null ? lastSub.getDelay() : 1.0;
                            if (lastSubDelay <= 1.0) lastSubDelay = 1.8;

                            cloneLast.setDelay(lastSubDelay + parentDelay);
                            subStepsExpanded.set(subStepsExpanded.size() - 1, cloneLast);
                        }

                        expanded.addAll(subStepsExpanded);
                        continue; // Skip adding the macro container step itself
                    }
                } catch (Exception e) {
                    System.err.println("[-] Warning: Failed to expand macro '" + subName + "': " + e.getMessage());
                }
            }

            expanded.add(cloneStep(step));
        }

        return expanded;
    }

    private StepDto cloneStep(StepDto src) {
        StepDto copy = new StepDto();
        copy.setOrderIndex(src.getOrderIndex());
        copy.setType(src.getType());
        copy.setActionName(src.getActionName());
        copy.setParameter(src.getParameter());
        copy.setXCoordinate(src.getXCoordinate());
        copy.setYCoordinate(src.getYCoordinate());
        copy.setDelay(src.getDelay());
        copy.setImage(src.getImage());
        copy.setId(src.getId());
        return copy;
    }

    public double calculateTotalDuration(List<StepDto> steps) {
        if (steps == null) return 0.0;
        double total = 0;
        for (StepDto s : steps) {
            total += s.getDelay() != null ? s.getDelay() : 0;
        }
        return total;
    }

    /** @return true when every step ran */
    private boolean executeSteps(List<StepDto> steps, String currentFilePath) {
        for (int i = 0; i < steps.size(); i++) {
            if (!isRunActive()) {
                System.out.println("[!] Execution aborted.");
                return false;
            }

            StepDto step = steps.get(i);
            this.currentStepIndex = i + 1;
            this.currentStepDescription = formatStepDescription(step);
            this.currentRemainingSeconds = calculateTotalDuration(steps.subList(i, steps.size()));

            if (!smartSleep((long) (step.getDelay() * 1000))) return false;

            if ("BROWSE_AND_INJECT_FILES".equals(step.getActionName()) && "ACTION".equalsIgnoreCase(step.getType())) {
                handleBrowseAndInject(steps, i);
                return isRunActive();
            }

            try {
                executeStep(step, currentFilePath, i + 1);
            } catch (Exception e) {
                // Going on after a step that crashed would click in the wrong place
                String shot = eye.saveFailure();
                reportProblem("Step " + (i + 1) + " (" + formatStepDescription(step) + ") failed, run stopped: " + e.getMessage()
                        + (shot != null ? ". Screen saved on the robot PC: " + shot : ""));
                return false;
            }
        }
        return isRunActive();
    }

    private void executeStep(StepDto step, String currentFilePath, int stepNumber) {
        if ("CLICK".equalsIgnoreCase(step.getType())) {
            if (step.getXCoordinate() == null || step.getYCoordinate() == null) {
                throw new IllegalStateException("no X/Y position");
            }
            Point target = locate(step);
            if (target == null) return; // stopped while waiting
            int x = target.x, y = target.y;
            if ("RIGHT_CLICK".equals(step.getActionName())) robotExecutor.rightClick(x, y);
            else if ("DOUBLE_CLICK".equals(step.getActionName())) robotExecutor.doubleClick(x, y);
            else robotExecutor.mouseClick(x, y);
        }
        else if ("ACTION".equalsIgnoreCase(step.getType())) {
            String actionName = step.getActionName();

            if ("WAIT_FOR_IMAGE".equals(actionName)) {
                if (step.getImage() == null) throw new IllegalStateException("no picture to wait for, pick one with Sniper");
                locate(step);
            }
            else if ("COPY_EXCEL_IN_PARTS".equals(actionName)) {
                copyExcelInParts(step.getParameter());
            }
            else if ("TYPE_CURRENT_FILE".equals(actionName)) {
                if (currentFilePath != null) robotExecutor.pasteText(currentFilePath);
                else robotExecutor.pasteText(contextManager.getCurrentLoopFile());
            }
            else if ("TYPE_LAST_SAVED_FILE".equals(actionName)) {
                String lastFile = contextManager.getLastSavedFilePath();
                if (lastFile != null && !lastFile.isEmpty()) {
                    robotExecutor.pasteText(lastFile);
                }
            }
            else if ("TYPE_MOTHER_DESTINATION_FILE".equals(actionName)) {
                robotExecutor.pasteText(contextManager.getFullMotherFilePath());
            }
            else if ("COPY_MOTHER_DESTINATION_TO_CLIPBOARD".equals(actionName)) {
                try {
                    Toolkit.getDefaultToolkit().getSystemClipboard()
                            .setContents(new StringSelection(contextManager.getFullMotherFilePath()), null);
                } catch (Exception e) {}
            }
            else if ("CLEAR_CLIPBOARD".equals(actionName)) {
                contextManager.ensureClipboardCleared();
            }
            else if ("TYPE_TEXT".equals(actionName)) {
                if (step.getParameter() != null) robotExecutor.pasteText(step.getParameter());
            }
            else if ("TYPE_KEYS".equals(actionName)) {
                if (step.getParameter() != null) robotExecutor.typeKeyByKey(step.getParameter(), this::isRunActive);
            }
            else if ("DETECT_LATEST_DOWNLOADED_FILE".equals(actionName)) {
                String targetFolder = (step.getParameter() != null && !step.getParameter().trim().isEmpty())
                        ? step.getParameter().trim()
                        : System.getProperty("user.home") + "/Downloads";
                contextManager.detectLatestFileInDirectory(targetFolder);
            }
            else if ("SET_MOTHER_DESTINATION".equals(actionName)) {
                handleSetMotherDestination(step.getParameter());
            }
            else if ("SAVE_CLIPBOARD_TO_MOTHER_DESTINATION".equals(actionName)) {
                if (!contextManager.saveClipboardToFile(contextManager.getMotherFolderPath(), contextManager.getMotherFileName())) {
                    // Going on would upload the file saved before this one
                    throw new IllegalStateException("nothing was saved, the clipboard is empty or the folder is not writable");
                }
            }
            else if ("SAVE_CLIPBOARD_TO_CSV".equals(actionName)) {
                if (!handleSaveClipboardToCsv(step.getParameter())) {
                    // Going on would upload the file saved before this one
                    throw new IllegalStateException("nothing was saved, the clipboard is empty or the folder is not writable");
                }
            }
            else if ("SMART_MIG_LOGIN_OR_SKIP".equals(actionName) || "CHECK_LOGIN_AND_AUTH".equals(actionName)) {
                robotExecutor.handleSmartMigLogin(step.getParameter());
            }
            else if ("OPEN_CHROME".equals(actionName) || "EXECUTE_CMD".equals(actionName)) {
                handleOpenChrome(step.getParameter());
            }
            else if ("FOCUS_WINDOW".equals(actionName)) {
                String targetTitle = (step.getParameter() != null && !step.getParameter().trim().isEmpty())
                        ? step.getParameter().trim()
                        : "Citrix";
                robotExecutor.focusWindowOS(targetTitle);
            }
            else if (!robotExecutor.executeSpecialAction(actionName)) {
                reportProblem("Step " + stepNumber + ": unknown action or missing macro '" + actionName + "', skipped");
            }
        }
        else {
            reportProblem("Step " + stepNumber + ": unknown action or missing macro '" + step.getActionName() + "', skipped");
        }
    }

    /**
     * Where to click. With a picture: waits until it is on the screen and follows it if it moved.
     *
     * @return null when the run was stopped meanwhile
     */
    private Point locate(StepDto step) {
        int x = step.getXCoordinate() != null ? step.getXCoordinate() : 0;
        int y = step.getYCoordinate() != null ? step.getYCoordinate() : 0;
        if (step.getImage() == null || step.getImage().isEmpty()) {
            learn(step, x, y);
            return new Point(x, y);
        }

        JsonNode options = readOptions(step.getParameter());
        double seconds = options.path("wait").asDouble(60);
        this.currentStepDescription = "Waiting to see: " + formatStepDescription(step);
        Point found = eye.waitFor(step.getImage(), x, y, seconds, this::isRunActive);
        if (found != null || !isRunActive()) return found;
        if ("continue".equals(options.path("missing").asText())) return new Point(x, y);
        throw new IllegalStateException("what it waits for was not displayed after " + Math.round(seconds) + "s");
    }

    private JsonNode readOptions(String parameter) {
        try {
            if (parameter != null && parameter.startsWith("{")) return objectMapper.readTree(parameter);
        } catch (Exception e) {
            System.err.println("[-] Unreadable step options, using the defaults: " + parameter);
        }
        return objectMapper.createObjectNode();
    }

    /** A macro runs several times in a pipeline: keep its picture only if the place looks the same every time. */
    private void learn(StepDto step, int x, int y) {
        if (learned == null || step.getId() == null) return;
        String known = learned.get(step.getId());
        if (known == null) {
            String image = eye.rememberUnderMouse(x, y);
            learned.put(step.getId(), image != null ? image : "");
        } else if (!known.isEmpty() && !eye.looksLike(known, x, y)) {
            learned.put(step.getId(), "");
        }
    }

    private void saveLearned() {
        Map<Long, String> images = new HashMap<>(learned);
        images.values().removeIf(String::isEmpty);
        int skipped = learned.size() - images.size();
        int saved = images.isEmpty() ? 0 : templateService.saveImages(images);
        this.lastNotice = "Learned " + saved + " click" + (saved == 1 ? "" : "s")
                + (skipped > 0 ? ". " + skipped + " kept on X/Y: the screen there is plain or changes between runs" : "");
    }

    private void copyExcelInParts(String parameter) {
        JsonNode options = readOptions(parameter);
        try {
            int rows = excelCopier.copy(contextManager.getFullMotherFilePath(), options.path("rows").asInt(10_000),
                    !"continue".equals(options.path("hashes").asText()), this::isRunActive,
                    done -> this.currentStepDescription = "Copying Excel: " + done + " rows");
            if (rows > 0) this.lastNotice = rows + " rows saved in " + contextManager.getMotherFileName();
        } catch (IOException e) {
            throw new IllegalStateException("the file could not be written: " + e.getMessage());
        }
    }

    private void handleBrowseAndInject(List<StepDto> steps, int currentIndex) {
        try {
            StepDto step = steps.get(currentIndex);
            JsonNode config = objectMapper.readTree(step.getParameter());
            String mode = config.get("mode").asText();
            JsonNode filesNode = config.get("files");

            List<String> files = new ArrayList<>();
            if (filesNode.isArray()) {
                for (JsonNode fileNode : filesNode) {
                    if (fileNode.get("selected").asBoolean()) {
                        files.add(fileNode.get("path").asText());
                    }
                }
            }

            if ("ALL".equals(mode)) {
                String allPaths = "\"" + String.join("\" \"", files) + "\"";
                robotExecutor.pasteText(allPaths);
            }
            else if ("LOOP".equals(mode)) {
                List<StepDto> remainingSteps = steps.subList(currentIndex + 1, steps.size());
                for (int f = 0; f < files.size(); f++) {
                    if (!isRunActive()) break;
                    contextManager.setCurrentLoopFile(files.get(f));
                    executeSteps(remainingSteps, contextManager.getCurrentLoopFile());
                    if (f < files.size() - 1) smartSleep(1000);
                }
            }
        } catch (Exception e) {
            reportProblem("Browse & loop step failed: " + e.getMessage());
        }
    }

    private void handleSetMotherDestination(String parameter) {
        try {
            if (parameter != null && parameter.startsWith("{")) {
                JsonNode config = objectMapper.readTree(parameter);
                if (config.has("folder") && !config.get("folder").asText().isEmpty()) {
                    contextManager.setMotherFolderPath(config.get("folder").asText());
                }
                if (config.has("filename") && !config.get("filename").asText().isEmpty()) {
                    contextManager.setMotherFileName(config.get("filename").asText());
                }
            } else if (parameter != null && !parameter.isEmpty()) {
                contextManager.setMotherFolderPath(parameter);
            }
        } catch (Exception e) {}
    }

    private boolean handleSaveClipboardToCsv(String parameter) {
        String folderPath = "C:\\Nexus_Data";
        String fileName = "Extracted_Data.csv";
        try {
            if (parameter != null && parameter.startsWith("{")) {
                JsonNode config = objectMapper.readTree(parameter);
                if (config.has("folder") && !config.get("folder").asText().isEmpty()) {
                    folderPath = config.get("folder").asText();
                }
                if (config.has("filename") && !config.get("filename").asText().isEmpty()) {
                    fileName = config.get("filename").asText();
                }
            } else if (parameter != null && !parameter.isEmpty()) {
                fileName = parameter;
            }
        } catch (Exception e) {}
        return contextManager.saveClipboardToFile(folderPath, fileName);
    }

    private void handleOpenChrome(String parameter) {
        try {
            String cmd = (parameter != null && !parameter.trim().isEmpty())
                    ? parameter
                    : "start chrome --user-data-dir=\"%TEMP%\\nexus_fresh_profile\" --ignore-certificate-errors --incognito --no-first-run --no-default-browser-check --disable-features=ProfilePickerOnStartup --start-maximized \"https://mig-dashboard.kyntus.fr/\"";
            Runtime.getRuntime().exec(new String[]{"cmd", "/c", cmd});
            smartSleep(3500);
        } catch (Exception e) {
            System.err.println("Failed to execute OS command: " + e.getMessage());
        }
    }

    private String formatStepDescription(StepDto step) {
        if ("CLICK".equalsIgnoreCase(step.getType())) {
            String kind = "RIGHT_CLICK".equals(step.getActionName()) ? "Right click"
                    : "DOUBLE_CLICK".equals(step.getActionName()) ? "Double click" : "Click";
            return kind + " (" + step.getXCoordinate() + ", " + step.getYCoordinate() + ")";
        } else {
            String name = step.getActionName() != null ? step.getActionName() : "ACTION";
            if ("WAIT_FOR_IMAGE".equals(name)) return "Wait for a part of the screen";
            if ("COPY_EXCEL_IN_PARTS".equals(name)) return "Copy Excel in parts -> " + contextManager.getMotherFileName();
            if (name.startsWith("CUSTOM_PROC_")) return "Macro: " + name.replace("CUSTOM_PROC_", "");
            if ("SMART_MIG_LOGIN_OR_SKIP".equals(name) || "CHECK_LOGIN_AND_AUTH".equals(name)) return "Smart SSL Bypass & Direct Login";
            if ("SAVE_CLIPBOARD_TO_MOTHER_DESTINATION".equals(name)) return "Save -> Mother Path (" + contextManager.getMotherFileName() + ")";
            if ("TYPE_MOTHER_DESTINATION_FILE".equals(name)) return "Type Mother File -> " + contextManager.getMotherFileName();
            if ("COPY_MOTHER_DESTINATION_TO_CLIPBOARD".equals(name)) return "Copy Mother Path -> Clipboard";
            return name;
        }
    }

    /** Waits without drifting, reacts to Stop and Pause within 100ms. */
    private boolean smartSleep(long milliseconds) {
        long remaining = milliseconds;
        while (isRunActive()) {
            if (remaining <= 0 && !isPaused) return true;
            long slice = isPaused ? 100 : Math.min(100, remaining);
            long startedAt = System.nanoTime();
            try {
                Thread.sleep(slice);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
            if (!isPaused) {
                long elapsed = (System.nanoTime() - startedAt) / 1_000_000;
                remaining -= elapsed;
                this.currentRemainingSeconds = Math.max(0, this.currentRemainingSeconds - elapsed / 1000.0);
            }
        }
        return false;
    }
}

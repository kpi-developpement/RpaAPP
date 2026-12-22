package com.nexus.RPA.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

public class RpaDtos {

    @Data
    public static class StepDto {
        private Integer orderIndex;
        private String type;

        @JsonProperty("xCoordinate")
        private Integer xCoordinate;

        @JsonProperty("yCoordinate")
        private Integer yCoordinate;

        private Double delay;
        private String actionName;
        private String parameter;

        /** What the screen shows around the click, see ScreenEye. */
        private String image;

        /** Row this step was read from: lets a learning run save its pictures. Never read from a request. */
        @JsonIgnore
        private Long id;

        /** Workflow or macro this step belongs to. */
        @JsonIgnore
        private String templateName;

        /** Delay as saved in the workflow; a run works with adjusted ones. */
        @JsonIgnore
        private Double savedDelay;
    }

    @Data
    public static class TemplateDto {
        private Long id;
        private String name;
        private String ownerUsername;
        private List<StepDto> steps;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class QueueItemDto {
        private String jobId;
        private String templateName;
        private String requestedBy;
        private double estimatedDurationSeconds;
        private double estimatedWaitSecondsBeforeStart;
        private int position;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PlayTriggerResponseDto {
        private String status; // "STARTED" or "QUEUED"
        private String message;
        private int queuePosition;
        private double estimatedWaitSeconds;
    }

    /** What the user sees of a paused run. */
    @Data
    public static class ReviewDto {
        /** False while the robot is still finishing a step. */
        private boolean ready;
        private boolean learning;
        /** Place of the step about to run, from 1; one past the last when nothing is left. */
        private int next;
        private List<ReviewStepDto> steps;
    }

    @Data
    public static class ReviewStepDto {
        /** Place in the run, from 1. */
        private int position;
        private String templateName;
        /** Place in its own workflow or macro, from 1. */
        private int stepNumber;
        private String type;
        private String description;
        /** See PlaybackService.Verdict; null when it has not run yet. */
        private String verdict;
        /** The screen as it was when this step clicked is available. */
        private boolean hasScreen;
    }

    /** One screen of the robot PC. Positions are those of the clicks, so its corner is not always 0,0. */
    @Data
    @AllArgsConstructor
    public static class ScreenDto {
        private int left;
        private int top;
        private int width;
        private int height;
        /** Where the robot clicked, null when it did not. */
        private Integer clickedX;
        private Integer clickedY;
        /** base64 png */
        private String image;
    }

    @Data
    public static class StepFixDto {
        private StepDto step;
        /** Place of the step on whose screen the user clicked the position, 0 for the paused screen, null when not picked there. */
        private Integer pickedOn;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PlaybackStatusDto {
        private boolean playing;
        private boolean paused;
        private String templateName;
        private String triggeredByUser;
        private int currentStep;
        private int totalSteps;
        private String stepDescription;
        private double remainingSeconds;
        private double totalQueueWaitSeconds;
        private int progressPercent;
        private int queueSize;
        /** Last step that could not run as configured; empty when all went well. */
        private String lastError;
        /** Good news about the last run, such as the pictures it learned. */
        private String lastNotice;
        private List<QueueItemDto> queue;
    }
}
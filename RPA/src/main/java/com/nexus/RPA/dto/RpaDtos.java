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

    /** What the user sees of a paused run: the step just done and the one about to run. */
    @Data
    public static class ReviewDto {
        /** False while the robot is still finishing a step. */
        private boolean ready;
        private boolean learning;
        private ReviewStepDto done;
        private ReviewStepDto next;
    }

    @Data
    public static class ReviewStepDto {
        /** Place in the run, from 1. */
        private int position;
        private String templateName;
        /** Place in its own workflow or macro, from 1. */
        private int stepNumber;
        private String type;
        private String actionName;
        private String description;

        @JsonProperty("xCoordinate")
        private Integer xCoordinate;

        @JsonProperty("yCoordinate")
        private Integer yCoordinate;

        private boolean hasImage;
        /** See PlaybackService.Verdict. */
        private String verdict;
        /** The screen around the click: "dx,dy,base64 jpeg". */
        private String view;
    }

    /** Null fields are left as they are. The picture always goes with the position. */
    @Data
    public static class StepFixDto {
        @JsonProperty("xCoordinate")
        private Integer xCoordinate;

        @JsonProperty("yCoordinate")
        private Integer yCoordinate;

        private String image;
        private String parameter;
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
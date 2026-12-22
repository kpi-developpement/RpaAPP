export interface Step {
  orderIndex: number;
  type: "CLICK" | "ACTION" | "MACRO";
  xCoordinate?: number;
  yCoordinate?: number;
  delay: number;
  actionName?: string;
  parameter?: string;
  /** "dx,dy,base64 png": what the screen shows around the click. The robot waits to see it. */
  image?: string;
}

export interface AuthResponse {
  token: string;
  username: string;
}

export interface Template {
  id?: number;
  name: string;
  ownerUsername?: string;
  steps: Step[];
}

export interface QueueItem {
  jobId: string;
  templateName: string;
  requestedBy: string;
  estimatedDurationSeconds: number;
  estimatedWaitSecondsBeforeStart: number;
  position: number;
}

export interface PlayTriggerResponse {
  status: "STARTED" | "QUEUED";
  message: string;
  queuePosition: number;
  estimatedWaitSeconds: number;
}

export type StepVerdict =
  | "FOUND" | "MOVED" | "NOT_SEEN" | "LEARNED" | "SAME" | "CHANGED" | "NO_PICTURE"
  | "DONE" | "DISPLAYED" | "NOT_DISPLAYED" | "FAILED" | "CORRECTED";

/** One step of a paused run. */
export interface ReviewStep {
  position: number;
  templateName: string | null;
  stepNumber: number;
  type: string;
  actionName: string | null;
  description: string;
  xCoordinate: number | null;
  yCoordinate: number | null;
  hasImage: boolean;
  verdict: StepVerdict;
  /** "dx,dy,base64 jpeg": the screen around the click, which is at (dx, dy). */
  view: string | null;
}

export interface Review {
  ready: boolean;
  learning: boolean;
  done: ReviewStep | null;
  next: ReviewStep | null;
}

export interface StepFix {
  xCoordinate?: number;
  yCoordinate?: number;
  image?: string;
  parameter?: string;
}

export interface PlaybackStatus {
  playing: boolean;
  paused: boolean;
  templateName: string;
  triggeredByUser?: string;
  currentStep: number;
  totalSteps: number;
  stepDescription: string;
  remainingSeconds: number;
  totalQueueWaitSeconds?: number;
  progressPercent: number;
  queueSize?: number;
  lastError?: string;
  lastNotice?: string;
  queue?: QueueItem[];
}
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
  description: string;
  /** Null when it has not run yet. */
  verdict: StepVerdict | null;
  hasScreen: boolean;
}

export interface Review {
  ready: boolean;
  learning: boolean;
  /** Position of the step about to run; one past the last when nothing is left. */
  next: number;
  steps: ReviewStep[] | null;
}

/** One screen of the robot PC. A click at (x, y) is at (x - left, y - top) in the picture. */
export interface RobotScreen {
  left: number;
  top: number;
  width: number;
  height: number;
  clickedX: number | null;
  clickedY: number | null;
  image: string;
}

export interface StepFix {
  step: Step;
  /** Position of the step on whose screen the place was picked, 0 for the paused screen. */
  pickedOn?: number;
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
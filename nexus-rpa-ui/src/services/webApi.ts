import axios from "axios";
import { Template, PlaybackStatus, PlayTriggerResponse, Review, RobotScreen, Step, StepFix } from "../types";
import { isExactTiming } from "./runSettings";

// 1. MASTER SERVER API (Pour Auth, Users, Templates)
const getServerApiUrl = (): string => {
  if (typeof window !== "undefined") {
    const currentHost = window.location.hostname;
    return `http://${currentHost}:9833`;
  }
  return "http://10.10.10.25:9833";
};

const DEFAULT_ROBOT_URL = "http://10.10.10.50:9833";

// 2. WORKER NODE API (Pour Playback, Recording)
export const getRobotBaseUrl = (): string => {
  if (typeof window !== "undefined") {
    const saved = localStorage.getItem("nexus_robot_node_url");
    if (saved && saved.trim().length > 0) {
      return saved.trim().replace(/\/+$/, "");
    }
  }
  return DEFAULT_ROBOT_URL;
};

/**
 * True when the user picked a robot. The login page used to save the default address
 * for everyone, so that address alone is not a choice.
 */
export const hasChosenRobot = (): boolean => {
  const saved = localStorage.getItem("nexus_robot_node_url")?.trim();
  if (!saved) return false;
  return localStorage.getItem("nexus_robot_node_chosen") === "1" || saved !== DEFAULT_ROBOT_URL;
};

/** True only for a machine with a screen: the headless master answers but cannot click. */
const canRunRobot = async (url: string): Promise<boolean> => {
  try {
    const res = await axios.get(`${url}/api/v1/rpa/agent`, { timeout: 2000 });
    return res.data?.canExecute === true;
  } catch {
    return false;
  }
};

/**
 * Finds the robot running on the PC that has this page open. Browsers may refuse
 * "localhost" from a plain http page, so the PC's own network address is tried too.
 */
export const findRobotOnThisPc = async (): Promise<string | null> => {
  const candidates = ["http://localhost:9833"];
  try {
    const res = await axios.get(`${getServerApiUrl()}/api/v1/rpa/whoami`, { timeout: 2000 });
    const ip: string = res.data?.ip ?? "";
    if (/^\d+(\.\d+){3}$/.test(ip)) candidates.push(`http://${ip}:9833`);
  } catch {
    /* older master: localhost only */
  }
  const usable = await Promise.all(candidates.map(canRunRobot));
  return candidates.find((_, i) => usable[i]) ?? null;
};

export const setRobotBaseUrl = (url: string) => {
  if (typeof window !== "undefined") {
    let formatted = url.trim().replace(/\/+$/, "");
    if (!formatted.startsWith("http://") && !formatted.startsWith("https://")) {
      formatted = "http://" + formatted;
    }
    localStorage.setItem("nexus_robot_node_url", formatted);
    localStorage.setItem("nexus_robot_node_chosen", "1");
  }
};

const getHeaders = () => {
  const token = typeof window !== "undefined" ? localStorage.getItem("nexus_web_token") : null;
  return token ? { Authorization: `Bearer ${token}` } : {};
};

/**
 * Status de-duplication.
 * The dashboard polls /play/status every 750ms and stores the result in React
 * state. A brand-new object every poll forced a full dashboard re-render
 * (cards, KPIs, sparklines) even when nothing changed. Returning the SAME
 * object reference when the payload is identical lets React skip the render
 * entirely — no change needed in page.tsx.
 */
let lastStatusJson = "";
let lastStatus: PlaybackStatus | null = null;

export const webApi = {
  // ==========================================
  // MASTER SERVER CALLS (Auth & DB)
  // ==========================================
  login: async (credentials: { username: string; password: string }) => {
    const res = await axios.post(`${getServerApiUrl()}/api/v1/auth/login`, credentials);
    return res.data;
  },

  register: async (userData: { username: string; password: string }) => {
    const res = await axios.post(`${getServerApiUrl()}/api/v1/auth/register`, userData, {
      headers: getHeaders(),
    });
    return res.data;
  },

  getUsers: async (): Promise<string[]> => {
    const res = await axios.get(`${getServerApiUrl()}/api/v1/auth/users`, {
      headers: getHeaders(),
    });
    return res.data;
  },

  deleteUser: async (username: string): Promise<void> => {
    await axios.delete(`${getServerApiUrl()}/api/v1/auth/users/${username}`, {
      headers: getHeaders(),
    });
  },

  getTemplates: async (): Promise<Template[]> => {
    const res = await axios.get(`${getServerApiUrl()}/api/v1/rpa/templates`, {
      headers: getHeaders(),
    });
    return res.data;
  },

  getAllSystemTemplates: async (): Promise<Template[]> => {
    const res = await axios.get(`${getServerApiUrl()}/api/v1/rpa/templates/all`, {
      headers: getHeaders(),
    });
    return res.data;
  },

  /** Creates the template, or replaces the one the signed-in user has under the same name. */
  saveTemplate: async (template: Template): Promise<Template> => {
    const res = await axios.post(`${getServerApiUrl()}/api/v1/rpa/templates`, template, {
      headers: getHeaders(),
    });
    return res.data;
  },

  deleteTemplate: async (id: number): Promise<void> => {
    await axios.delete(`${getServerApiUrl()}/api/v1/rpa/templates/${id}`, {
      headers: getHeaders(),
    });
  },

  dispatchTemplate: async (templateId: number, targetUsername: string): Promise<string> => {
    const res = await axios.post(
      `${getServerApiUrl()}/api/v1/rpa/templates/${templateId}/dispatch/${targetUsername}`,
      {},
      { headers: getHeaders() }
    );
    return res.data;
  },

  // ==========================================
  // WORKER NODE CALLS (Execution on PC)
  // ==========================================
  playTemplate: async (name: string, learn = false): Promise<PlayTriggerResponse> => {
    // Hna kan-siftou l'ordre l'PC Physique
    const res = await axios.post(
      `${getRobotBaseUrl()}/api/v1/rpa/play/${encodeURIComponent(name)}`,
      {},
      { headers: getHeaders(), params: { exactTiming: isExactTiming(), learn } }
    );
    return res.data;
  },

  /** Waits for the next mouse click on the robot PC. No image when the place is plain or the robot is an older one. */
  captureClick: async (signal: AbortSignal): Promise<{ x: number; y: number; image?: string | null }> => {
    const res = await axios.get(`${getRobotBaseUrl()}/api/v1/rpa/record/single-click`, {
      headers: getHeaders(),
      signal,
      timeout: 60000,
    });
    return res.data;
  },

  cancelQueuedJob: async (jobId: string): Promise<void> => {
    await axios.delete(`${getRobotBaseUrl()}/api/v1/rpa/play/queue/${jobId}`, {
      headers: getHeaders(),
    });
  },

  getPlaybackStatus: async (): Promise<PlaybackStatus> => {
    const res = await axios.get(`${getRobotBaseUrl()}/api/v1/rpa/play/status`, {
      headers: getHeaders(),
      timeout: 2500,
    });
    const json = JSON.stringify(res.data);
    if (lastStatus && json === lastStatusJson) return lastStatus; // same ref → no re-render
    lastStatusJson = json;
    lastStatus = res.data;
    return res.data;
  },

  pausePlayback: async (): Promise<void> => {
    await axios.post(`${getRobotBaseUrl()}/api/v1/rpa/play/pause`, {}, { headers: getHeaders() });
  },

  /** Leaves 5s to bring the app back to the front. Without a position, goes on from where it was paused. */
  resumePlayback: async (from?: number): Promise<void> => {
    await axios.post(`${getRobotBaseUrl()}/api/v1/rpa/play/resume`, {}, { headers: getHeaders(), params: { from, wait: 5 } });
  },

  /** The steps around the point where the run is paused. */
  getReview: async (): Promise<Review> => {
    const res = await axios.get(`${getRobotBaseUrl()}/api/v1/rpa/play/review`, { headers: getHeaders(), timeout: 5000 });
    return res.data;
  },

  /** A step of the paused run, as saved in its workflow. */
  getReviewStep: async (position: number): Promise<Step> => {
    const res = await axios.get(`${getRobotBaseUrl()}/api/v1/rpa/play/review/${position}`, { headers: getHeaders() });
    return res.data;
  },

  /** What the robot PC showed when a step clicked, or when the run was paused (0). */
  getReviewScreen: async (position: number): Promise<RobotScreen | null> => {
    const res = await axios.get(`${getRobotBaseUrl()}/api/v1/rpa/play/review/${position}/screen`, { headers: getHeaders() });
    return res.status === 204 ? null : res.data;
  },

  retakeScreen: async (waitSeconds: number): Promise<void> => {
    await axios.post(`${getRobotBaseUrl()}/api/v1/rpa/play/review/screen`, {}, { headers: getHeaders(), params: { wait: waitSeconds } });
  },

  // Each change goes into the paused run and the saved workflow.
  // They return false when only the run was changed, because the workflow was edited meanwhile.
  fixStep: async (position: number, fix: StepFix): Promise<boolean> => {
    const res = await axios.put(`${getRobotBaseUrl()}/api/v1/rpa/play/review/${position}`, fix, { headers: getHeaders() });
    return res.data.saved;
  },

  insertStep: async (position: number, before: boolean, fix: StepFix): Promise<boolean> => {
    const res = await axios.post(`${getRobotBaseUrl()}/api/v1/rpa/play/review/${position}`, fix, { headers: getHeaders(), params: { before } });
    return res.data.saved;
  },

  removeStep: async (position: number): Promise<boolean> => {
    const res = await axios.delete(`${getRobotBaseUrl()}/api/v1/rpa/play/review/${position}`, { headers: getHeaders() });
    return res.data.saved;
  },

  stopPlayback: async (): Promise<void> => {
    await axios.post(`${getRobotBaseUrl()}/api/v1/rpa/play/stop`, {}, { headers: getHeaders() });
  },
};
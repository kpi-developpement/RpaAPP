/**
 * How long the robot waits before each step.
 *  - stable (default): delays of 1s or less become 1.8s, as existing workflows always ran
 *  - exact: the robot waits exactly the delay written on each step
 */
const KEY = "nexus_exact_timing";

export const isExactTiming = (): boolean =>
  typeof window !== "undefined" && localStorage.getItem(KEY) === "1";

export const setExactTiming = (exact: boolean) => localStorage.setItem(KEY, exact ? "1" : "0");

"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { Target } from "lucide-react";
import SymbioteButton from "@/components/ui/SymbioteButton";
import { webApi } from "@/services/webApi";

const SWITCH_SECONDS = 5; // time to bring the target window to the front

export interface PickedPlace {
  x: number;
  y: number;
  image?: string;
}

/** Picks a position by clicking it on the robot PC, after a countdown to bring the right window to the front. */
export function useScreenPick() {
  const [pick, setPick] = useState<{ label: string; countdown: number } | null>(null);
  const abortRef = useRef<AbortController | null>(null);

  const cancelPick = useCallback(() => {
    abortRef.current?.abort();
    abortRef.current = null;
    setPick(null);
  }, []);
  useEffect(() => () => abortRef.current?.abort(), []);

  /** @returns null when cancelled; throws when no click came from the robot PC */
  const startPick = useCallback(async (label: string): Promise<PickedPlace | null> => {
    const abort = new AbortController();
    abortRef.current = abort;
    for (let s = SWITCH_SECONDS; s > 0; s--) {
      setPick({ label, countdown: s });
      await new Promise((r) => setTimeout(r, 1000));
      if (abort.signal.aborted) return null;
    }
    setPick({ label, countdown: 0 });
    try {
      const { x, y, image } = await webApi.captureClick(abort.signal);
      if (abort.signal.aborted) return null;
      setPick(null);
      return { x, y, image: image ?? undefined };
    } catch (error) {
      if (abort.signal.aborted) return null;
      setPick(null);
      throw error;
    }
  }, []);

  const pickOverlay = pick && (
    <div className="web-modal-backdrop">
      <div className="web-modal-shell web-editor-pick" role="status">
        <Target size={34} color="#2563eb" aria-hidden="true" />
        <strong>
          {pick.countdown > 0 ? `Show the target window (${pick.countdown})` : "Now click the target on the robot PC"}
        </strong>
        <p>
          {pick.countdown > 0
            ? "On the robot PC, bring your app to the front (Alt + Tab). The first click after the countdown is saved."
            : `Its position goes into ${pick.label}.`}
        </p>
        <SymbioteButton variant="outline" onClick={cancelPick}>
          CANCEL
        </SymbioteButton>
      </div>
    </div>
  );

  return { isPicking: pick !== null, startPick, cancelPick, pickOverlay };
}

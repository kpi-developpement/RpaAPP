"use client";

import { useEffect, useState } from "react";
import { Gauge } from "lucide-react";
import { isExactTiming, setExactTiming } from "@/services/runSettings";

/** Chooses how the next launches wait between steps. Saved on this PC. */
export default function TimingToggle({ className }: { className: string }) {
  const [exact, setExact] = useState(false);

  useEffect(() => setExact(isExactTiming()), []);

  const toggle = () => {
    setExactTiming(!exact);
    setExact(!exact);
  };

  return (
    <button
      type="button"
      className={className}
      onClick={toggle}
      aria-pressed={exact}
      title={
        exact
          ? "Exact: waits exactly the delay written on each step"
          : "Stable: any delay of 1s or less waits 1.8s"
      }
    >
      <Gauge size={14} color={exact ? "#2563eb" : "#64748b"} />
      {exact ? "Timing: Exact" : "Timing: Stable"}
    </button>
  );
}

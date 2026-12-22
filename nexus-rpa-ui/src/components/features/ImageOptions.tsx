"use client";

import { Eye, X } from "lucide-react";
import { Step } from "../../types";

interface ImageOptionsProps {
  step: Step;
  index: number;
  onUpdateStep: (index: number, field: keyof Step, value: Step[keyof Step]) => void;
}

const readOptions = (raw?: string): { wait?: number; missing?: string } => {
  try {
    return raw?.startsWith("{") ? JSON.parse(raw) : {};
  } catch {
    return {};
  }
};

/** What the robot waits to see before a step, and what it does when it never shows up. */
export default function ImageOptions({ step, index, onUpdateStep }: ImageOptionsProps) {
  if (!step.image) return null;
  const options = readOptions(step.parameter);
  const update = (change: object) => onUpdateStep(index, "parameter", JSON.stringify({ ...options, ...change }));

  return (
    <div className="step-param-drawer step-image-drawer">
      {/* eslint-disable-next-line @next/next/no-img-element -- a tiny inline picture, nothing to optimise */}
      <img src={`data:image/png;base64,${step.image.split(",")[2]}`} alt="What the robot looks for on the screen" />
      <span className="drawer-label">
        <Eye size={13} aria-hidden="true" /> Waits to see this
      </span>
      <label>
        up to
        <input
          type="number"
          min={1}
          value={options.wait ?? 60}
          onChange={(e) => update({ wait: Math.max(1, Number(e.target.value)) })}
        />
        sec
      </label>
      <label>
        then
        <select value={options.missing ?? "stop"} onChange={(e) => update({ missing: e.target.value })}>
          <option value="stop">stop the run</option>
          <option value="continue">{step.type === "CLICK" ? "click X/Y anyway" : "continue anyway"}</option>
        </select>
      </label>
      <button
        type="button"
        className="step-tool-btn"
        onClick={() => onUpdateStep(index, "image", undefined)}
        title="Forget the picture and only use X/Y"
      >
        <X size={13} /> <span>Forget picture</span>
      </button>
    </div>
  );
}

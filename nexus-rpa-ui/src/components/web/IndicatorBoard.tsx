"use client";

import { useMemo } from "react";
import { ChevronDown, ChevronUp, CopyPlus, MousePointer2, Target, Trash2 } from "lucide-react";
import ImageOptions from "@/components/features/ImageOptions";
import { duplicateIndicator, findIndicators, moveIndicator, readMother, removeIndicator } from "@/services/indicators";
import { Step } from "@/types";

interface IndicatorBoardProps {
  steps: Step[];
  setSteps: (change: (prev: Step[]) => Step[]) => void;
  onUpdateStep: (index: number, field: keyof Step, value: Step[keyof Step]) => void;
  onPick: (index: number) => void;
}

/** One card per indicator, showing only what differs from one to the next. */
export default function IndicatorBoard({ steps, setSteps, onUpdateStep, onPick }: IndicatorBoardProps) {
  const indicators = useMemo(() => findIndicators(steps), [steps]);

  return (
    <div className="indicator-board">
      {indicators.map((ind, n) => {
        const mother = readMother(steps[ind.motherIndex]);
        const name = mother.filename.replace(/\.csv$/i, "") || `Indicator ${n + 1}`;
        const setMother = (change: Partial<typeof mother>) =>
          onUpdateStep(ind.motherIndex, "parameter", JSON.stringify({ ...mother, ...change }));

        return (
          <section key={n} className="indicator-card" aria-label={`Indicator ${name}`}>
            <header>
              <span className="indicator-number">{n + 1}</span>
              <h3>{name}</h3>
              <span className="indicator-range">
                steps {ind.start + 1}–{ind.end}
              </span>
              <div className="step-arrows-group">
                <button onClick={() => setSteps((s) => moveIndicator(s, n, n - 1))} disabled={n === 0} aria-label={`Move ${name} up`}>
                  <ChevronUp size={14} />
                </button>
                <button
                  onClick={() => setSteps((s) => moveIndicator(s, n, n + 1))}
                  disabled={n === indicators.length - 1}
                  aria-label={`Move ${name} down`}
                >
                  <ChevronDown size={14} />
                </button>
              </div>
              <button className="step-tool-btn duplicate" onClick={() => setSteps((s) => duplicateIndicator(s, n))}>
                <CopyPlus size={13} /> <span>Duplicate</span>
              </button>
              <button
                className="step-tool-btn delete"
                disabled={indicators.length === 1}
                aria-label={`Remove ${name}`}
                onClick={() => {
                  if (window.confirm(`Remove "${name}" and its ${ind.end - ind.start} steps?`)) setSteps((s) => removeIndicator(s, n));
                }}
              >
                <Trash2 size={14} />
              </button>
            </header>

            <div className="indicator-fields">
              {ind.linkIndex !== null && (
                <label className="wide">
                  <span>Link</span>
                  <input
                    type="text"
                    className="web-input"
                    value={steps[ind.linkIndex].parameter || ""}
                    onChange={(e) => onUpdateStep(ind.linkIndex!, "parameter", e.target.value)}
                  />
                </label>
              )}
              <label>
                <span>Folder on the robot PC</span>
                <input type="text" className="web-input" value={mother.folder} onChange={(e) => setMother({ folder: e.target.value })} />
              </label>
              <label>
                <span>File name</span>
                <input type="text" className="web-input" value={mother.filename} onChange={(e) => setMother({ filename: e.target.value })} />
              </label>
            </div>

            {ind.clickIndexes.map((i, c) => (
              <div key={i} className="indicator-click">
                <div className="indicator-click-row">
                  <span className="step-type-tag click">
                    <MousePointer2 size={13} /> Click {c + 1}
                  </span>
                  {(["xCoordinate", "yCoordinate"] as const).map((axis) => (
                    <label key={axis} className="step-coord-pill">
                      <span>{axis === "xCoordinate" ? "X" : "Y"}</span>
                      <input
                        type="number"
                        value={steps[i][axis] ?? 0}
                        onChange={(e) => {
                          onUpdateStep(i, axis, Number(e.target.value));
                          onUpdateStep(i, "image", undefined); // it shows the old place
                        }}
                      />
                    </label>
                  ))}
                  <button className="step-sniper-btn" onClick={() => onPick(i)}>
                    <Target size={14} className="sniper-icon" /> <span>Sniper</span>
                  </button>
                  <label className="step-delay-pill">
                    <span>after</span>
                    <input
                      type="number"
                      step="0.1"
                      value={steps[i].delay}
                      onChange={(e) => onUpdateStep(i, "delay", Number(e.target.value))}
                    />
                    <span>sec</span>
                  </label>
                </div>
                <ImageOptions step={steps[i]} index={i} onUpdateStep={onUpdateStep} />
              </div>
            ))}

            {ind.macros.length > 0 && <p className="indicator-macros">Then runs: {ind.macros.join(" → ")}</p>}
          </section>
        );
      })}
    </div>
  );
}

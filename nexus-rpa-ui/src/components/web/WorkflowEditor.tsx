"use client";

import { useCallback, useEffect, useState } from "react";
import { Pencil, Save, X } from "lucide-react";
import StepEditor from "@/components/features/StepEditor";
import SymbioteButton from "@/components/ui/SymbioteButton";
import IndicatorBoard from "@/components/web/IndicatorBoard";
import { findIndicators } from "@/services/indicators";
import { useScreenPick } from "@/hooks/useScreenPick";
import { useStepList } from "@/hooks/useStepList";
import { webApi } from "@/services/webApi";
import { Template } from "@/types";

interface WorkflowEditorProps {
  template: Template;
  templates: Template[];
  /** Operators holding their own copy of this workflow. */
  operators: string[];
  robotOnline: boolean;
  onClose: () => void;
  onSaved: (message: string) => void;
}

/** Full-screen step editor of the web dashboard. */
export default function WorkflowEditor({ template, templates, operators, robotOnline, onClose, onSaved }: WorkflowEditorProps) {
  const { steps, setSteps, updateStep, editorProps } = useStepList(template.steps || []);
  const [name, setName] = useState(template.name);
  const [updateOperators, setUpdateOperators] = useState(true);
  const [isSaving, setIsSaving] = useState(false);
  const [error, setError] = useState("");

  // Several indicators in a row: show them as cards, the full list stays one click away
  const hasIndicators = findIndicators(steps).length > 1;
  const [view, setView] = useState<"indicators" | "steps">("indicators");
  const showIndicators = hasIndicators && view === "indicators";

  const isMacro = template.name.startsWith("PROC_");
  const typedName = name.trim();
  const finalName = isMacro && typedName && !typedName.startsWith("PROC_") ? `PROC_${typedName}` : typedName;
  const isCopy = finalName !== template.name;
  const isDirty = isCopy || JSON.stringify(steps) !== JSON.stringify(template.steps || []);

  // ───────────── picking a position on the robot PC ─────────────
  const { isPicking, startPick, cancelPick, pickOverlay } = useScreenPick();
  const pickFor = useCallback(
    async (index: number) => {
      if (!robotOnline) {
        setError("The robot is offline: start it on the target PC to pick a position, or type X and Y.");
        return;
      }
      setError("");
      try {
        const place = await startPick(`step #${index + 1}`);
        if (!place) return;
        updateStep(index, "xCoordinate", place.x);
        updateStep(index, "yCoordinate", place.y);
        updateStep(index, "image", place.image);
        if (!place.image) setError("Position saved without a picture: the screen is plain there, so the robot will click X/Y without looking.");
      } catch {
        setError("No click was received from the robot PC. Try again, or type X and Y.");
      }
    },
    [robotOnline, startPick, updateStep]
  );

  // ───────────── leaving ─────────────
  const requestClose = useCallback(() => {
    if (isSaving) return;
    if (isDirty && !window.confirm("Leave without saving your changes?")) return;
    onClose();
  }, [isDirty, isSaving, onClose]);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key !== "Escape") return;
      if (isPicking) cancelPick();
      // an open list or "move to" box takes this Escape for itself
      else if (!document.querySelector(".web-editor .nx-select.is-open, .web-editor .step-teleport-box")) requestClose();
    };
    window.addEventListener("keydown", onKey, true);
    return () => window.removeEventListener("keydown", onKey, true);
  }, [isPicking, cancelPick, requestClose]);

  useEffect(() => {
    if (!isDirty) return;
    const warn = (e: BeforeUnloadEvent) => e.preventDefault();
    window.addEventListener("beforeunload", warn);
    return () => window.removeEventListener("beforeunload", warn);
  }, [isDirty]);

  // ───────────── saving ─────────────
  const save = async () => {
    if (!finalName) return setError("Give the workflow a name.");
    if (steps.length === 0) return setError("Add at least one step before saving.");
    if (isCopy && templates.some((t) => t.name === finalName) && !window.confirm(`"${finalName}" already exists. Replace it?`)) return;

    setIsSaving(true);
    setError("");
    let saved: Template;
    try {
      saved = await webApi.saveTemplate({ name: finalName, steps });
    } catch {
      setError("The workflow was not saved. Your changes are still here: check the server, then save again.");
      setIsSaving(false);
      return;
    }

    const missed: string[] = [];
    if (!isCopy && updateOperators && saved.id) {
      for (const operator of operators) {
        try {
          await webApi.dispatchTemplate(saved.id, operator);
        } catch {
          missed.push(operator);
        }
      }
    }
    onSaved(
      missed.length > 0
        ? `'${finalName}' saved, but not updated for: ${missed.join(", ")}. Dispatch it to them again.`
        : isCopy
        ? `Copy saved as '${finalName}'`
        : `'${finalName}' saved`
    );
  };

  return (
    <div className="web-editor" role="dialog" aria-modal="true" aria-label={`Edit ${template.name}`}>
      <header className="web-editor-bar">
        <Pencil size={18} color="#2563eb" aria-hidden="true" />
        <label className="web-editor-name">
          <span>{isMacro ? "Macro name" : "Workflow name"}</span>
          <input type="text" value={name} onChange={(e) => setName(e.target.value)} className="web-input" />
        </label>

        {!isCopy && operators.length > 0 && (
          <label className="web-editor-operators" title={operators.join(", ")}>
            <input type="checkbox" checked={updateOperators} onChange={(e) => setUpdateOperators(e.target.checked)} />
            Also update {operators.length} operator{operators.length > 1 ? "s" : ""}
          </label>
        )}

        {hasIndicators && (
          <div className="web-editor-views" role="group" aria-label="View">
            <button type="button" aria-pressed={showIndicators} onClick={() => setView("indicators")}>
              Indicators
            </button>
            <button type="button" aria-pressed={!showIndicators} onClick={() => setView("steps")}>
              All steps
            </button>
          </div>
        )}

        <div className="web-editor-actions">
          <SymbioteButton variant="blue" onClick={save} disabled={isSaving || !isDirty}>
            <Save size={15} /> {isSaving ? "SAVING..." : isCopy ? "SAVE AS COPY" : "SAVE CHANGES"}
          </SymbioteButton>
          <SymbioteButton variant="outline" onClick={requestClose} disabled={isSaving}>
            <X size={15} /> CLOSE
          </SymbioteButton>
        </div>
      </header>

      {error && (
        <p className="web-editor-error" role="alert">
          {error}
        </p>
      )}

      <div className="web-editor-scroll">
        {showIndicators ? (
          <IndicatorBoard steps={steps} setSteps={setSteps} onUpdateStep={updateStep} onPick={pickFor} />
        ) : (
          <StepEditor steps={steps} templates={templates} onSniperMode={pickFor} {...editorProps} />
        )}
      </div>

      {pickOverlay}
    </div>
  );
}

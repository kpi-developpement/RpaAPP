import { useCallback, useState } from "react";
import { Step } from "../types";

/** Re-index steps, keeping object identity for steps whose index didn't change
 *  (lets the memoized StepEditor rows skip re-rendering). */
export const reindex = (steps: Step[]) =>
  steps.map((s, i) => (s.orderIndex === i ? s : { ...s, orderIndex: i }));

/** The list of steps being edited and every change StepEditor can ask for. Handlers never change identity. */
export function useStepList(initial: Step[] = []) {
  const [steps, setSteps] = useState<Step[]>(initial);

  const updateStep = useCallback((index: number, field: keyof Step, value: Step[keyof Step]) => {
    setSteps((prev) => prev.map((s, i) => (i === index ? { ...s, [field]: value } : s)));
  }, []);

  const moveStepToPosition = useCallback((fromIndex: number, targetPosition: number) => {
    setSteps((prev) => {
      const toIndex = targetPosition - 1;
      if (fromIndex === toIndex || toIndex < 0 || toIndex >= prev.length) return prev;
      const next = [...prev];
      const [moved] = next.splice(fromIndex, 1);
      next.splice(toIndex, 0, moved);
      return reindex(next);
    });
  }, []);

  const moveStep = useCallback(
    (index: number, direction: "up" | "down") => moveStepToPosition(index, direction === "up" ? index : index + 2),
    [moveStepToPosition]
  );

  const duplicateStep = useCallback((index: number) => {
    setSteps((prev) => reindex([...prev.slice(0, index + 1), { ...prev[index] }, ...prev.slice(index + 1)]));
  }, []);

  const addStep = useCallback((type: "CLICK" | "ACTION", atIndex?: number) => {
    const newStep: Step =
      type === "CLICK"
        ? { orderIndex: -1, type: "CLICK", delay: 2.0, xCoordinate: 0, yCoordinate: 0 }
        : { orderIndex: -1, type: "ACTION", actionName: "CTRL_A", delay: 2.0 };
    setSteps((prev) => {
      const at = atIndex ?? prev.length;
      return reindex([...prev.slice(0, at), newStep, ...prev.slice(at)]);
    });
  }, []);

  const removeStep = useCallback((index: number) => {
    setSteps((prev) => reindex(prev.filter((_, i) => i !== index)));
  }, []);

  const pasteToKeys = useCallback(() => {
    setSteps((prev) => prev.map((s) => (s.actionName === "TYPE_TEXT" ? { ...s, actionName: "TYPE_KEYS" } : s)));
  }, []);

  /** Spread into StepEditor. */
  const editorProps = {
    onUpdateStep: updateStep,
    onAddAction: addStep,
    onRemoveStep: removeStep,
    onDuplicateStep: duplicateStep,
    onMoveStepToPosition: moveStepToPosition,
    onMoveStep: moveStep,
    onPasteToKeys: pasteToKeys,
  };

  return { steps, setSteps, updateStep, editorProps };
}

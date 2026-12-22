import { Step } from "../types";
import { reindex } from "../hooks/useStepList";

/**
 * A pipeline often repeats the same run for several indicators: open a private window, paste
 * a link, set the output file, log in, click, download, upload. This reads those repeated
 * blocks out of the plain list of steps, so nothing changes in how workflows are stored or run.
 */
export interface Indicator {
  /** Steps [start, end) of the workflow. */
  start: number;
  end: number;
  linkIndex: number | null;
  motherIndex: number;
  clickIndexes: number[];
  macros: string[];
}

const isAction = (s: Step, name: string) => s.type === "ACTION" && s.actionName === name;
const isMacro = (s?: Step) => !!s && s.type === "ACTION" && !!s.actionName?.startsWith("CUSTOM_PROC_");

export function findIndicators(steps: Step[]): Indicator[] {
  const mothers = steps.flatMap((s, i) => (isAction(s, "SET_MOTHER_DESTINATION") ? [i] : []));
  const starts = mothers.map((mother, n) => {
    const floor = n === 0 ? 0 : mothers[n - 1] + 1;
    for (let i = mother; i >= floor; i--) if (isAction(steps[i], "CTRL_SHIFT_N")) return i;
    return mother;
  });

  return mothers.map((motherIndex, n) => {
    const start = starts[n];
    const end = starts[n + 1] ?? steps.length;
    const inside = Array.from({ length: end - start }, (_, i) => start + i);
    return {
      start,
      end,
      motherIndex,
      linkIndex:
        inside.find((i) => i < motherIndex && (isAction(steps[i], "TYPE_TEXT") || isAction(steps[i], "TYPE_KEYS"))) ?? null,
      clickIndexes: inside.filter((i) => steps[i].type === "CLICK"),
      macros: inside.filter((i) => isMacro(steps[i])).map((i) => steps[i].actionName!.replace("CUSTOM_PROC_", "")),
    };
  });
}

/**
 * Applies a change to the list of blocks. When every block but the last ends with the same
 * macro (the one that moves on to the next indicator), it stays that way after the change.
 */
function changeBlocks(steps: Step[], change: (blocks: Step[][]) => Step[][]): Step[] {
  const found = findIndicators(steps);
  if (found.length === 0) return steps;
  const before = steps.slice(0, found[0].start);
  const blocks = found.map((b) => steps.slice(b.start, b.end));

  const tails = blocks.map((b) => b[b.length - 1]);
  const link = tails[0];
  const isLinked =
    blocks.length > 1 &&
    isMacro(link) &&
    tails.slice(0, -1).every((t) => t.actionName === link.actionName) &&
    tails[tails.length - 1].actionName !== link.actionName;

  let next = change(blocks);
  if (isLinked) {
    next = next.map((block, i) => {
      const hasLink = block[block.length - 1].actionName === link.actionName;
      if (i < next.length - 1) return hasLink ? block : [...block, { ...link }];
      return hasLink ? block.slice(0, -1) : block;
    });
  }
  return reindex([...before, ...next.flat()]);
}

export const readMother = (step: Step): { folder: string; filename: string } => {
  const raw = step.parameter || "";
  try {
    if (raw.startsWith("{")) return { folder: "", filename: "", ...JSON.parse(raw) };
  } catch {
    /* not JSON: a plain folder */
  }
  return { folder: raw, filename: "" };
};

/** Copies an indicator below itself, ready to be changed. Its clicks lose their picture: it shows the old page. */
export const duplicateIndicator = (steps: Step[], n: number): Step[] =>
  changeBlocks(steps, (blocks) => {
    const copy = blocks[n].map((s) => {
      if (isAction(s, "SET_MOTHER_DESTINATION")) {
        const mother = readMother(s);
        const filename = `${mother.filename.replace(/\.csv$/i, "")}_copy.csv`;
        return { ...s, parameter: JSON.stringify({ ...mother, filename }) };
      }
      return s.type === "CLICK" ? { ...s, image: undefined } : { ...s };
    });
    return [...blocks.slice(0, n + 1), copy, ...blocks.slice(n + 1)];
  });

export const removeIndicator = (steps: Step[], n: number): Step[] =>
  changeBlocks(steps, (blocks) => blocks.filter((_, i) => i !== n));

export const moveIndicator = (steps: Step[], n: number, to: number): Step[] =>
  changeBlocks(steps, (blocks) => {
    if (to < 0 || to >= blocks.length) return blocks;
    const next = [...blocks];
    const [moved] = next.splice(n, 1);
    next.splice(to, 0, moved);
    return next;
  });

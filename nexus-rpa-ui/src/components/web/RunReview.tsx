"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import axios from "axios";
import { AlertTriangle, Camera, CheckCircle2, Circle, HelpCircle, Play, Plus, RotateCcw, Save, SkipForward, Trash2 } from "lucide-react";
import { BUILTIN_GROUPS, SingleStep } from "@/components/features/StepEditor";
import SymbioteButton from "@/components/ui/SymbioteButton";
import RobotScreenView from "@/components/web/RobotScreenView";
import { useScreenPick } from "@/hooks/useScreenPick";
import { webApi } from "@/services/webApi";
import { Review, ReviewStep, RobotScreen, Step, StepVerdict } from "@/types";

type Tone = "good" | "bad" | "check";

const VERDICTS: Record<StepVerdict, { tone: Tone; text: string }> = {
  FOUND: { tone: "good", text: "Right place: the robot saw the picture there." },
  MOVED: { tone: "good", text: "The target had moved, the robot followed it." },
  SAME: { tone: "good", text: "Same place and same look as earlier in this run." },
  LEARNED: { tone: "check", text: "First time here, picture taken. Check that the mark is on the right target." },
  CHANGED: { tone: "check", text: "Looks different from earlier in this run. Check the mark, it may be the wrong place." },
  NO_PICTURE: { tone: "check", text: "No picture to compare with. Check that the mark is on the right target." },
  NOT_SEEN: { tone: "bad", text: "The picture was not on the screen, X/Y was clicked anyway." },
  DISPLAYED: { tone: "good", text: "The target is on the screen." },
  NOT_DISPLAYED: { tone: "bad", text: "The target is not on the screen yet, or another window is in front." },
  FAILED: { tone: "bad", text: "This step failed." },
  CORRECTED: { tone: "good", text: "Corrected." },
  DONE: { tone: "check", text: "Done. The robot cannot tell if this one had the right effect." },
};

const ICONS = { good: CheckCircle2, bad: AlertTriangle, check: HelpCircle };
const SWITCH_SECONDS = 5; // time to bring the app to the front

const NEW_CLICK: Step = { orderIndex: 0, type: "CLICK", delay: 2 };
const NEW_ACTION: Step = { orderIndex: 0, type: "ACTION", actionName: "ENTER", delay: 2 };

/** The robot says why it refused a change; anything else is the connection. */
const reasonOf = (error: unknown) =>
  (axios.isAxiosError(error) && error.response?.data?.message) || "The robot did not answer. Check that it is still connected, then try again.";

const isPlaced = (step: Step) => step.type !== "CLICK" || (step.xCoordinate != null && step.yCoordinate != null);

function StepList({ review, selected, onSelect }: { review: Review; selected: number; onSelect: (position: number) => void }) {
  const list = useRef<HTMLOListElement>(null);
  // Bring the paused place into view inside the list, without scrolling the page
  useEffect(() => {
    const item = list.current?.querySelector<HTMLElement>('[aria-current="true"]');
    if (item && list.current) list.current.scrollTop = item.offsetTop - list.current.clientHeight / 2;
  }, [selected]);

  const label = (step: ReviewStep) =>
    step.position === review.next ? "Next" : step.position === review.next - 1 ? "Just done" : null;

  return (
    <ol className="run-review-list" ref={list} aria-label="Steps of this run">
      {review.steps?.map((step) => {
        const tone = step.verdict ? VERDICTS[step.verdict].tone : null;
        const Icon = tone ? ICONS[tone] : Circle;
        return (
          <li key={step.position}>
            <button type="button" aria-current={step.position === selected} onClick={() => onSelect(step.position)}>
              <Icon size={15} className={tone ? `is-${tone}` : "is-waiting"} aria-hidden="true" />
              <span>
                <strong>
                  #{step.position} {step.description}
                </strong>
                <small>
                  {step.templateName ? `${step.templateName}, step ${step.stepNumber}` : ""}
                </small>
              </span>
              {label(step) && <em>{label(step)}</em>}
            </button>
          </li>
        );
      })}
    </ol>
  );
}

/** Shown while a run is paused: every step, what the robot saw, and all the options to correct them. */
export default function RunReview({ onSaved }: { onSaved: () => void }) {
  const [review, setReview] = useState<Review | null>(null);
  const [message, setMessage] = useState("");
  const [isBusy, setIsBusy] = useState(false);

  const [selected, setSelected] = useState(0);
  /** Set while a new step is being prepared next to the selected one. */
  const [adding, setAdding] = useState<"before" | "after" | null>(null);
  const [draft, setDraft] = useState<Step | null>(null);
  const [isDirty, setIsDirty] = useState(false);
  const [pickedOn, setPickedOn] = useState<number | undefined>();

  /** 0 for the paused screen, else the step it belongs to. */
  const [source, setSource] = useState(0);
  const [screen, setScreen] = useState<{ source: number; picture: RobotScreen | null } | null>(null);
  const { startPick, pickOverlay } = useScreenPick();

  const open = useCallback(async (from: Review, position: number) => {
    const step = from.steps?.[position - 1];
    setSelected(position);
    setAdding(null);
    setPickedOn(undefined);
    setIsDirty(false);
    setSource(step?.hasScreen ? position : 0);
    setDraft(step ? await webApi.getReviewStep(position) : null);
  }, []);

  // The robot may still be finishing a step when the pause is asked
  const isReady = Boolean(review?.ready);
  useEffect(() => {
    if (isReady) return;
    let stopped = false;
    let timer: ReturnType<typeof setTimeout>;
    const load = async () => {
      try {
        const res = await webApi.getReview();
        if (stopped) return;
        if (res.ready && res.steps) {
          setReview(res);
          // What went wrong is the step just done, unless the next one could not run
          const failed = res.steps[res.next - 1]?.verdict === "FAILED";
          return await open(res, failed ? res.next : Math.max(1, res.next - 1));
        }
        if (res.ready) return setMessage("The robot on this PC is an older version: update nexus-robot.jar to check steps here.");
      } catch (error) {
        if (stopped) return;
        const status = axios.isAxiosError(error) ? error.response?.status : undefined;
        if (status === 404 || status === 405) return setMessage("The robot on this PC is an older version: update nexus-robot.jar to check steps here.");
        if (status === 401 || status === 403) return setMessage("Sign in again as admin to check the steps.");
      }
      timer = setTimeout(load, 700);
    };
    load();
    return () => {
      stopped = true;
      clearTimeout(timer);
    };
  }, [isReady, open]);

  useEffect(() => {
    if (!isReady) return;
    let stopped = false;
    webApi
      .getReviewScreen(source)
      .catch(() => null)
      .then((picture) => !stopped && setScreen({ source, picture }));
    return () => {
      stopped = true;
    };
  }, [isReady, source, review]);

  /** Runs one change at a time and tells the user what came out of it. */
  const attempt = async (change: () => Promise<string>): Promise<boolean> => {
    setIsBusy(true);
    try {
      setMessage(await change());
      return true;
    } catch (error) {
      setMessage(reasonOf(error));
      return false;
    } finally {
      setIsBusy(false);
    }
  };

  const reload = async (position: number) => {
    const res = await webApi.getReview();
    setReview(res);
    if (res.steps) await open(res, Math.max(1, Math.min(position, res.steps.length)));
  };

  const told = (what: string, saved: boolean) => {
    if (saved) onSaved();
    return saved ? `${what} and saved in the workflow.` : `${what} for this run only: the workflow was edited meanwhile, change it there too.`;
  };

  const save = () =>
    attempt(async () => {
      if (!draft) return "";
      const fix = { step: draft, pickedOn };
      if (!adding) {
        const saved = await webApi.fixStep(selected, fix);
        await reload(selected);
        return told(`Step #${selected} corrected`, saved);
      }
      const before = adding === "before";
      const saved = await webApi.insertStep(selected, before, fix);
      const position = before ? selected : selected + 1;
      await reload(position);
      return told(`Step #${position} added`, saved);
    });

  const remove = () => {
    if (!window.confirm(`Remove step #${selected} from this run and from its workflow?`)) return;
    attempt(async () => {
      const saved = await webApi.removeStep(selected);
      await reload(selected);
      return told(`Step #${selected} removed`, saved);
    });
  };

  const retake = () => {
    setMessage(`Bring the app to the front now: the screen is taken in ${SWITCH_SECONDS} seconds.`);
    attempt(async () => {
      await webApi.retakeScreen(SWITCH_SECONDS);
      setReview(await webApi.getReview());
      setSource(0);
      return "Screen taken. Click the right place on it.";
    });
  };

  const mayLeave = () => !isDirty || window.confirm("Leave this step without saving your changes?");

  const run = async (from: number) => {
    if (isDirty && !(await save())) return;
    attempt(async () => {
      await webApi.resumePlayback(from);
      return "";
    });
  };

  const change = useCallback((_: number, field: keyof Step, value: Step[keyof Step]) => {
    setDraft((prev) => prev && { ...prev, [field]: value });
    // X/Y typed by hand: the place no longer comes from the picture
    if (field === "xCoordinate" || field === "yCoordinate") setPickedOn(undefined);
    setIsDirty(true);
  }, []);

  const pickOnPicture = (x: number, y: number) => {
    setDraft((prev) => prev && { ...prev, xCoordinate: x, yCoordinate: y, image: undefined });
    setPickedOn(source);
    setIsDirty(true);
  };

  const pickOnPc = async () => {
    try {
      const place = await startPick(adding ? "the new step" : `step #${selected}`);
      if (!place) return;
      setDraft((prev) => prev && { ...prev, xCoordinate: place.x, yCoordinate: place.y, image: place.image });
      setPickedOn(undefined);
      setIsDirty(true);
      setMessage("Place taken. That was a real click on the robot PC: if it did this step's job, go on from the step after it.");
    } catch {
      setMessage("No click was received from the robot PC. Try again, or click the picture.");
    }
  };

  const startAdding = (where: "before" | "after") => {
    if (!mayLeave()) return;
    setAdding(where);
    setDraft(NEW_CLICK);
    setPickedOn(undefined);
    setIsDirty(false);
  };

  const step = review?.steps?.[selected - 1];
  const count = review?.steps?.length ?? 0;
  const next = review?.next ?? 1;
  const verdict = step?.verdict && !(step.type === "ACTION" && step.verdict === "NO_PICTURE") ? VERDICTS[step.verdict] : null;
  const VerdictIcon = verdict && ICONS[verdict.tone];
  const hasPlace = draft?.type === "CLICK" || draft?.actionName === "WAIT_FOR_IMAGE";
  const picture = screen?.source === source ? screen.picture : undefined;

  return (
    <div className="run-review" role="region" aria-label="Paused run">
      <header>
        <h3>{review?.learning ? "Learning paused: is it right so far?" : "Run paused"}</h3>
        <p>Tip: press F9 on the robot PC to pause without leaving the app.</p>
      </header>

      <p className="run-review-message" role="status">
        {message || (isReady ? "" : "The robot is finishing its current step...")}
      </p>

      {isReady && review && (
        <>
          <div className="run-review-body">
            <StepList review={review} selected={selected} onSelect={(p) => p !== selected && mayLeave() && open(review, p).catch((e) => setMessage(reasonOf(e)))} />

            {step && draft && (
              <section className="run-review-detail" aria-label={adding ? "New step" : `Step ${selected}`}>
                <h4>{adding ? `New step ${adding} #${selected}` : `#${selected} ${step.description}`}</h4>
                {step.templateName && (
                  <p className="run-review-origin">
                    {adding ? `Goes into ${step.templateName}` : `Step ${step.stepNumber} of ${step.templateName}`}
                    {step.templateName.startsWith("PROC_") && ": a change here counts everywhere this macro is used"}
                  </p>
                )}
                {!adding && verdict && VerdictIcon && (
                  <p className={`run-review-verdict is-${verdict.tone}`}>
                    <VerdictIcon size={16} aria-hidden="true" /> {verdict.text}
                  </p>
                )}

                {adding && (
                  <fieldset className="run-review-choice">
                    <legend>What does it do?</legend>
                    {[NEW_CLICK, NEW_ACTION].map((kind) => (
                      <label key={kind.type}>
                        <input
                          type="radio"
                          name="new-step"
                          checked={draft.type === kind.type}
                          onChange={() => {
                            setDraft(kind);
                            setPickedOn(undefined);
                          }}
                        />
                        {kind.type === "CLICK" ? "Click somewhere" : "Keyboard or other action"}
                      </label>
                    ))}
                  </fieldset>
                )}

                <SingleStep step={draft} index={selected - 1} optionGroups={BUILTIN_GROUPS} onUpdateStep={change} onSniperMode={pickOnPc} />

                <div className="run-review-tools">
                  <SymbioteButton variant="blue" onClick={save} disabled={isBusy || !isPlaced(draft) || (!isDirty && !adding)}>
                    <Save size={14} /> {adding ? "ADD STEP" : "SAVE STEP"}
                  </SymbioteButton>
                  {adding ? (
                    <button type="button" className="step-tool-btn" onClick={() => open(review, selected).catch((e) => setMessage(reasonOf(e)))}>
                      Cancel
                    </button>
                  ) : (
                    <>
                      <button type="button" className="step-tool-btn" onClick={() => startAdding("before")}>
                        <Plus size={13} /> Add a step before
                      </button>
                      <button type="button" className="step-tool-btn" onClick={() => startAdding("after")}>
                        <Plus size={13} /> Add a step after
                      </button>
                      <button type="button" className="step-tool-btn delete" onClick={remove} disabled={isBusy}>
                        <Trash2 size={13} /> Remove
                      </button>
                    </>
                  )}
                </div>

                <div className="run-review-tools">
                  <strong>{hasPlace ? "Click the right place on the picture" : "What the robot PC showed"}</strong>
                  {step.hasScreen && (
                    <select aria-label="Which screen" value={source} onChange={(e) => setSource(Number(e.target.value))}>
                      <option value={selected}>When step #{selected} clicked</option>
                      <option value={0}>When paused</option>
                    </select>
                  )}
                  <button type="button" className="step-tool-btn" onClick={retake} disabled={isBusy}>
                    <Camera size={13} /> Take the screen again
                  </button>
                </div>
                {picture ? (
                  <RobotScreenView screen={picture} x={draft.xCoordinate} y={draft.yCoordinate} onPick={hasPlace ? pickOnPicture : undefined} />
                ) : (
                  <p className="run-review-origin">{picture === null ? "No picture of this moment. Take the screen again." : "Loading the screen..."}</p>
                )}
                {hasPlace && picture && (
                  <p className="run-review-origin">
                    Target not on the picture? Open the right page in the app, then take the screen again.
                  </p>
                )}
              </section>
            )}
          </div>

          <footer>
            <SymbioteButton variant="blue" onClick={() => run(next)} disabled={isBusy || adding !== null}>
              <Play size={14} fill="currentColor" /> {next <= count ? `CONTINUE FROM #${next}` : "FINISH"}
            </SymbioteButton>
            {selected !== next && (
              <SymbioteButton variant="outline" onClick={() => run(selected)} disabled={isBusy || adding !== null}>
                <RotateCcw size={14} /> RUN FROM #{selected}
              </SymbioteButton>
            )}
            {next <= count && (
              <SymbioteButton variant="outline" onClick={() => run(next + 1)} disabled={isBusy || adding !== null}>
                <SkipForward size={14} /> SKIP #{next}
              </SymbioteButton>
            )}
            <span>{adding ? "Add or cancel the new step first." : "You get 5 seconds to bring the app back to the front."}</span>
          </footer>
        </>
      )}
      {pickOverlay}
    </div>
  );
}

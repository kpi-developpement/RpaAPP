"use client";

import { useCallback, useEffect, useState } from "react";
import axios from "axios";
import { AlertTriangle, CheckCircle2, HelpCircle, Play, RotateCcw, SkipForward, Target } from "lucide-react";
import SymbioteButton from "@/components/ui/SymbioteButton";
import { useScreenPick } from "@/hooks/useScreenPick";
import { webApi } from "@/services/webApi";
import { Review, ReviewStep, StepFix, StepVerdict } from "@/types";

type Tone = "good" | "bad" | "check";

const VERDICTS: Record<StepVerdict, { tone: Tone; text: string }> = {
  FOUND: { tone: "good", text: "Right place: the robot saw the picture there." },
  MOVED: { tone: "good", text: "The target had moved, the robot followed it." },
  SAME: { tone: "good", text: "Same place and same look as earlier in this run." },
  LEARNED: { tone: "check", text: "First time here, picture taken. Check that the red mark is on the right target." },
  CHANGED: { tone: "check", text: "Looks different from earlier in this run. Check the red mark, it may be the wrong place." },
  NO_PICTURE: { tone: "check", text: "No picture to compare with. Check that the red mark is on the right target." },
  NOT_SEEN: { tone: "bad", text: "The picture was not on the screen, X/Y was clicked anyway." },
  DISPLAYED: { tone: "good", text: "The target is on the screen." },
  NOT_DISPLAYED: { tone: "bad", text: "The target is not on the screen yet, or another window is in front." },
  FAILED: { tone: "bad", text: "This step failed." },
  CORRECTED: { tone: "good", text: "Corrected." },
  DONE: { tone: "check", text: "Done. The robot cannot tell if this one had the right effect." },
};

const ICONS = { good: CheckCircle2, bad: AlertTriangle, check: HelpCircle };
const isTyping = (s: ReviewStep) => s.actionName === "TYPE_TEXT" || s.actionName === "TYPE_KEYS";

interface StepCardProps {
  title: string;
  step: ReviewStep;
  onPick: () => void;
  onFix: (fix: StepFix) => void;
}

function StepCard({ title, step, onPick, onFix }: StepCardProps) {
  const [x, setX] = useState(String(step.xCoordinate ?? ""));
  const [y, setY] = useState(String(step.yCoordinate ?? ""));
  const [text, setText] = useState("");

  const isClick = step.type === "CLICK";
  const verdict = step.type === "ACTION" && step.verdict === "NO_PICTURE" ? null : VERDICTS[step.verdict];
  const Icon = verdict && ICONS[verdict.tone];
  const [dx, dy, picture] = step.view?.split(",") ?? [];
  const moved = Number(x) !== step.xCoordinate || Number(y) !== step.yCoordinate;

  return (
    <section className="run-review-step" aria-label={title}>
      <h4>
        {title} <span>#{step.position}</span>
      </h4>
      <strong>{step.description}</strong>
      {step.templateName && (
        <p className="run-review-origin">
          Step {step.stepNumber} of {step.templateName}
        </p>
      )}

      {picture && (
        <div className="run-review-view">
          {/* eslint-disable-next-line @next/next/no-img-element -- an inline picture, nothing to optimise */}
          <img src={`data:image/${picture.startsWith("iVBOR") ? "png" : "jpeg"};base64,${picture}`} alt="The screen around the click" />
          <span style={{ left: `${dx}px`, top: `${dy}px` }} aria-hidden="true" />
        </div>
      )}

      {verdict && Icon && (
        <p className={`run-review-verdict is-${verdict.tone}`}>
          <Icon size={16} aria-hidden="true" /> {verdict.text}
        </p>
      )}

      {isClick && (
        <form
          className="run-review-fix"
          onSubmit={(e) => {
            e.preventDefault();
            onFix({ xCoordinate: Number(x), yCoordinate: Number(y) });
          }}
        >
          <button type="button" className="step-sniper-btn" onClick={onPick}>
            <Target size={14} className="sniper-icon" /> <span>Pick the right place</span>
          </button>
          <label className="step-coord-pill">
            <span>X</span>
            <input type="number" required value={x} onChange={(e) => setX(e.target.value)} />
          </label>
          <label className="step-coord-pill">
            <span>Y</span>
            <input type="number" required value={y} onChange={(e) => setY(e.target.value)} />
          </label>
          {moved && <button className="step-tool-btn">Save X/Y</button>}
        </form>
      )}

      {isTyping(step) && (
        <form
          className="run-review-fix"
          onSubmit={(e) => {
            e.preventDefault();
            onFix({ parameter: text });
          }}
        >
          <label className="run-review-text">
            New text
            <input type="text" className="web-input" value={text} onChange={(e) => setText(e.target.value)} />
          </label>
          {text && <button className="step-tool-btn">Save text</button>}
        </form>
      )}
    </section>
  );
}

/** Shown while a run is paused: which steps, whether they look right, and a way to correct them. */
export default function RunReview({ onSaved }: { onSaved: () => void }) {
  const [review, setReview] = useState<Review | null>(null);
  const [message, setMessage] = useState("");
  const [version, setVersion] = useState(0); // a corrected step starts again from its new values
  /** The step the user picked: their click was a real one, so it is already done on the screen. */
  const [doneByHand, setDoneByHand] = useState<number | null>(null);
  const { startPick, pickOverlay } = useScreenPick();

  // The robot may still be finishing a step when the pause is asked
  useEffect(() => {
    if (review?.ready) return;
    let stopped = false;
    let timer: ReturnType<typeof setTimeout>;
    const load = async () => {
      try {
        const res = await webApi.getReview();
        if (stopped) return;
        setReview(res);
        if (res.ready) return;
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
  }, [review?.ready]);

  const fix = useCallback(
    async (step: ReviewStep, change: StepFix): Promise<boolean> => {
      try {
        const saved = await webApi.fixStep(step.position, change);
        setMessage(saved ? `Step #${step.position} corrected and saved.` : `Step #${step.position} corrected for this run only: the workflow was edited meanwhile, correct it there too.`);
        setReview(await webApi.getReview());
        setVersion((v) => v + 1);
        if (saved) onSaved();
        return true;
      } catch {
        setMessage(`Step #${step.position} was not corrected. Check that the run is still paused, then try again.`);
        return false;
      }
    },
    [onSaved]
  );

  const pick = async (step: ReviewStep) => {
    try {
      const place = await startPick(`step #${step.position}`);
      if (!place) return;
      const ok = await fix(step, { xCoordinate: place.x, yCoordinate: place.y, image: place.image });
      if (ok) setDoneByHand(step.position);
    } catch {
      setMessage("No click was received from the robot PC. Try again, or type X and Y.");
    }
  };

  const resume = async (from: number) => {
    try {
      await webApi.resumePlayback(from);
    } catch {
      setMessage("The robot did not go on. Check that it is still connected, then try again.");
    }
  };

  const { done, next } = review ?? {};
  const here = next?.position ?? (done ? done.position + 1 : 1);
  const goOn = doneByHand === here ? here + 1 : here;

  return (
    <div className="run-review" role="region" aria-label="Paused run">
      <header>
        <h3>{review?.learning ? "Learning paused: is it right so far?" : "Run paused"}</h3>
        <p>Tip: press F9 on the robot PC to pause without leaving the app.</p>
      </header>

      {message && (
        <p className="run-review-message" role="status">
          {message}
        </p>
      )}

      {!review?.ready ? (
        !message && <p className="run-review-message">The robot is finishing its current step...</p>
      ) : (
        <>
          <div className="run-review-steps">
            {done && (
              <StepCard key={`d${done.position}-${version}`} title="Just done" step={done} onPick={() => pick(done)} onFix={(c) => fix(done, c)} />
            )}
            {next ? (
              <StepCard key={`n${next.position}-${version}`} title="Next" step={next} onPick={() => pick(next)} onFix={(c) => fix(next, c)} />
            ) : (
              <section className="run-review-step">
                <h4>Next</h4>
                <strong>Nothing left: the run ends here.</strong>
              </section>
            )}
          </div>
          <footer>
            <SymbioteButton variant="blue" onClick={() => resume(goOn)}>
              <Play size={14} fill="currentColor" /> {next ? `CONTINUE FROM #${goOn}` : "FINISH"}
            </SymbioteButton>
            {done && (
              <SymbioteButton variant="outline" onClick={() => resume(done.position)}>
                <RotateCcw size={14} /> REDO #{done.position}
              </SymbioteButton>
            )}
            {next && doneByHand !== here && (
              <SymbioteButton variant="outline" onClick={() => resume(next.position + 1)}>
                <SkipForward size={14} /> SKIP #{next.position}
              </SymbioteButton>
            )}
            <span>
              {doneByHand ? `Your click already did #${doneByHand}: continue, no need to redo it. ` : ""}
              You get 5 seconds to bring the app back to the front.
            </span>
          </footer>
        </>
      )}
      {pickOverlay}
    </div>
  );
}

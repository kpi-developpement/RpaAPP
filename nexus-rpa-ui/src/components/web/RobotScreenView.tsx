"use client";

import { MouseEvent, useState } from "react";
import { RobotScreen } from "@/types";

interface RobotScreenViewProps {
  screen: RobotScreen;
  /** Where the step clicks now. */
  x?: number | null;
  y?: number | null;
  /** Absent for a step that has no place on the screen. */
  onPick?: (x: number, y: number) => void;
}

/** The whole screen of the robot PC: click it to choose where the step clicks. */
export default function RobotScreenView({ screen, x, y, onPick }: RobotScreenViewProps) {
  const [fullSize, setFullSize] = useState(false);

  const pick = (e: MouseEvent<HTMLImageElement>) => {
    const box = e.currentTarget.getBoundingClientRect();
    const inside = (at: number, size: number) => Math.max(0, Math.min(size - 1, Math.floor(at)));
    onPick?.(
      screen.left + inside(((e.clientX - box.left) / box.width) * screen.width, screen.width),
      screen.top + inside(((e.clientY - box.top) / box.height) * screen.height, screen.height)
    );
  };
  const at = (px: number, py: number) => ({
    left: `${((px - screen.left + 0.5) / screen.width) * 100}%`,
    top: `${((py - screen.top + 0.5) / screen.height) * 100}%`,
  });
  const { clickedX, clickedY } = screen;
  const wasElsewhere = clickedX !== null && clickedY !== null && (clickedX !== x || clickedY !== y);

  return (
    <>
      <div className="robot-screen">
        <div style={{ width: fullSize ? screen.width : "100%" }}>
          {/* eslint-disable-next-line @next/next/no-img-element -- an inline picture, nothing to optimise */}
          <img
            src={`data:image/png;base64,${screen.image}`}
            alt="Screen of the robot PC"
            className={onPick ? "is-pickable" : undefined}
            onClick={onPick && pick}
            draggable={false}
          />
          {wasElsewhere && <span className="is-past" style={at(clickedX, clickedY)} aria-hidden="true" />}
          {onPick && x != null && y != null && <span style={at(x, y)} aria-hidden="true" />}
        </div>
      </div>
      <p className="robot-screen-legend">
        {onPick && (
          <span>
            <i /> where this step clicks
          </span>
        )}
        {wasElsewhere && (
          <span>
            <i className="is-past" /> where the robot clicked
          </span>
        )}
        <label>
          <input type="checkbox" checked={fullSize} onChange={(e) => setFullSize(e.target.checked)} /> Full size
        </label>
      </p>
    </>
  );
}

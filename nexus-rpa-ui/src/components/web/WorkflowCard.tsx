"use client";

import { memo } from "react";
import { CheckCircle2, Clock, Cpu, Eye, Layers, Pencil, Play, Send, Timer } from "lucide-react";
import HoloCard3D from "@/components/ui/HoloCard3D";
import SymbioteButton from "@/components/ui/SymbioteButton";
import { Template } from "@/types";

const MONO = "'JetBrains Mono', monospace";

interface CardBodyProps {
  template: Template;
  isMacro: boolean;
  isAdmin: boolean;
  /** Comma-separated, so that memo can compare it by value. */
  assignedTo: string;
  durationLabel: string;
  onDispatch: (template: Template) => void;
  onEdit: (template: Template) => void;
}

/** Everything above the launch button: never re-renders while a run is counting down. */
const CardBody = memo(function CardBody({ template, isMacro, isAdmin, assignedTo, durationLabel, onDispatch, onEdit }: CardBodyProps) {
  const steps = template.steps || [];
  const users = assignedTo ? assignedTo.split(",") : [];

  return (
    <div>
      <div className="web-card-header">
        <div style={{ display: "flex", alignItems: "center", gap: "12px" }}>
          <div className={`web-card-icon ${isMacro ? "macro" : "seq"}`}>
            {isMacro ? <Layers size={20} /> : <Cpu size={20} />}
          </div>
          <div>
            <span style={{ fontSize: "0.65rem", fontWeight: 800, fontFamily: MONO, color: isMacro ? "#0284c7" : "#2563eb", letterSpacing: "0.6px" }}>
              {isMacro ? "SUB-ROUTINE MACRO" : "PRIMARY WORKFLOW"}
            </span>
            <div style={{ fontSize: "0.68rem", color: "#64748b", fontFamily: MONO }}>TEMPLATE ID: #{template.id || "SYS"}</div>
          </div>
        </div>

        {isAdmin && (
          <div style={{ display: "flex", gap: "6px" }}>
            <SymbioteButton variant="outline" onClick={() => onEdit(template)} aria-label={`Edit ${template.name}`}>
              <Pencil size={12} /> EDIT
            </SymbioteButton>
            <SymbioteButton variant="outline" onClick={() => onDispatch(template)} title="Dispatch to operators" aria-label={`Dispatch ${template.name}`}>
              <Send size={12} />
            </SymbioteButton>
          </div>
        )}
      </div>

      <h3 className="web-card-title" title={template.name}>
        {template.name}
      </h3>

      <div className="web-card-meta">
        <span className="web-meta-pill">
          <CheckCircle2 size={13} color="#2563eb" /> {steps.length} Steps
        </span>
        <span className="web-meta-pill">
          <Clock size={13} color="#0284c7" /> ~{durationLabel}
        </span>
      </div>

      <div className="web-step-preview-box">
        <div style={{ fontSize: "0.62rem", fontWeight: 800, color: "#2563eb", fontFamily: MONO, marginBottom: "3px" }}>
          {"// EXECUTION TRACE"}
        </div>
        {steps.slice(0, 3).map((st, i) => (
          <div key={i} className="web-step-preview-row">
            <span>
              [{String(i + 1).padStart(2, "0")}]{" "}
              {st.type === "CLICK" ? `${st.actionName || "CLICK"}(${st.xCoordinate}, ${st.yCoordinate})` : st.actionName}
            </span>
            <span style={{ color: "#2563eb", fontWeight: 800 }}>{st.delay}s</span>
          </div>
        ))}
        {steps.length > 3 && (
          <div style={{ fontSize: "0.65rem", color: "#64748b", fontFamily: MONO, marginTop: "2px" }}>
            + {steps.length - 3} additional action frames...
          </div>
        )}
      </div>

      {isAdmin && (
        <div className="web-assigned-users">
          <span style={{ fontSize: "0.66rem", color: "#2563eb", fontWeight: 800, fontFamily: MONO }}>AUTHORIZED OPERATORS:</span>
          <div style={{ display: "flex", flexWrap: "wrap", gap: "4px", justifyContent: "flex-end" }}>
            {users.length === 0 ? (
              <span style={{ fontSize: "0.68rem", color: "#64748b", fontFamily: MONO }}>Administrator Exclusive</span>
            ) : (
              users.map((u) => (
                <span key={u} className="web-user-chip">
                  {u}
                </span>
              ))
            )}
          </div>
        </div>
      )}
    </div>
  );
});

interface WorkflowCardProps extends CardBodyProps {
  robotOnline: boolean;
  /** Set while the robot is busy: time before this launch would start. */
  waitLabel: string | null;
  onLaunch: (name: string) => void;
  onLearn: (name: string) => void;
}

function WorkflowCard({ robotOnline, waitLabel, onLaunch, onLearn, ...body }: WorkflowCardProps) {
  const { template, isMacro } = body;
  return (
    <HoloCard3D isMacro={isMacro} glowColor={isMacro ? "rgba(14, 165, 233, 0.4)" : "rgba(37, 99, 235, 0.45)"}>
      <CardBody {...body} />
      <div style={{ display: "flex", gap: "8px" }}>
      <SymbioteButton
        variant={isMacro ? "emerald" : "blue"}
        onClick={() => onLaunch(template.name)}
        disabled={!robotOnline}
        style={{ flex: 1 }}
      >
        {!robotOnline ? (
          <>ROBOT DISCONNECTED</>
        ) : waitLabel !== null ? (
          <>
            <Timer size={15} /> ENQUEUE (STARTS IN ~{waitLabel})
          </>
        ) : (
          <>
            <Play size={15} fill="currentColor" /> LAUNCH ON DESKTOP
          </>
        )}
      </SymbioteButton>
      {body.isAdmin && robotOnline && (
        <SymbioteButton
          variant="outline"
          onClick={() => onLearn(template.name)}
          title="Run once and remember what the screen shows at every click"
          aria-label={`Learn ${template.name}`}
        >
          <Eye size={14} /> LEARN
        </SymbioteButton>
      )}
      </div>
    </HoloCard3D>
  );
}

export default memo(WorkflowCard);

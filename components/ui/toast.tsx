"use client";

import * as React from "react";
import { CheckCircle2, Info, TriangleAlert, X } from "lucide-react";
import { cn } from "@/lib/utils";

type ToastTone = "info" | "success" | "warning" | "error";
type ToastProps = React.ComponentProps<"div"> & { title: string; description?: string; tone?: ToastTone; onDismiss?: () => void };
const tones = { info: "border-primary/30", success: "border-success/30", warning: "border-warning/40", error: "border-destructive/30" };
const icons = { info: Info, success: CheckCircle2, warning: TriangleAlert, error: TriangleAlert };
function Toast({ title, description, tone = "info", onDismiss, className, ...props }: ToastProps) { const Icon = icons[tone]; return <div role={tone === "error" ? "alert" : "status"} className={cn("flex w-full max-w-sm gap-3 rounded-xl border bg-card p-4 text-sm shadow-lg", tones[tone], className)} {...props}><Icon className="mt-0.5 h-5 w-5 shrink-0 text-primary" aria-hidden="true"/><div className="min-w-0 flex-1"><p className="font-semibold">{title}</p>{description && <p className="mt-1 text-muted-foreground">{description}</p>}</div>{onDismiss && <button type="button" aria-label="알림 닫기" onClick={onDismiss} className="rounded-md p-1 text-muted-foreground hover:bg-muted"><X className="h-4 w-4"/></button>}</div>; }
export { Toast, type ToastTone };

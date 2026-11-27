import * as React from "react";
import { Inbox } from "lucide-react";
import { cn } from "@/lib/utils";

function EmptyState({ title, description, action, icon, className }: { title: string; description?: string; action?: React.ReactNode; icon?: React.ReactNode; className?: string }) { return <div className={cn("flex flex-col items-center rounded-2xl border border-dashed bg-card px-6 py-12 text-center", className)}>{icon ?? <Inbox className="h-9 w-9 text-primary" aria-hidden="true"/>}<h3 className="mt-4 font-bold">{title}</h3>{description && <p className="mt-2 max-w-md text-sm text-muted-foreground">{description}</p>}{action && <div className="mt-5">{action}</div>}</div>; }
export { EmptyState };

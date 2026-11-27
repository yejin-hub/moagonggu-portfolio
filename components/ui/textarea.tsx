import * as React from "react";
import { cn } from "@/lib/utils";

const Textarea = React.forwardRef<HTMLTextAreaElement, React.ComponentProps<"textarea">>(
  ({ className, ...props }, ref) => <textarea ref={ref} className={cn("min-h-28 w-full resize-y rounded-lg border border-input bg-card px-3.5 py-3 text-base text-foreground transition-colors placeholder:text-muted-foreground hover:border-primary/50 focus-visible:border-primary focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring/25 disabled:bg-muted disabled:opacity-70 md:text-sm", className)} {...props} />,
);
Textarea.displayName = "Textarea";
export { Textarea };

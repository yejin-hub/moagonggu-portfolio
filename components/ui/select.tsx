import * as React from "react";
import { cn } from "@/lib/utils";

const Select = React.forwardRef<HTMLSelectElement, React.ComponentProps<"select">>(
  ({ className, children, ...props }, ref) => (
    <select ref={ref} className={cn("h-11 w-full rounded-lg border border-input bg-card px-3.5 text-base text-foreground transition-colors hover:border-primary/50 focus-visible:border-primary focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring/25 disabled:bg-muted disabled:opacity-70 md:text-sm", className)} {...props}>{children}</select>
  ),
);
Select.displayName = "Select";
export { Select };

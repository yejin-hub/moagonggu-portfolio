import Link from "next/link";
import { ChevronRight } from "lucide-react";
import { cn } from "@/lib/utils";

type BreadcrumbItem = { label: string; href?: string };
function Breadcrumb({ items, className }: { items: BreadcrumbItem[]; className?: string }) { return <nav aria-label="현재 위치" className={cn("text-sm text-muted-foreground", className)}><ol className="flex flex-wrap items-center gap-1">{items.map((item, index) => <li key={`${item.label}-${index}`} className="flex items-center gap-1">{index > 0 && <ChevronRight className="h-4 w-4" aria-hidden="true"/>}{item.href && index < items.length - 1 ? <Link className="rounded hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring" href={item.href}>{item.label}</Link> : <span aria-current={index === items.length - 1 ? "page" : undefined} className={index === items.length - 1 ? "font-semibold text-foreground" : undefined}>{item.label}</span>}</li>)}</ol></nav>; }
export { Breadcrumb, type BreadcrumbItem };

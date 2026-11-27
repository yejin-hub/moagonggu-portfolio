import { Search } from "lucide-react";
import Link from "next/link";
import { MemberAuth } from "@/components/MemberAuth";

export default function SiteHeader({ active }: { active: "browse" | "mypage" }) {
  return (
    <header className="sticky top-0 z-20 border-b border-border bg-white/90 backdrop-blur-xl">
      <div className="site-header mx-auto flex min-h-20 max-w-[1280px] flex-wrap items-center gap-3 px-4 py-4 sm:gap-5 sm:px-6 lg:px-8">
        <Link href="/" className="shrink-0 text-2xl font-extrabold tracking-[-0.06em] text-foreground" aria-label="모아공구 홈">
          모아<span className="text-primary">공구</span>
        </Link>
        <nav aria-label="주요 메뉴" className="flex min-w-0 items-center gap-1 overflow-x-auto">
          <Link
            href="/#group-buys"
            aria-current={active === "browse" ? "page" : undefined}
            className={`shrink-0 px-2.5 py-2 text-xs font-medium transition-colors ${
              active === "browse" ? "text-brand-strong" : "text-muted-foreground hover:text-foreground"
            }`}
          >
            공구 찾기
          </Link>
        </nav>
        <form action="/" className="header-search flex min-w-0 flex-1 items-center gap-2 rounded-full border border-transparent bg-muted px-4 py-2.5 transition focus-within:border-primary/30 focus-within:bg-white" role="search">
          <Search size={16} aria-hidden="true" />
          <input type="search" name="q" aria-label="공구 검색" placeholder="어떤 공구를 찾으세요?" className="min-w-0 w-full bg-transparent text-sm outline-none" />
          <button type="submit" className="sr-only">검색</button>
        </form>
        <MemberAuth />
      </div>
    </header>
  );
}

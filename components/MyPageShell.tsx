"use client";

import { useEffect, useRef, useState } from "react";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { Menu, X } from "lucide-react";
import SiteHeader from "@/components/SiteHeader";

const menu = [
  ["/mypage", "대시보드"],
  ["/mypage/orders", "내 주문"],
  ["/mypage/hosted", "개설 공구"],
  ["/mypage/interests", "관심 활동"],
  ["/mypage/account", "계정 정보"],
] as const;

export function MyPageShell({ title, description, children }: {
  title: string; description?: string; children: React.ReactNode;
}) {
  const pathname = usePathname();
  const [menuOpen, setMenuOpen] = useState(false);
  const triggerRef = useRef<HTMLButtonElement>(null);
  const closeRef = useRef<HTMLButtonElement>(null);
  const drawerRef = useRef<HTMLElement>(null);

  function closeMenu() {
    setMenuOpen(false);
    triggerRef.current?.focus();
  }

  useEffect(() => {
    if (!menuOpen) return;
    closeRef.current?.focus();
    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = "hidden";

    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape") {
        event.preventDefault();
        closeMenu();
        return;
      }
      if (event.key !== "Tab" || !drawerRef.current) return;

      const focusable = Array.from(drawerRef.current.querySelectorAll<HTMLElement>(
        'a[href], button:not([disabled]), [tabindex]:not([tabindex="-1"])',
      )).filter(element => element.offsetParent !== null);
      if (focusable.length === 0) {
        event.preventDefault();
        drawerRef.current.focus();
      } else if (event.shiftKey && document.activeElement === focusable[0]) {
        event.preventDefault();
        focusable[focusable.length - 1].focus();
      } else if (!event.shiftKey && document.activeElement === focusable[focusable.length - 1]) {
        event.preventDefault();
        focusable[0].focus();
      }
    }

    document.addEventListener("keydown", handleKeyDown);
    return () => {
      document.removeEventListener("keydown", handleKeyDown);
      document.body.style.overflow = previousOverflow;
    };
  }, [menuOpen]);

  return <main className="min-h-screen bg-background text-foreground"><SiteHeader active="mypage" /><div className="mx-auto max-w-7xl px-4 py-8 sm:px-6 lg:px-8">
    <Link href="/mypage" className="text-xs font-medium text-muted-foreground hover:text-foreground">← 마이페이지 대시보드</Link>
    <header className="mt-5 rounded-3xl border border-primary/20 bg-gradient-to-r from-white to-secondary/60 px-6 py-7 shadow-sm sm:px-8"><p className="text-xs font-bold tracking-widest text-brand-strong">MY MOAGONGGU</p><h1 className="mt-2 text-3xl font-bold tracking-tight">{title}</h1>{description && <p className="mt-3 max-w-2xl text-sm leading-6 text-muted-foreground">{description}</p>}</header>
    <div className="my-6">
      <button ref={triggerRef} type="button" aria-expanded={menuOpen} aria-controls="mypage-drawer"
        onClick={() => setMenuOpen(true)}
        className="inline-flex min-h-12 items-center gap-2 rounded-xl border border-primary/25 bg-white/80 px-4 text-sm font-semibold shadow-sm transition-colors hover:border-primary/50 hover:bg-secondary/60 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring motion-reduce:transition-none">
        <Menu aria-hidden="true" size={18} /> 마이페이지 메뉴
      </button>
    </div>
    <div className={`fixed inset-0 z-50 ${menuOpen ? "" : "pointer-events-none"}`} aria-hidden={!menuOpen}>
      <button type="button" tabIndex={-1} disabled={!menuOpen} aria-label="메뉴 바깥을 눌러 닫기"
        onClick={closeMenu}
        style={{ opacity: menuOpen ? 1 : 0 }}
        className="absolute inset-0 h-full w-full bg-slate-950/25 transition-opacity duration-300 motion-reduce:transition-none" />
      <aside id="mypage-drawer" ref={drawerRef} tabIndex={-1} inert={!menuOpen}
        {...(menuOpen ? { role: "dialog" as const, "aria-modal": true } : {})}
        aria-label="마이페이지 메뉴"
        className={`absolute inset-y-0 left-0 flex w-[min(21rem,calc(100vw-2.5rem))] flex-col border-r border-primary/20 bg-white/95 shadow-xl backdrop-blur-sm transition-transform duration-300 ease-out motion-reduce:transition-none ${menuOpen ? "translate-x-0" : "-translate-x-full"}`}>
        <div className="flex items-center justify-between border-b border-primary/15 bg-gradient-to-r from-white to-secondary/50 px-5 py-5">
          <div><p className="text-xs font-bold tracking-widest text-brand-strong">MY MOAGONGGU</p><h2 className="mt-1 text-lg font-bold">마이페이지 메뉴</h2></div>
          <button ref={closeRef} type="button" onClick={closeMenu} aria-label="메뉴 닫기"
            className="inline-flex min-h-11 min-w-11 items-center justify-center rounded-xl text-muted-foreground transition-colors hover:bg-secondary/70 hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring motion-reduce:transition-none">
            <X aria-hidden="true" size={20} />
          </button>
        </div>
        <nav aria-label="마이페이지 메뉴 항목" className="flex-1 space-y-2 overflow-y-auto p-4">
          {menu.map(([href, label]) => {
            const active = pathname === href || (href !== "/mypage" && pathname.startsWith(`${href}/`));
            return <Link key={href} href={href} aria-current={active ? "page" : undefined}
              onClick={closeMenu}
              className={`flex min-h-12 items-center rounded-xl border px-4 py-3 text-sm font-semibold transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring motion-reduce:transition-none ${active ? "border-primary/35 bg-secondary/70 text-brand-strong shadow-sm" : "border-transparent text-foreground hover:border-primary/20 hover:bg-secondary/40"}`}>
              {label}
            </Link>;
          })}
        </nav>
      </aside>
    </div>
    <div className="mypage-content">{children}</div>
  </div></main>;
}

"use client";

import { Bell } from "lucide-react";
import { useEffect, useState } from "react";
import { backendMutation, backendUrl } from "@/lib/backend-auth";
import { formatDate } from "@/lib/group-buy-api";

type NotificationType = "DEADLINE" | "PAYMENT" | "SHIPPING" | "ANNOUNCEMENT" | "INQUIRY" | "REVIEW" | "GENERAL";
type Notification = { id: string; type?: NotificationType; title: string; content: string; targetPath: string; createdAt: string; readAt: string | null };
type Inbox = { notifications: Notification[]; unreadCount: number };

export function NotificationBell() {
  const [inbox, setInbox] = useState<Inbox | null>(null); const [error, setError] = useState(""); const [busy, setBusy] = useState(false);

  function loadNotifications(signal?: AbortSignal) {
    setError("");
    return fetch(`${backendUrl}/api/me/notifications`, { credentials: "include", cache: "no-store", signal })
      .then(async response => {
        if (response.status === 401) return { notifications: [], unreadCount: 0 } satisfies Inbox;
        if (!response.ok) throw new Error("알림을 불러오지 못했습니다.");
        return response.json() as Promise<Inbox>;
      })
      .then(value => { if (!signal?.aborted) setInbox(value); })
      .catch(failure => { if (!signal?.aborted) setError(failure instanceof Error ? failure.message : "알림을 불러오지 못했습니다."); });
  }

  useEffect(() => {
    const controller = new AbortController();
    void loadNotifications(controller.signal);
    return () => controller.abort();
  }, []);

  async function openNotification(notification: Notification) {
    if (busy) return; setBusy(true); setError("");
    try {
      if (!notification.targetPath.startsWith("/") || notification.targetPath.startsWith("//")) throw new Error("이동할 화면이 올바르지 않습니다.");
      if (!notification.readAt) {
        const response = await backendMutation(`/api/me/notifications/${encodeURIComponent(notification.id)}/read`, { method: "PATCH" });
        if (!response.ok) throw new Error("알림 읽음 처리에 실패했습니다.");
      }
      window.location.assign(notification.targetPath);
    } catch (failure) { setError(failure instanceof Error ? failure.message : "알림을 열지 못했습니다."); }
    finally { setBusy(false); }
  }

  async function markAllRead() {
    if (busy || !inbox?.unreadCount) return; setBusy(true); setError("");
    try {
      const response = await backendMutation("/api/me/notifications/read-all", { method: "PATCH" });
      if (!response.ok) throw new Error("알림 읽음 처리에 실패했습니다.");
      const now = new Date().toISOString();
      setInbox(current => current && ({ unreadCount: 0, notifications: current.notifications.map(item => ({ ...item, readAt: item.readAt ?? now })) }));
    } catch (failure) { setError(failure instanceof Error ? failure.message : "알림 읽음 처리에 실패했습니다."); }
    finally { setBusy(false); }
  }

  const loading = !inbox && !error;
  const unreadCount = inbox?.unreadCount ?? 0;
  const notifications = [...(inbox?.notifications ?? [])].sort((left, right) =>
    Date.parse(right.createdAt) - Date.parse(left.createdAt));
  return <details className="relative"><summary aria-label={loading ? "알림 불러오는 중" : `알림 ${unreadCount}개 읽지 않음`} className="relative flex h-10 w-10 cursor-pointer list-none items-center justify-center rounded-full border border-border bg-card hover:bg-accent focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"><Bell size={18} aria-hidden="true"/>{unreadCount > 0 && <span className="absolute -right-1 -top-1 min-w-5 rounded-full bg-brand-strong px-1 text-center text-[10px] leading-5 text-white">{unreadCount > 99 ? "99+" : unreadCount}</span>}</summary>
    <section aria-label="알림 목록" className="absolute right-0 top-full z-50 mt-2 w-[min(23rem,calc(100vw-2rem))] rounded-2xl border border-primary/20 bg-card p-3 shadow-xl"><div className="flex items-center justify-between gap-2 border-b border-border pb-3"><div><h2 className="font-bold">알림</h2><p className="mt-0.5 text-[11px] text-muted-foreground">{loading ? "불러오는 중" : `읽지 않음 ${unreadCount}개`}</p></div><button type="button" disabled={busy || loading || unreadCount === 0} onClick={() => void markAllRead()} className="text-xs font-semibold text-brand-strong underline disabled:text-muted-foreground">모두 읽음</button></div>
      {loading && !inbox ? <div role="status" className="my-3 animate-pulse rounded-xl bg-secondary/50 px-4 py-7 text-center text-sm text-muted-foreground">알림을 불러오는 중입니다.</div> : null}
      {error && <div role="alert" className="my-3 rounded-xl border border-destructive/20 px-4 py-4 text-center"><p className="text-xs text-destructive">{error}</p>{!inbox && <button type="button" onClick={() => void loadNotifications()} className="mt-3 text-xs font-semibold text-brand-strong underline">다시 시도</button>}</div>}
      {!loading && inbox?.notifications.length === 0 ? <div className="my-3 rounded-xl border border-dashed border-primary/30 bg-secondary/30 px-4 py-7 text-center"><p className="text-sm font-semibold">새 알림이 없습니다</p><p className="mt-1 text-xs text-muted-foreground">공구와 주문 소식이 생기면 여기에 표시됩니다.</p></div>
        : notifications.length > 0 ? <ul aria-label="전체 알림" className="max-h-[65vh] divide-y divide-border overflow-y-auto py-2">{notifications.map(notification => <li key={notification.id}><button type="button" disabled={busy} onClick={() => void openNotification(notification)} className={`w-full rounded-lg px-2 py-3 text-left hover:bg-accent disabled:opacity-60 ${notification.readAt ? "" : "bg-secondary/60"}`}><span className="flex items-start gap-2"><span aria-label={notification.readAt ? "읽음" : "읽지 않음"} className={`mt-1.5 h-2 w-2 shrink-0 rounded-full ${notification.readAt ? "bg-muted" : "bg-brand-strong"}`}/><span className="min-w-0"><span className="flex items-center gap-2"><span className="block text-sm font-semibold">{notification.title}</span><span className="shrink-0 text-[10px] text-muted-foreground">{notification.readAt ? "읽음" : "새 알림"}</span></span><span className="mt-1 block text-xs leading-5 text-muted-foreground">{notification.content}</span><time className="mt-1 block text-[11px] text-muted-foreground">{formatDate(notification.createdAt)}</time></span></span></button></li>)}</ul> : null}
    </section>
  </details>;
}

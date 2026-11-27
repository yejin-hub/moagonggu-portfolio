"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { Heart } from "lucide-react";
import { backendMutation, backendUrl, getMemberSession } from "@/lib/backend-auth";
import { Button } from "@/components/ui/button";

export function FavoriteButton({ groupId, compact = false }: { groupId: string; compact?: boolean }) {
  const [authenticated, setAuthenticated] = useState<boolean | null>(null);
  const [active, setActive] = useState(false);
  const [busy, setBusy] = useState(false);
  const router = useRouter();

  useEffect(() => {
    const controller = new AbortController();
    getMemberSession().then(session => {
      if (controller.signal.aborted) return;
      setAuthenticated(session.authenticated);
      if (!session.authenticated) return;
      fetch(`${backendUrl}/api/me/favorites/${encodeURIComponent(groupId)}`, {
        credentials: "include", cache: "no-store", signal: controller.signal,
      }).then(response => response.ok ? response.json() : Promise.reject())
        .then((state: { active: boolean }) => { if (!controller.signal.aborted) setActive(state.active); })
        .catch(() => undefined);
    }).catch(() => { if (!controller.signal.aborted) setAuthenticated(false); });
    return () => controller.abort();
  }, [groupId]);

  async function toggle(event: React.MouseEvent) {
    event.preventDefault(); event.stopPropagation();
    if (!authenticated) {
      window.alert("찜은 로그인 후 이용할 수 있어요.");
      const returnTo = typeof window === "undefined" ? "/" : window.location.pathname;
      router.push(`/auth/login?returnTo=${encodeURIComponent(returnTo)}`);
      return;
    }
    setBusy(true);
    try {
      const response = await backendMutation(`/api/me/favorites/${encodeURIComponent(groupId)}`, {
        method: active ? "DELETE" : "PUT",
      });
      if (!response.ok) throw new Error();
      const state: { active: boolean } = await response.json();
      setActive(state.active);
    } catch { window.alert("찜 상태를 변경하지 못했습니다. 잠시 후 다시 시도해 주세요."); }
    finally { setBusy(false); }
  }

  return <Button type="button" variant={active ? "default" : "outline"} size={compact ? "icon" : "default"}
    aria-label={active ? "찜 해제" : "찜하기"} aria-pressed={active} disabled={busy} onClick={toggle}
    className={compact ? "rounded-full bg-card/95 shadow-sm" : ""}>
    <Heart className={active ? "fill-current" : ""} />{!compact && (active ? "찜한 공구" : "공구 찜하기")}
  </Button>;
}

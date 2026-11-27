"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { UserPlus, UserRoundCheck } from "lucide-react";
import { backendMutation, backendUrl, getMemberSession } from "@/lib/backend-auth";
import { Button } from "@/components/ui/button";

export function FollowButton({ hostId }: { hostId: string }) {
  const [authenticated, setAuthenticated] = useState<boolean | null>(null);
  const [ownProfile, setOwnProfile] = useState(false);
  const [active, setActive] = useState(false);
  const [busy, setBusy] = useState(false);
  const router = useRouter();

  useEffect(() => {
    const controller = new AbortController();
    getMemberSession().then(session => {
      if (controller.signal.aborted) return;
      setAuthenticated(session.authenticated);
      if (!session.authenticated) return;
      if (session.user?.id === hostId) { setOwnProfile(true); return; }
      fetch(`${backendUrl}/api/me/follows/${encodeURIComponent(hostId)}`, {
        credentials: "include", cache: "no-store", signal: controller.signal,
      }).then(response => response.ok ? response.json() : Promise.reject())
        .then((state: { active: boolean }) => { if (!controller.signal.aborted) setActive(state.active); })
        .catch(() => undefined);
    }).catch(() => { if (!controller.signal.aborted) setAuthenticated(false); });
    return () => controller.abort();
  }, [hostId]);

  if (ownProfile) return null;
  async function toggle() {
    if (!authenticated) {
      window.alert("공구장 팔로우는 로그인 후 이용할 수 있어요.");
      const returnTo = typeof window === "undefined" ? "/" : window.location.pathname;
      router.push(`/auth/login?returnTo=${encodeURIComponent(returnTo)}`); return;
    }
    setBusy(true);
    try {
      const response = await backendMutation(`/api/me/follows/${encodeURIComponent(hostId)}`, {
        method: active ? "DELETE" : "PUT",
      });
      if (!response.ok) throw new Error();
      const state: { active: boolean } = await response.json(); setActive(state.active);
    } catch { window.alert("팔로우 상태를 변경하지 못했습니다. 잠시 후 다시 시도해 주세요."); }
    finally { setBusy(false); }
  }
  return <Button type="button" variant={active ? "secondary" : "default"} disabled={busy} aria-pressed={active} onClick={toggle}>
    {active ? <UserRoundCheck /> : <UserPlus />}{active ? "팔로잉" : "팔로우"}
  </Button>;
}

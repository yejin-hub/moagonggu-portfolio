"use client";

import { useEffect, useState } from "react";
import { getMemberSession } from "@/lib/backend-auth";

export function RequireMember({ children, allowUnconfigured = false }: { children: React.ReactNode; allowUnconfigured?: boolean }) {
  const [state, setState] = useState<"loading" | "ready" | "error">("loading");
  useEffect(() => {
    let active = true;
    getMemberSession().then(session => {
      if (!active) return;
      if (!session.authenticated) {
        const returnTo = window.location.pathname === "/auth/setup-nickname"
          ? new URLSearchParams(window.location.search).get("returnTo") || "/"
          : window.location.pathname + window.location.search + window.location.hash;
        window.location.replace(`/auth/login?${new URLSearchParams({ returnTo })}`);
      } else if (!allowUnconfigured && session.user?.nicknameConfigured === false) {
        const returnTo = window.location.pathname + window.location.search + window.location.hash;
        window.location.replace(`/auth/setup-nickname?${new URLSearchParams({ returnTo })}`);
      } else setState("ready");
    }).catch(() => { if (active) setState("error"); });
    return () => { active = false; };
  }, [allowUnconfigured]);
  if (state === "ready") return children;
  return <main className="mx-auto max-w-xl px-6 py-24 text-center">
    <p role={state === "error" ? "alert" : "status"}>{state === "error" ? "로그인 상태를 확인할 수 없습니다. 연결을 확인해 주세요." : "로그인 상태를 확인하고 있습니다."}</p>
    {state === "error" && <button onClick={() => window.location.reload()} className="mt-4 border px-4 py-3">다시 시도</button>}
  </main>;
}

"use client";
import { useEffect, useState } from "react";
import { RequireMember } from "@/components/RequireMember";
import { backendMutation, getMemberSession } from "@/lib/backend-auth";

function Setup() {
  const [nickname, setNickname] = useState("");
  const [pending, setPending] = useState(false);
  const [message, setMessage] = useState("");
  const [ready, setReady] = useState(false);
  function destination() {
    const value = new URLSearchParams(window.location.search).get("returnTo") || "/";
    const target = new URL(value, window.location.origin);
    return value.startsWith("/") && !value.startsWith("//") && !value.includes("\\") && target.origin === window.location.origin && target.pathname !== "/auth/setup-nickname"
      ? target.pathname + target.search + target.hash : "/";
  }
  useEffect(() => {
    let active = true;
    getMemberSession().then(session => {
      if (!active) return;
      if (session.user?.nicknameConfigured) { window.location.replace(destination()); return; }
      setNickname(session.user?.displayName || ""); setReady(true);
    }).catch(() => { if (active) setMessage("회원 정보를 불러오지 못했습니다. 새로고침해 주세요."); });
    return () => { active = false; };
  }, []);
  return <main className="mx-auto flex min-h-svh max-w-md flex-col justify-center px-6 py-16">
    <p className="text-sm font-semibold">모아공구</p><h1 className="mt-5 text-3xl font-semibold">어떻게 불러드릴까요?</h1>
    <p className="mt-4 text-sm leading-6 text-neutral-500">닉네임은 최초 한 번만 설정할 수 있습니다. 소셜 계정의 제안값을 확인하거나 원하는 이름으로 바꾸고 확정해 주세요.</p>
    <form className="mt-8 grid gap-4" onSubmit={async e => {
      e.preventDefault(); if (pending) return; setPending(true); setMessage("");
      try {
        const response = await backendMutation("/api/me/nickname", { headers: { "Content-Type": "application/json" }, body: JSON.stringify({ nickname }) });
        if (!response.ok) { const data = await response.json(); throw new Error(data.message || "닉네임을 설정하지 못했습니다."); }
        window.location.replace(destination());
      } catch (error) { setMessage(error instanceof Error ? error.message : "연결 오류"); setPending(false); }
    }}>
      <label className="text-sm">닉네임<input required minLength={2} maxLength={20} pattern="[\p{L}\p{N}_\-]+" value={nickname} onChange={e => setNickname(e.target.value)} className="mt-2 w-full border p-3" /></label>
      <p className="text-xs text-neutral-500">공백 없이 문자·숫자·_·- 2~20자. 확정 후 변경할 수 없습니다.</p>
      <button disabled={pending || !ready} className="bg-black p-4 text-sm text-white">{pending ? "설정 중…" : "이 닉네임으로 확정하기"}</button>
      {message && <p role="alert" className="text-sm">{message}</p>}
    </form>
    <button className="mt-6 text-sm underline" onClick={async () => {
      try { const { logoutMember } = await import("@/lib/backend-auth"); await logoutMember(); window.location.assign("/"); }
      catch { setMessage("로그아웃하지 못했습니다. 다시 시도해 주세요."); }
    }}>로그아웃</button>
  </main>;
}
export default function Page() { return <RequireMember allowUnconfigured><Setup /></RequireMember>; }

"use client";

import { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import { backendMutation, backendUrl } from "@/lib/backend-auth";
import { formatDate } from "@/lib/group-buy-api";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Textarea } from "@/components/ui/textarea";

type Announcement = { id: string; title: string; content: string; createdAt: string; updatedAt: string };
type AnnouncementList = { canManage: boolean; announcements: Announcement[] };

export function AnnouncementPanel({ groupId, management = false, preview = false }: { groupId: string; management?: boolean; preview?: boolean }) {
  const [data, setData] = useState<AnnouncementList | null>(null);
  const [unavailable, setUnavailable] = useState(false);
  const [error, setError] = useState("");
  const [title, setTitle] = useState("");
  const [content, setContent] = useState("");
  const [editing, setEditing] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  const load = useCallback((signal?: AbortSignal) => {
    setError("");
    return fetch(`${backendUrl}/api/group-buys/${encodeURIComponent(groupId)}/announcements`, {
      credentials: "include", cache: "no-store", signal,
    }).then(async response => {
      if (response.status === 401 || response.status === 403) { setData(null); setUnavailable(true); return null; }
      if (!response.ok) throw new Error("공지사항을 불러오지 못했습니다.");
      return response.json() as Promise<AnnouncementList>;
    }).then(value => { if (value) { setData(value); setUnavailable(false); } })
      .catch(failure => { if (!signal?.aborted) setError(failure instanceof Error ? failure.message : "공지사항을 불러오지 못했습니다."); });
  }, [groupId]);

  useEffect(() => {
    const controller = new AbortController(); void load(controller.signal);
    return () => controller.abort();
  }, [load]);

  function beginEdit(item: Announcement) { setEditing(item.id); setTitle(item.title); setContent(item.content); }
  function resetForm() { setEditing(null); setTitle(""); setContent(""); }

  async function save() {
    if (saving || !title.trim() || !content.trim()) return;
    setSaving(true); setError("");
    try {
      const path = editing
        ? `/api/group-buys/${encodeURIComponent(groupId)}/announcements/${encodeURIComponent(editing)}`
        : `/api/group-buys/${encodeURIComponent(groupId)}/announcements`;
      const response = await backendMutation(path, {
        method: editing ? "PUT" : "POST", headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ title: title.trim(), content: content.trim() }),
      });
      if (!response.ok) throw new Error(editing ? "공지를 수정하지 못했습니다." : "공지를 등록하지 못했습니다.");
      resetForm(); await load();
    } catch (failure) { setError(failure instanceof Error ? failure.message : "공지를 저장하지 못했습니다."); }
    finally { setSaving(false); }
  }

  async function remove(id: string) {
    if (saving || !window.confirm("이 공지를 삭제하시겠습니까?")) return;
    setSaving(true); setError("");
    try {
      const response = await backendMutation(`/api/group-buys/${encodeURIComponent(groupId)}/announcements/${encodeURIComponent(id)}`, { method: "DELETE" });
      if (!response.ok) throw new Error("공지를 삭제하지 못했습니다.");
      if (editing === id) resetForm(); await load();
    } catch (failure) { setError(failure instanceof Error ? failure.message : "공지를 삭제하지 못했습니다."); }
    finally { setSaving(false); }
  }

  if (unavailable && preview && !management) return null;
  const recentAnnouncements = [...(data?.announcements ?? [])]
    .sort((left, right) => Date.parse(right.createdAt) - Date.parse(left.createdAt))
    .slice(0, 2);
  if (preview && !management && data?.announcements.length === 0) return null;
  if (preview) return <section aria-label="공구 공지사항" className="mt-5 rounded-xl border border-border bg-card p-4">
    <div className="flex flex-wrap items-center justify-between gap-3">
      <h2 className="font-semibold">공구 공지사항</h2>
      {management && data?.canManage
        ? <Link href={`/mypage/hosted/${encodeURIComponent(groupId)}/announcements`} className="rounded-lg bg-black px-3 py-2 text-xs font-semibold text-white">공지 작성</Link>
        : <Link href={`/group-buys/${encodeURIComponent(groupId)}#announcements`} className="text-xs font-semibold underline">전체 공지 보기</Link>}
    </div>
    {error && <p role="alert" className="mt-2 text-xs text-red-700">{error}</p>}
    {!data && !error && !unavailable && <p role="status" className="mt-2 text-xs text-muted-foreground">공지사항을 불러오는 중입니다.</p>}
    {data && recentAnnouncements.length > 0
      ? <ul className="mt-2 divide-y divide-border">{recentAnnouncements.map((item, index) => <li key={item.id} className="py-2">
        <p className="text-sm font-medium">{index === 0 && <span className="mr-2 rounded-full bg-secondary px-2 py-0.5 text-[10px]">최신</span>}{item.title}</p>
        <time className="mt-1 block text-xs text-muted-foreground">{formatDate(item.createdAt)}</time>
      </li>)}</ul>
      : management && data?.canManage ? <p className="mt-2 text-xs text-muted-foreground">등록된 공지사항이 없습니다.</p> : null}
  </section>;
  return <section id="announcements" aria-labelledby="announcements-heading" className="mt-7 scroll-mt-24 rounded-2xl border border-border bg-card p-5 shadow-sm sm:p-6">
    <div><p className="text-xs font-bold tracking-[0.12em] text-brand-strong">ANNOUNCEMENTS</p><h2 id="announcements-heading" className="mt-1 text-xl font-semibold">공지사항</h2></div>
    {error && <p role="alert" className="mt-4 text-sm text-red-700">{error}</p>}
    {!data && !error && !unavailable && <p role="status" className="mt-4 text-sm text-muted-foreground">공지사항을 불러오는 중입니다.</p>}
    {management && unavailable && <p role="alert" className="mt-4 text-sm text-red-700">이 공구의 공지 관리 권한이 없습니다.</p>}
    {!management && unavailable && <p role="status" className="mt-4 text-sm text-muted-foreground">공지사항은 공구장과 참여 주문이 있는 로그인 사용자만 볼 수 있습니다.</p>}
    {data?.canManage && management && <div className="mt-5 space-y-3 rounded-xl bg-secondary/40 p-4">
      <label className="block text-sm font-semibold">제목<Input value={title} onChange={event => setTitle(event.target.value)} maxLength={100} className="mt-2" /></label>
      <label className="block text-sm font-semibold">내용<Textarea value={content} onChange={event => setContent(event.target.value)} maxLength={3000} className="mt-2" /></label>
      <div className="flex flex-wrap gap-2"><Button type="button" disabled={saving || !title.trim() || !content.trim()} onClick={() => void save()}>{saving ? "저장 중" : editing ? "공지 수정" : "공지 등록"}</Button>{editing && <Button type="button" variant="outline" disabled={saving} onClick={resetForm}>수정 취소</Button>}</div>
    </div>}
    {data && (data.announcements.length === 0 ? <p className="mt-5 rounded-xl border border-dashed p-7 text-center text-sm text-muted-foreground">등록된 공지사항이 없습니다.</p> : <ul className="mt-5 space-y-3">{data.announcements.map(item => <li id={`announcement-${item.id}`} key={item.id} className="scroll-mt-24 rounded-xl border border-border p-4">
      <div className="flex flex-wrap items-start justify-between gap-3"><div><h3 className="font-semibold">{item.title}</h3><time className="mt-1 block text-xs text-muted-foreground">{formatDate(item.createdAt)}</time></div>{data.canManage && management && <div className="flex gap-2"><button type="button" disabled={saving} onClick={() => beginEdit(item)} className="text-xs font-semibold text-brand-strong underline">수정</button><button type="button" disabled={saving} onClick={() => void remove(item.id)} className="text-xs font-semibold text-red-700 underline">삭제</button></div>}</div>
      <p className="mt-3 whitespace-pre-wrap text-sm leading-6 text-foreground">{item.content}</p>
    </li>)}</ul>)}
  </section>;
}

"use client";

import { useCallback, useEffect, useState } from "react";
import { backendUrl } from "@/lib/backend-auth";
import { InquiryThread, type Inquiry } from "@/components/OrderInquiryPanel";

export function HostInquiryManagement({ groupId }: { groupId: string }) {
  const [data, setData] = useState<{ unansweredCount: number; inquiries: Inquiry[] } | null>(null);
  const [error, setError] = useState("");
  const load = useCallback((signal?: AbortSignal) => fetch(`${backendUrl}/api/me/group-buys/${encodeURIComponent(groupId)}/inquiries`, { credentials: "include", cache: "no-store", signal })
    .then(async response => { if (!response.ok) throw new Error("문의 목록을 불러오지 못했습니다."); return response.json(); })
    .then(setData).catch(failure => { if (!signal?.aborted) setError(failure instanceof Error ? failure.message : "문의 목록을 불러오지 못했습니다."); }), [groupId]);
  useEffect(() => { const controller = new AbortController(); void load(controller.signal); return () => controller.abort(); }, [load]);
  if (error) return <p role="alert" className="text-sm text-red-700">{error}</p>;
  if (!data) return <p role="status">문의 목록을 불러오는 중입니다.</p>;
  return <section><div className="rounded-2xl border border-primary/30 bg-secondary p-5"><p className="text-sm font-semibold text-brand-strong">답변이 필요한 문의</p><p className="mt-2 text-3xl font-bold">{data.unansweredCount}건</p></div>{data.inquiries.length === 0 ? <p className="mt-5 rounded-xl border border-dashed p-8 text-center text-sm text-muted-foreground">등록된 주문 문의가 없습니다.</p> : <div className="mt-5 space-y-4">{data.inquiries.map(inquiry => <InquiryThread key={inquiry.id} inquiry={inquiry} canAnswer onChanged={() => void load()} showOrder />)}</div>}</section>;
}

"use client";

import { useEffect, useState } from "react";
import { backendMutation, backendUrl } from "@/lib/backend-auth";
import { formatDate, type ShipmentResponse } from "@/lib/group-buy-api";
import { carrierCode, carrierLabels, carriersFor, trackingLink, type CarrierCode } from "@/lib/shipment-tracking";
import { Badge } from "@/components/ui/badge";
import { EmptyState } from "@/components/ui/empty-state";

type Filter = "" | "PREPARING" | "SHIPPED" | "DELIVERED";
type Form = { carrier: string; trackingNumber: string };
const labels = { "": "전체", PREPARING: "배송 준비", SHIPPED: "배송 중", DELIVERED: "배송 완료",
  NOT_STARTED: "배송 준비 전", RETURNED: "반송", CANCELLED: "배송 취소" } as const;

export function HostShipmentManagement({ groupId }: { groupId: string }) {
  const [shipments, setShipments] = useState<ShipmentResponse[]>([]);
  const [filter, setFilter] = useState<Filter>("");
  const [forms, setForms] = useState<Record<string, Form>>({});
  const [busy, setBusy] = useState("");
  const [loading, setLoading] = useState(true);
  const [message, setMessage] = useState("");
  const [retry, setRetry] = useState(0);
  useEffect(() => {
    const controller = new AbortController(); setLoading(true); setMessage("");
    fetch(`${backendUrl}/api/me/group-buys/${encodeURIComponent(groupId)}/shipments`, { credentials: "include", cache: "no-store", signal: controller.signal })
      .then(async response => { if (!response.ok) throw new Error(response.status === 403 ? "이 공구의 공구장만 배송 정보를 볼 수 있습니다." : "배송 목록을 불러오지 못했습니다."); return response.json() as Promise<ShipmentResponse[]>; })
      .then(value => { if (!controller.signal.aborted) setShipments(value); })
      .catch(error => { if (!controller.signal.aborted) setMessage(error.message); })
      .finally(() => { if (!controller.signal.aborted) setLoading(false); });
    return () => controller.abort();
  }, [groupId, retry]);
  function formFor(order: ShipmentResponse): Form { const allowed = carriersFor(order.deliveryMethod); const current = carrierCode(order.carrier); return forms[order.orderId] ?? { carrier: current && allowed.includes(current) ? current : allowed.length === 1 ? allowed[0] : "", trackingNumber: order.trackingNumber ?? "" }; }
  function updateForm(order: ShipmentResponse, change: Partial<Form>) { setForms(current => ({ ...current, [order.orderId]: { ...formFor(order), ...change } })); }
  async function mutate(order: ShipmentResponse, path: string, init: RequestInit, success: string) {
    if (busy) return; setBusy(order.orderId); setMessage("");
    try { const response = await backendMutation(path, init); const body = await response.json().catch(() => null); if (!response.ok) throw new Error(body?.detail ?? "배송 조건을 확인해 주세요."); setShipments(current => current.map(item => item.orderId === order.orderId ? body : item)); setMessage(success); }
    catch (error) { setMessage(error instanceof Error ? error.message : "배송 정보를 저장하지 못했습니다."); } finally { setBusy(""); }
  }
  const matches = (order: ShipmentResponse, value: Filter) => !value || value === "PREPARING" && order.orderStatus === "CONFIRMED" && (!order.status || order.status === "PREPARING") || value === "SHIPPED" && order.status === "SHIPPED" || value === "DELIVERED" && order.status === "DELIVERED";
  const visible = shipments.filter(order => matches(order, filter));
  return <section aria-labelledby="shipment-title" className="rounded-2xl border border-border bg-card p-4 shadow-sm sm:p-6"><span className="sr-only">배송 관리 · 택배사 선택 · 배송 완료 처리</span>
    <div className="flex flex-wrap items-center justify-between gap-3"><div><p className="text-xs font-semibold text-brand-strong">DELIVERY OPERATIONS</p><h2 id="shipment-title" className="mt-1 text-xl font-bold">국내 배송</h2><p className="mt-1 text-sm text-muted-foreground">수령지와 2차금 확인 상태를 함께 확인한 뒤 발송을 처리하세요.</p></div><button type="button" className="min-h-11 rounded-lg border border-input bg-card px-4 py-2 text-sm font-semibold hover:bg-accent" onClick={() => setRetry(value => value + 1)}>새로고침</button></div>
    <nav aria-label="배송 상태 필터" className="mt-5 flex gap-2 overflow-x-auto pb-1">{(["", "PREPARING", "SHIPPED", "DELIVERED"] as const).map(value => <button key={value} type="button" aria-pressed={filter === value} onClick={() => setFilter(value)} className={`min-h-10 shrink-0 rounded-full border px-4 py-2 text-sm font-semibold ${filter === value ? "border-primary bg-primary text-primary-foreground" : "border-border bg-card text-muted-foreground hover:bg-accent"}`}>{labels[value]} {shipments.filter(order => matches(order, value)).length}</button>)}</nav>
    {message && <p role="status" className="mt-4 rounded-xl border border-primary/15 bg-primary/5 p-3 text-sm">{message}</p>}
    {loading ? <p className="mt-4 p-8 text-center">배송 목록을 불러오는 중입니다.</p> : <ul className="mt-4 space-y-4">{visible.map(order => {
      const form = formFor(order); const allowed = carriersFor(order.deliveryMethod); const link = trackingLink(order.carrier, order.trackingNumber); const state = order.status ?? "NOT_STARTED"; const address = [order.postalCode, order.addressLine1, order.addressLine2].filter(Boolean).join(" ");
      return <li key={order.orderId} className="rounded-2xl border border-border bg-card p-4 shadow-sm sm:p-5"><p className="sr-only">{order.orderId}</p>
        <div className="flex flex-wrap items-start justify-between gap-3"><div><div className="flex flex-wrap items-center gap-2"><strong>{order.participantNickname}</strong><Badge variant={state === "DELIVERED" ? "success" : "secondary"}>{labels[state as keyof typeof labels]}</Badge><Badge variant={order.secondPaymentEligible ? "success" : "warning"}>{order.secondPaymentEligible ? "배송 가능" : "2차금 미확인"}</Badge></div><ul className="mt-3 text-sm">{order.items.map(item => <li key={item.productId}>{item.name} · {item.quantity}개</li>)}</ul></div>{order.shippedAt && <span className="text-xs text-muted-foreground">발송 {formatDate(order.shippedAt)}</span>}</div>
        <div className="mt-4 rounded-lg bg-secondary p-4 text-sm"><p className="font-semibold">{order.deliveryMethod === "HOME" ? "일반택배 수령지" : order.deliveryMethod === "CU_HALF" ? "CU 반값택배 수령점" : order.deliveryMethod === "GS_HALF" ? "GS 반값택배 수령점" : "배송지 미제출"}</p>{order.recipientName && <p className="mt-2">{order.recipientName} · {order.recipientPhone}</p>}{order.deliveryMethod === "HOME" && <p className="mt-1 break-words">{address}</p>}{order.deliveryMethod !== "HOME" && order.storeName && <p className="mt-1">{order.storeName}<br/><span className="text-neutral-600">{order.storeAddress}</span></p>}{(address || order.storeAddress) && <button type="button" className="mt-3 rounded border bg-white px-3 py-1.5 text-xs" onClick={() => navigator.clipboard.writeText(order.deliveryMethod === "HOME" ? address : `${order.storeName} ${order.storeAddress}`)}>주소 복사</button>}</div>
        {(order.canShip || order.canEditTracking) && <div className="mt-4 grid gap-3 sm:grid-cols-[minmax(150px,.6fr)_1fr_auto]"><label className="text-xs font-medium">택배사<select aria-label="택배사" value={form.carrier} disabled={busy === order.orderId || allowed.length === 1} onChange={event => updateForm(order, { carrier: event.target.value })} className="mt-1 block h-11 w-full rounded-lg border border-input bg-card px-3"><option value="">선택</option>{allowed.map(code => <option key={code} value={code}>{carrierLabels[code]}</option>)}</select></label><label className="text-xs font-medium">운송장번호<input aria-label="운송장번호" value={form.trackingNumber} onChange={event => updateForm(order, { trackingNumber: event.target.value })} className="mt-1 block h-11 w-full rounded-lg border border-input bg-card px-3"/></label><button type="button" disabled={busy === order.orderId || !form.carrier || !form.trackingNumber.trim()} onClick={() => mutate(order, `/api/me/orders/${encodeURIComponent(order.orderId)}/shipment`, { method: "PATCH", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ carrier: form.carrier, trackingNumber: form.trackingNumber.trim() }) }, order.canEditTracking ? "운송장 정보를 수정했습니다." : "발송 처리했습니다.")} className="min-h-11 self-end rounded-lg bg-primary px-4 py-2.5 text-sm font-semibold text-primary-foreground hover:bg-[#69BFC4] disabled:opacity-40">{order.canEditTracking ? "운송장번호 수정" : "발송 처리"}</button></div>}
        {order.trackingNumber && <div className="mt-3 flex flex-wrap items-center gap-2 text-sm"><span>{carrierCode(order.carrier) ? carrierLabels[carrierCode(order.carrier) as CarrierCode] : order.carrier} · {order.trackingNumber}</span><button type="button" className="rounded border px-3 py-1.5" onClick={() => navigator.clipboard.writeText(order.trackingNumber!)}>송장번호 복사</button>{link && <a href={link.url} target="_blank" rel="noopener noreferrer" className="rounded border px-3 py-1.5">배송조회{!link.automatic && " (번호 붙여넣기)"}</a>}</div>}
        <div className="mt-4 flex flex-wrap gap-2">{order.canPrepare && <button type="button" onClick={() => mutate(order, `/api/me/orders/${order.orderId}/shipment/preparing`, {}, "배송 준비로 변경했습니다.")} className="rounded-lg border px-4 py-2 text-sm">배송 준비 등록</button>}{order.canDeliver && <button type="button" onClick={() => mutate(order, `/api/me/orders/${order.orderId}/shipment/status`, { method: "PATCH", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ status: "DELIVERED" }) }, "배송과 주문 거래를 완료 처리했습니다.")} className="rounded-lg bg-black px-4 py-2 text-sm text-white">수령 완료 처리</button>}{order.canCompleteTransaction && <button type="button" onClick={() => mutate(order, `/api/me/orders/${order.orderId}/shipment/status`, { method: "PATCH", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ status: "DELIVERED" }) }, "기존 배송 완료 주문을 거래 완료로 반영했습니다.")} className="rounded-lg bg-black px-4 py-2 text-sm text-white">거래 완료 반영</button>}{order.blockedReason && !order.canPrepare && !order.canShip && !order.canEditTracking && !order.canCompleteTransaction && <p className="text-sm text-neutral-600">{order.blockedReason}</p>}</div>
      </li>;
    })}{visible.length === 0 && <li><EmptyState title="해당 상태의 배송이 없습니다" description="다른 상태 필터를 선택하거나 최신 내역을 조회해 주세요."/></li>}</ul>}
  </section>;
}

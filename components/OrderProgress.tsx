"use client";

import { useState } from "react";
import type { OrderResponse, ShipmentResponse } from "@/lib/group-buy-api";
import { carrierCode, carrierLabels, trackingLink } from "@/lib/shipment-tracking";

const date = (value: string) => new Intl.DateTimeFormat("ko-KR", { timeZone: "Asia/Seoul", dateStyle: "medium", timeStyle: "short" }).format(new Date(value));

export function OrderProgress({ order, shipment }: { order: OrderResponse; shipment?: ShipmentResponse | null }) {
  const [copyStatus, setCopyStatus] = useState("");
  if (order.status === "CANCELLED") return <p className="mt-4 rounded-xl border border-border bg-muted p-4 text-sm">취소된 주문입니다. 아래에서 취소 이력과 재주문 가능 여부를 확인하세요.</p>;
  const shipping = shipment?.status ?? order.shipmentStatus ?? null;
  const shipped = shipping === "SHIPPED" || shipping === "DELIVERED";
  const delivered = shipping === "DELIVERED";
  const tracking = trackingLink(shipment?.carrier ?? null, shipment?.trackingNumber ?? null);
  const code = carrierCode(shipment?.carrier ?? null);
  return <section aria-label="주문 진행" className="mt-5 rounded-2xl border border-border bg-card p-5 shadow-sm">
    <h2 className="font-bold">현재 진행 상태</h2><ol className="mt-4 grid gap-3 text-xs sm:grid-cols-4"><li className="rounded-xl bg-success/10 p-3 font-semibold text-success">✓ 주문 접수</li><li className={order.status !== "PENDING" ? "rounded-xl bg-success/10 p-3 font-semibold text-success" : "rounded-xl bg-secondary p-3 font-semibold text-brand-strong"}>② {order.status === "PENDING" ? "입금 대기" : "입금 확인"}</li><li className={shipping ? "rounded-xl bg-secondary p-3 font-semibold text-brand-strong" : "rounded-xl bg-muted p-3 text-muted-foreground"}>③ {shipping === "PREPARING" ? "배송 준비 중" : shipped ? "배송 중" : "배송 준비 전"}</li><li className={delivered ? "rounded-xl bg-success/10 p-3 font-semibold text-success" : "rounded-xl bg-muted p-3 text-muted-foreground"}>④ {order.status === "COMPLETED" ? "배송·거래 완료" : delivered ? "배송 완료 · 거래 완료 반영 대기" : "배송 완료 전"}</li></ol>
    {order.status === "PENDING" ? <p className="mt-3 text-xs text-neutral-600">입금이 확인되면 배송 준비가 시작됩니다. 이후 해외 주문·입고와 배송 절차가 진행됩니다.</p> : <div className="mt-3 space-y-2 text-xs text-neutral-600">
      {shipping === "PREPARING" && shipment?.preparingAt && <p>배송 준비 시작 · {date(shipment.preparingAt)}</p>}
      {shipped && <><p>택배사 · {code ? carrierLabels[code] : shipment?.carrier ?? "미등록"}</p><p>운송장번호 · {shipment?.trackingNumber ?? "미등록"}</p></>}
      {shipped && shipment?.trackingNumber && <div className="flex flex-wrap gap-2"><button type="button" onClick={async () => { try { await navigator.clipboard.writeText(shipment.trackingNumber!); setCopyStatus("복사했습니다."); } catch { setCopyStatus("직접 선택해 복사해 주세요."); } }} className="rounded-md border px-3 py-1.5">{copyStatus || "송장번호 복사"}</button>{tracking && <a href={tracking.url} target="_blank" rel="noopener noreferrer" className="rounded-md border px-3 py-1.5">배송조회{!tracking.automatic && " · 번호 붙여넣기"}</a>}</div>}
      {shipment?.shippedAt && <p>발송 일시 · {date(shipment.shippedAt)}</p>}{shipment?.deliveredAt && <p>배송 완료 일시 · {date(shipment.deliveredAt)}</p>}
    </div>}
  </section>;
}

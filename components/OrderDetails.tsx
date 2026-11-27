"use client";

import { useEffect, useRef, useState } from "react";
import Link from "next/link";
import { OrderThumbnail } from "@/components/OrderThumbnail";
import { PaymentNotice } from "@/components/PaymentNotice";
import { CancellationDetails } from "@/components/CancellationDetails";
import { RefundPanel } from "@/components/RefundPanel";
import { OrderProgress } from "@/components/OrderProgress";
import { ParticipantSecondPayment } from "@/components/ParticipantSecondPayment";
import { ReviewPanel } from "@/components/ReviewPanel";
import { OrderInquiryPanel } from "@/components/OrderInquiryPanel";
import { AnnouncementPanel } from "@/components/AnnouncementPanel";
import { ReorderLink } from "@/components/ReorderLink";
import { backendMutation } from "@/lib/backend-auth";
import { ArrowRight } from "lucide-react";
import SiteHeader from "@/components/SiteHeader";
import { backendUrl } from "@/lib/backend-auth";
import { formatDate, progressStatusLabels, type OrderResponse, type ShipmentResponse } from "@/lib/group-buy-api";

const orderStatusLabels: Record<OrderResponse["status"], string> = {
  PENDING: "입금 대기",
  CONFIRMED: "입금 확인",
  CANCELLED: "주문 취소",
  COMPLETED: "거래 완료",
};

export function OrderDetails({ orderId, completed, hostGroupId }: { orderId: string; completed: boolean; hostGroupId?: string }) {
  const [order, setOrder] = useState<OrderResponse | null>(null);
  const [error, setError] = useState("");
  const [shipment, setShipment] = useState<ShipmentResponse | null | undefined>(undefined);
  const [shipmentError, setShipmentError] = useState("");
  const [receiptError, setReceiptError] = useState("");
  const [receiptSaving, setReceiptSaving] = useState(false);
  const [justConfirmedReceipt, setJustConfirmedReceipt] = useState(false);
  const detailsRef = useRef<HTMLDetailsElement>(null);
  const reviewRef = useRef<HTMLDivElement>(null);
  const [retry,setRetry]=useState(0);

  useEffect(() => {
    const controller = new AbortController();
    setError("");setOrder(null);setShipment(undefined);setShipmentError("");setReceiptError("");
    if (!/^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/i.test(orderId)) {
      setError("주문을 찾을 수 없습니다.");
      return () => controller.abort();
    }
    fetch(`${backendUrl}${hostGroupId ? `/api/me/group-buys/${encodeURIComponent(hostGroupId)}/orders/${encodeURIComponent(orderId)}` : `/api/me/orders/${encodeURIComponent(orderId)}`}`, {
      credentials: "include", cache: "no-store", signal: controller.signal,
    }).then(async response => {
      if (!response.ok) {
        if (response.status === 401) throw new Error("로그인 세션이 만료되었습니다. 로그인 후 내 주문을 확인해 주세요.");
        throw new Error(response.status === 404 ? "주문을 찾을 수 없습니다." : "주문 내역을 불러오지 못했습니다.");
      }
      return response.json() as Promise<OrderResponse>;
    }).then(value => {
      if (!controller.signal.aborted) setOrder(value);
      if (!hostGroupId) {
        return fetch(`${backendUrl}/api/me/orders/${encodeURIComponent(orderId)}/shipment`, {
          credentials: "include", cache: "no-store", signal: controller.signal,
        }).then(async response => {
          if (!response.ok) throw new Error(response.status===401 ? "로그인 세션이 만료되었습니다." : "배송 정보를 불러오지 못했습니다.");
          return response.json() as Promise<ShipmentResponse>;
        }).then(value => { if (!controller.signal.aborted) setShipment(value); })
          .catch(failure => { if (!controller.signal.aborted) setShipmentError(failure instanceof Error ? failure.message : "배송 정보를 불러오지 못했습니다."); });
      }
    })
      .catch(value => { if (!controller.signal.aborted) setError(value instanceof Error ? value.message : "주문 내역을 불러오지 못했습니다."); });
    return () => controller.abort();
  }, [orderId,hostGroupId,retry]);

  useEffect(() => {
    if (hostGroupId || !shipment?.receiptConfirmedAt) return;
    if (detailsRef.current) detailsRef.current.open = true;
    if (justConfirmedReceipt) {
      reviewRef.current?.scrollIntoView({ behavior: "smooth", block: "start" });
      setJustConfirmedReceipt(false);
    }
  }, [hostGroupId, shipment?.receiptConfirmedAt, justConfirmedReceipt]);

  async function confirmReceipt() {
    if (receiptSaving || !order || !shipment) return;
    setReceiptSaving(true); setReceiptError("");
    try {
      const response = await backendMutation(`/api/me/orders/${encodeURIComponent(order.id)}/shipment/receipt-confirmation`);
      if (!response.ok) {
        const problem = await response.json().catch(() => null) as { detail?: string } | null;
        throw new Error(problem?.detail || "수령 확인을 처리하지 못했습니다.");
      }
      setShipment(await response.json() as ShipmentResponse);
      setJustConfirmedReceipt(true);
    } catch (failure) {
      setReceiptError(failure instanceof Error ? failure.message : "수령 확인을 처리하지 못했습니다.");
    } finally { setReceiptSaving(false); }
  }

  return <main className="min-h-screen bg-background"><SiteHeader active="mypage" /><div className="mx-auto max-w-3xl px-4 py-8 sm:px-6 sm:py-10">
    <Link href={hostGroupId ? `/mypage/hosted/${hostGroupId}/orders` : "/mypage/orders"} className="text-sm font-medium text-muted-foreground hover:text-foreground">← {hostGroupId ? "공구장 주문 관리" : "내 주문 목록"}</Link>
    {error ? <p role="alert" className="mt-8 border p-5 text-sm">{error}</p>
      : !order ? <p role="status" className="py-20 text-center text-sm">주문 정보를 불러오는 중입니다.</p>
        : <section className="mt-6">
          {!hostGroupId && order.status === "CONFIRMED" && <ParticipantSecondPayment orderId={order.id} />}
          {!hostGroupId && order.status === "PENDING" && <PaymentNotice order={order} />}
          {!hostGroupId && <AnnouncementPanel groupId={order.groupBuyId} preview />}
          <details ref={detailsRef} className="mt-5 rounded-3xl border border-border bg-card shadow-sm">
            <summary className="cursor-pointer p-5 font-semibold sm:p-7">주문서 상세 · {order.groupBuyTitle}</summary>
            <div className="border-t border-border p-5 sm:p-7">
            {completed && <div role="status" className="mb-5 border border-neutral-300 bg-neutral-50 p-5">
              <p className="font-semibold">주문 접수가 완료되었습니다.</p>
              <p className="mt-1 text-sm text-neutral-600">실제 결제는 진행되지 않았습니다.</p>
            </div>}
            <p className="text-xs font-bold tracking-[0.12em] text-brand-strong">ORDER DETAILS</p>
            <h1 className="mt-2 text-2xl font-bold">{order.groupBuyTitle}</h1>
            {order.groupProgressStatus && <p className="mt-2 text-sm">공구 상태 · {progressStatusLabels[order.groupProgressStatus]}</p>}
            {order.groupProgressStatus === "FAILED" && <p className="mt-3 rounded-lg border p-3 text-sm">
              {order.status === "CONFIRMED" || order.status === "COMPLETED"
                ? "1차 입금 확인 이력이 있습니다. 환불 필요 여부를 공구장과 확인하고 기존 환불 절차로 처리하세요."
                : "확인된 1차 입금이 없는 주문입니다. 실제 송금했다면 공구장에게 입금 내역을 알려 주세요."}
            </p>}
            <Link href={`/group-buys/${order.groupBuyId}`} className="mt-3 inline-flex text-sm underline">공구 상세로 이동</Link>
            <OrderProgress order={order} shipment={shipment}/>
            {shipmentError&&order.status!=="CANCELLED"&&<p role="alert" className="mt-3 text-sm text-red-700">{shipmentError}</p>}
            {!hostGroupId && shipment?.receiptConfirmedAt && <p role="status" className="mt-3 rounded-xl bg-secondary p-4 text-sm">수령 확인 완료 · {formatDate(shipment.receiptConfirmedAt)}</p>}
            {!hostGroupId && !shipment?.receiptConfirmedAt && order.status === "COMPLETED" && shipment?.status === "DELIVERED" && shipment.deliveredAt &&
              <button type="button" disabled={receiptSaving} onClick={() => void confirmReceipt()} className="mt-3 rounded-xl bg-primary px-5 py-3 text-sm font-semibold text-primary-foreground disabled:opacity-50">{receiptSaving ? "처리 중" : "수령 확인"}</button>}
            {receiptError && <p role="alert" className="mt-3 text-sm text-red-700">{receiptError}</p>}
            <dl className="mt-5 grid gap-4 rounded-2xl bg-secondary/50 p-4 text-sm sm:grid-cols-2">
              <div><dt className="text-xs text-neutral-500">주문 번호</dt><dd className="mt-1 break-all font-mono text-xs">{order.id}</dd></div>
              <div><dt className="text-xs text-neutral-500">주문 상태</dt><dd className="mt-1 font-semibold">{orderStatusLabels[order.status]}</dd></div>
              <div><dt className="text-xs text-neutral-500">접수 시각</dt><dd className="mt-1">{formatDate(order.createdAt)}</dd></div>
            </dl>
            <ul className="divide-y">
              {order.items.map(item => <li key={item.productId} className="grid min-w-0 grid-cols-[48px_minmax(0,1fr)] items-center gap-3 py-4 text-sm sm:grid-cols-[48px_minmax(0,1fr)_minmax(0,auto)]">
                <OrderThumbnail src={item.imageUrl} name={item.name} />
                <span className="min-w-0 break-all">{item.name} · {item.quantity}개 × {item.unitPrice.toLocaleString("ko-KR")}원</span>
                <strong className="col-start-2 min-w-0 break-all sm:col-start-3">{item.totalAmount.toLocaleString("ko-KR")}원</strong>
              </li>)}
            </ul>
            <div className="flex justify-between border-t py-4 text-sm font-semibold"><span>상품 금액</span><span>{order.totalAmount.toLocaleString("ko-KR")}원</span></div>
            {order.status !== "PENDING" && <PaymentNotice order={order} />}
            <CancellationDetails order={order} />
            {!hostGroupId&&order.status==="CANCELLED"&&<ReorderLink groupId={order.groupBuyId}/>}
            {(order.status==="CONFIRMED"||order.status==="CANCELLED")&&<details className="mt-5 rounded-xl border p-4"><summary className="cursor-pointer font-semibold">취소·환불</summary><p className="mt-2 text-sm text-neutral-600">입금 이후에는 주문·배송 단계와 기존 환불 정책에 따라 검토합니다. 배송 후에도 정당한 요청은 별도 문의를 통해 처리할 수 있습니다.</p><RefundPanel order={order} host={!!hostGroupId} onChanged={()=>setRetry(value=>value+1)}/></details>}
            {!hostGroupId && order.status === "PENDING" && <button type="button" className="my-4 border px-4 py-2 text-sm" onClick={async () => {
              if (!window.confirm("입금 전 주문만 취소해 주세요. 이미 입금했다면 공구장과 환불을 협의해야 합니다. 취소하시겠습니까?")) return;
              try { const response = await backendMutation(`/api/me/orders/${order.id}/cancel`, {}); if (!response.ok) throw new Error(); setOrder(await response.json()); } catch { setError("주문 취소에 실패했습니다. 상태를 새로 확인해 주세요."); }
            }}>미입금 주문 취소</button>}
            {!hostGroupId && order.status === "PENDING" && <p className="mt-4 border-t pt-4 text-sm text-neutral-600">1차금 입금이 확인된 뒤 공구 국내 입고가 완료되면 이곳에서 수령 정보를 제출할 수 있습니다.</p>}
            {hostGroupId && order.shippingAddress && <div className="border-t pt-4 text-sm">
              <h2 className="font-semibold">기존 배송지</h2>
              <p className="mt-2">{order.shippingAddress.recipientName} · {order.shippingAddress.recipientPhone}</p>
              <p className="text-neutral-600">({order.shippingAddress.postalCode}) {order.shippingAddress.addressLine1} {order.shippingAddress.addressLine2}</p>
            </div>}
            <div ref={reviewRef} className="scroll-mt-24">
              {order.status === "COMPLETED"
                ? <ReviewPanel orderId={order.id} key={shipment?.receiptConfirmedAt ?? "unconfirmed"} />
                : <p role="status" className="mt-6 rounded-xl border border-border bg-card p-4 text-sm text-muted-foreground">상호 리뷰는 거래 완료 후 작성하고 확인할 수 있습니다.</p>}
            </div>
            <details className="mt-6 rounded-2xl border border-border bg-card p-5 sm:p-6">
              <summary className="cursor-pointer font-semibold">1:1 문의</summary>
              <OrderInquiryPanel orderId={order.id} />
            </details>
            </div>
          </details>
          <Link href="/mypage/orders" className="mt-5 inline-flex min-h-11 items-center gap-2 rounded-xl bg-primary px-5 py-3 text-sm font-semibold text-primary-foreground hover:bg-[#69BFC4]">내 주문 보기 <ArrowRight size={14} aria-hidden="true" /></Link>
        </section>}
  </div></main>;
}

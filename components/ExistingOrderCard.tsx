"use client";
import Link from "next/link";
import { OrderThumbnail } from "@/components/OrderThumbnail";
import { OrderStatusBadge } from "@/components/OrderStatusBadge";
import { PaymentNotice } from "@/components/PaymentNotice";
import { formatDate, type OrderResponse } from "@/lib/group-buy-api";
import { ReorderLink } from "@/components/ReorderLink";
export function ExistingOrderCard({ order }: { order: OrderResponse }) {
  return <section className="mt-6 min-w-0 rounded-2xl border border-neutral-300 bg-white p-5 sm:p-6" aria-label="이 공구의 내 주문">
    <div className="flex flex-wrap items-center justify-between gap-3"><h2 className="text-lg font-semibold">{order.status === "CANCELLED" ? "취소된 주문" : "이미 접수한 주문이 있습니다"}</h2><OrderStatusBadge status={order.status} /></div>
    <p className="mt-3 break-all font-mono text-xs text-neutral-600">주문 번호 {order.id}</p><p className="mt-1 text-xs text-neutral-600">주문 일시 {formatDate(order.createdAt)}</p>
    <ul className="mt-4 divide-y">{order.items.map(item => <li key={item.productId} className="grid min-w-0 grid-cols-[48px_minmax(0,1fr)] items-center gap-3 py-3"><OrderThumbnail src={item.imageUrl} name={item.name} /><div className="min-w-0"><p className="break-words text-sm font-medium">{item.name} · {item.quantity}개</p><p className="mt-1 break-all text-xs text-neutral-600">{item.unitPrice.toLocaleString("ko-KR")}원 × {item.quantity} · 합계 {item.totalAmount.toLocaleString("ko-KR")}원</p></div></li>)}</ul>
    <p className="my-4 break-all text-right font-semibold">총 상품 금액 {order.totalAmount.toLocaleString("ko-KR")}원</p>
    {order.status === "PENDING" && <PaymentNotice order={order} />}
    {order.status === "CANCELLED" && <ReorderLink groupId={order.groupBuyId}/>}
    <Link href={`/mypage/orders/${encodeURIComponent(order.id)}`} className="mt-5 inline-flex rounded-lg bg-black px-5 py-3 text-sm font-semibold text-white">내 주문 상세 보기</Link>
  </section>;
}

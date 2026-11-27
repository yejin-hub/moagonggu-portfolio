import { formatDate, type OrderResponse } from "@/lib/group-buy-api";
export function CancellationDetails({ order }: { order: OrderResponse }) {
  if (order.status !== "CANCELLED") return null;
  return <div className="mt-3 min-w-0 border bg-neutral-50 p-3 text-xs leading-6"><p className="font-semibold">취소된 주문 · 주문 이력 보존</p><p className="break-words">취소 사유: {order.cancellationReason || "기존 취소 주문: 사유 기록 없음"}</p><p>취소 시각: {order.cancelledAt ? formatDate(order.cancelledAt) : "기존 기록 없음"}</p><p>이미 입금한 경우 공구장과 환불을 직접 협의해 주세요. 자동 환불되지 않습니다.</p></div>;
}

import type { OrderResponse } from "@/lib/group-buy-api";
export const orderStatusLabels = { PENDING: "입금 대기", CONFIRMED: "입금 확인", CANCELLED: "취소", COMPLETED: "거래 완료" };
export function OrderStatusBadge({ status }: { status: OrderResponse["status"] }) {
  return <span className={`inline-flex shrink-0 rounded-full border px-3 py-1 text-xs font-semibold ${status === "CONFIRMED" ? "border-neutral-900 bg-neutral-900 text-white" : status === "CANCELLED" ? "border-neutral-300 bg-neutral-100 text-neutral-600" : "border-neutral-300 bg-white text-neutral-900"}`}>{orderStatusLabels[status]}</span>;
}

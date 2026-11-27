"use client";
import { useRef, useState } from "react";
import { backendMutation } from "@/lib/backend-auth";
import type { OrderResponse } from "@/lib/group-buy-api";

export function LeaderOrderCancellation({ order, onCancelled }: { order: OrderResponse; onCancelled: (order: OrderResponse) => void }) {
  const dialog = useRef<HTMLDialogElement>(null);
  const [reason, setReason] = useState("");
  const [checked, setChecked] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  if (order.status !== "PENDING") return null;
  return <>
    <button type="button" className="ml-2 mt-2 border px-3 py-2" onClick={() => { setReason(""); setChecked(false); setError(""); dialog.current?.showModal(); }}>주문 취소</button>
    <dialog ref={dialog} aria-labelledby={`cancel-${order.id}`} className="m-auto w-[calc(100%_-_2rem)] max-w-md border border-neutral-300 p-5 text-left text-sm backdrop:bg-black/40" onCancel={event => { if (busy) event.preventDefault(); }}>
      <form onSubmit={async event => {
        event.preventDefault();
        if (busy || !checked || !reason.trim()) return;
        setBusy(true); setError("");
        try {
          const response = await backendMutation(`/api/me/orders/${order.id}/leader-cancel`, { headers: { "Content-Type": "application/json" }, body: JSON.stringify({ reason: reason.trim() }) });
          if (!response.ok) throw new Error(response.status === 409 ? "이미 처리된 주문입니다. 목록을 새로고침해 주세요." : "취소하지 못했습니다. 권한과 입력값을 확인해 주세요.");
          const updated = await response.json() as OrderResponse;
          onCancelled(updated); dialog.current?.close();
        } catch (failure) { setError(failure instanceof Error ? failure.message : "주문 취소에 실패했습니다."); }
        finally { setBusy(false); }
      }}>
        <h3 id={`cancel-${order.id}`} className="text-base font-semibold">공구장 주문 취소</h3>
        <p className="mt-2 break-all text-xs text-neutral-500">주문 {order.id}</p>
        <p className="mt-4 border bg-neutral-50 p-3 leading-6">취소 전 실제 은행 내역에서 입금 여부를 확인하세요. 이미 입금했다면 참여자와 환불을 별도 협의해야 합니다. 이 기능은 송금·환불을 실행하지 않습니다. 취소 후 주문은 복구되지 않으며 예약 재고가 해제됩니다.</p>
        <label className="mt-4 block">취소 사유 (참여자에게 표시)<textarea autoFocus required maxLength={500} rows={3} value={reason} disabled={busy} onChange={event => setReason(event.target.value)} className="mt-2 w-full border p-2" /></label>
        <p className="mt-1 text-xs text-neutral-500">계좌번호 등 불필요한 개인정보는 입력하지 마세요.</p>
        <label className="mt-4 flex items-start gap-2"><input type="checkbox" required checked={checked} disabled={busy} onChange={event => setChecked(event.target.checked)} /><span>실제 입금 여부를 확인했고 취소·환불 안내를 확인했습니다.</span></label>
        {error && <p role="alert" className="mt-3">{error}</p>}
        <div className="mt-5 flex justify-end gap-2"><button type="button" disabled={busy} onClick={() => dialog.current?.close()} className="border px-4 py-2">돌아가기</button><button type="submit" disabled={busy || !checked || !reason.trim()} className="bg-black px-4 py-2 text-white disabled:opacity-40">{busy ? "취소 중…" : "주문 취소 확정"}</button></div>
      </form>
    </dialog>
  </>;
}

"use client";

import { useEffect, useMemo, useState } from "react";
import { backendMutation, backendUrl } from "@/lib/backend-auth";
import {
  formatDate,
  type AllocationMethod,
  type HostSecondPayments,
  type LogisticsStatus,
  type SecondPaymentRow,
  type SecondPaymentStatus,
} from "@/lib/group-buy-api";

type AdjustmentDraft = { label: string; amount: string; description: string };
type CostDraft = { domesticFee: string; adjustments: AdjustmentDraft[]; manualShare: string };
type PaymentFilter = "" | SecondPaymentStatus | "OVERDUE";
const MAX_WON = 9_999_999_999;
const EMPTY_ROWS: SecondPaymentRow[] = [];
const logisticsNext: Partial<Record<LogisticsStatus, LogisticsStatus>> = {
  NOT_STARTED: "EXTERNAL_ORDERED",
  EXTERNAL_ORDERED: "INTERNATIONAL_SHIPPING",
  INTERNATIONAL_SHIPPING: "ARRIVED",
};
const logisticsLabels: Record<LogisticsStatus, string> = {
  NOT_STARTED: "해외 주문 전",
  EXTERNAL_ORDERED: "해외 주문 완료",
  INTERNATIONAL_SHIPPING: "국제 배송 중",
  ARRIVED: "국내 입고 완료",
};
const statusLabels: Record<SecondPaymentStatus, string> = {
  PENDING: "입금 대기",
  CONFIRMED: "입금 확인",
  NO_PAYMENT: "0원 · 추가 입금 없음",
};
const amountInput = (value: string) => /^\d{1,10}$/.test(value) && Number(value) <= MAX_WON;
const won = (value: number) => `${value.toLocaleString("ko-KR")}원`;

function splitInternationalFee(totalText: string, method: AllocationMethod, rows: SecondPaymentRow[], drafts: Record<string, CostDraft>) {
  if (!amountInput(totalText) || rows.length === 0) return null;
  const total = BigInt(totalText);
  if (method === "MANUAL") {
    const result = new Map<string, bigint>();
    let assigned = BigInt(0);
    for (const row of rows) {
      const raw = drafts[row.orderId]?.manualShare ?? "";
      if (!amountInput(raw)) return null;
      const share = BigInt(raw);
      result.set(row.orderId, share);
      assigned += share;
    }
    return assigned === total ? result : null;
  }
  const weights = rows.map(row => method === "EQUAL" ? BigInt(1) : BigInt(row.totalQuantity));
  const totalWeight = weights.reduce((sum, weight) => sum + weight, BigInt(0));
  if (totalWeight === BigInt(0)) return null;
  const result = new Map<string, bigint>();
  let assigned = BigInt(0);
  rows.forEach((row, index) => {
    const share = total * weights[index] / totalWeight;
    result.set(row.orderId, share);
    assigned += share;
  });
  let remainder = total - assigned;
  for (let index = 0; remainder > BigInt(0); index++, remainder--) {
    const row = rows[index % rows.length];
    result.set(row.orderId, (result.get(row.orderId) ?? BigInt(0)) + BigInt(1));
  }
  return result;
}

function initialDrafts(rows: SecondPaymentRow[]) {
  return Object.fromEntries(rows.map(row => [row.orderId, {
    domesticFee: String(row.domesticFee),
    adjustments: row.adjustments.map(adjustment => ({
      label: adjustment.label, amount: String(adjustment.amount), description: adjustment.description ?? "",
    })),
    manualShare: String(row.internationalShare),
  }]));
}

export function HostInboundAndPayments({ groupId, mode = "all" }: { groupId: string; mode?: "all" | "inbound" | "payments" }) {
  const [data, setData] = useState<HostSecondPayments | null>(null);
  const [drafts, setDrafts] = useState<Record<string, CostDraft>>({});
  const [internationalTotal, setInternationalTotal] = useState("");
  const [method, setMethod] = useState<AllocationMethod>("EQUAL");
  const [paymentHours, setPaymentHours] = useState("72");
  const [correctionReason, setCorrectionReason] = useState("");
  const [filter, setFilter] = useState<PaymentFilter>("PENDING");
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState("");
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");
  const [retry, setRetry] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    setLoading(true);
    setError("");
    fetch(`${backendUrl}/api/me/group-buys/${encodeURIComponent(groupId)}/second-payments`, {
      credentials: "include", cache: "no-store", signal: controller.signal,
    }).then(async response => {
      if (!response.ok) {
        if (response.status === 401) throw new Error("로그인 후 물류 정보를 확인해 주세요.");
        if (response.status === 403) throw new Error("이 공구의 공구장만 물류와 2차금을 관리할 수 있습니다.");
        throw new Error("물류 정보를 불러오지 못했습니다. 서버 상태를 확인해 주세요.");
      }
      return response.json() as Promise<HostSecondPayments>;
    }).then(value => {
      if (controller.signal.aborted) return;
      setData(value);
      setDrafts(current => ({ ...initialDrafts(value.payments), ...current }));
      if (value.internationalTotal !== null) setInternationalTotal(String(value.internationalTotal));
      if (value.allocationMethod) setMethod(value.allocationMethod);
    }).catch(failure => {
      if (!controller.signal.aborted) setError(failure instanceof Error ? failure.message : "물류 정보를 불러오지 못했습니다.");
    }).finally(() => {
      if (!controller.signal.aborted) setLoading(false);
    });
    return () => controller.abort();
  }, [groupId, retry]);

  const rows = data?.payments ?? EMPTY_ROWS;
  const settlementRows = useMemo(() => rows.filter(row => row.billingEligible), [rows]);
  const shares = useMemo(() => splitInternationalFee(internationalTotal, method, settlementRows, drafts), [internationalTotal, method, settlementRows, drafts]);
  const allRecipientsReady = settlementRows.length > 0
    && settlementRows.length === (data?.eligibleParticipants ?? 0)
    && settlementRows.every(row => row.eligible);
  const costsValid = settlementRows.every(row => {
    const draft = drafts[row.orderId];
    return !!draft && amountInput(draft.domesticFee) && draft.adjustments.length <= 50
      && draft.adjustments.every(adjustment => {
        const empty = !adjustment.label.trim() && !adjustment.amount.trim() && !adjustment.description.trim();
        return empty || !!adjustment.label.trim() && amountInput(adjustment.amount);
      });
  });
  const visibleRows = rows.filter(row => !filter
    || (filter === "OVERDUE" ? row.overdue : row.status === filter));
  const prioritizedRows = [...visibleRows].sort((left, right) =>
    Number(right.status === "PENDING") - Number(left.status === "PENDING"));

  function changeDraft(orderId: string, change: Partial<CostDraft>) {
    setDrafts(current => ({
      ...current,
      [orderId]: { ...(current[orderId] ?? { domesticFee: "0", adjustments: [], manualShare: "0" }), ...change },
    }));
  }

  async function mutate(path: string, body: unknown, message: string, busyKey = "main") {
    if (busy) return;
    setBusy(busyKey);
    setError("");
    setSuccess("");
    try {
      const response = await backendMutation(path, {
        method: path.endsWith("/logistics") ? "PATCH" : "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(body),
      });
      if (!response.ok) {
        const problem = await response.json().catch(() => null) as { detail?: string } | null;
        throw new Error(problem?.detail || (response.status === 403
          ? "이 공구의 공구장만 변경할 수 있습니다."
          : "입고 또는 정산 조건을 충족하지 못했습니다. 최신 상태를 새로고침해 주세요."));
      }
      setSuccess(message);
      setRetry(value => value + 1);
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : "요청을 처리하지 못했습니다.");
    } finally {
      setBusy("");
    }
  }

  function publish() {
    if (!data || !shares || !allRecipientsReady || busy) return;
    if (!/^\d{1,3}$/.test(paymentHours) || Number(paymentHours) < 1 || Number(paymentHours) > 168) {
      setError("입금 기한은 1~168시간으로 입력해 주세요.");
      return;
    }
    if (data.currentBatchId && !correctionReason.trim()) {
      setError("기존 2차금 안내를 정정하려면 사유를 입력해 주세요.");
      return;
    }
    const orderCosts = settlementRows.map(row => {
      const draft = drafts[row.orderId];
      if (!draft || !amountInput(draft.domesticFee) || !costsValid) {
        throw new Error(`${row.participantNickname}님의 배송비와 추가 비용을 확인해 주세요.`);
      }
      const adjustments = draft.adjustments.flatMap(adjustment => {
        if (!adjustment.label.trim() && !adjustment.amount.trim() && !adjustment.description.trim()) return [];
        return [{
          label: adjustment.label.trim(),
          amount: Number(adjustment.amount),
          description: adjustment.description.trim() || null,
        }];
      });
      return { orderId: row.orderId, domesticFee: Number(draft.domesticFee), adjustments };
    });
    const manualAllocations = method === "MANUAL"
      ? settlementRows.map(row => ({ orderId: row.orderId, amount: Number(drafts[row.orderId].manualShare) }))
      : null;
    if (BigInt(internationalTotal) === BigInt(0) && orderCosts.every(cost => cost.domesticFee === 0 && cost.adjustments.every(adjustment => adjustment.amount === 0))
      && !window.confirm("모든 대상의 2차금이 0원으로 확정됩니다. 참여자에게 추가 입금이 필요 없음을 안내하시겠습니까?")) return;
    void mutate(`/api/me/group-buys/${encodeURIComponent(groupId)}/second-payments`, {
      internationalTotal: Number(internationalTotal),
      allocationMethod: method,
      manualAllocations,
      orderCosts,
      paymentHours: Number(paymentHours),
      correctionReason: data.currentBatchId ? correctionReason.trim() : null,
    }, data.currentBatchId ? "정정된 2차금 안내를 저장했습니다." : "2차금 안내를 저장했습니다.");
  }

  const nextStatus = data ? logisticsNext[data.logistics.status] : undefined;
  return <section aria-labelledby="inbound-management-title" className="mb-7 rounded-2xl border border-neutral-200 bg-neutral-50 p-4 sm:p-6">
    <h2 id="inbound-management-title" className="text-lg font-semibold">국내 입고 및 2차금 관리</h2>
    <p className="mt-1 text-sm text-neutral-600">1차금 입금 확인된 주문의 물류 단계와 수령 정보를 관리합니다. 정산 금액과 계좌는 공구장이 직접 확인·입력합니다.</p>
    {success && <p role="status" className="mt-4 rounded-lg bg-secondary p-3 text-sm text-secondary-foreground">{success}</p>}
    {error && <p role="alert" className="mt-4 rounded-lg bg-red-50 p-3 text-sm text-red-800">{error}</p>}
    {loading ? <p role="status" className="mt-4 rounded-xl border bg-white p-6 text-center text-sm">물류 정보를 불러오는 중입니다.</p>
      : data ? <>
        {mode !== "payments" && <div className="mt-4 rounded-xl border bg-white p-4">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div><p className="text-xs text-neutral-500">현재 공구 상태</p><p className="mt-1 font-semibold">{logisticsLabels[data.logistics.status]}</p>
              {data.logistics.arrivedAt && <p className="mt-1 text-xs text-neutral-500">입고 확인 · {formatDate(data.logistics.arrivedAt)}</p>}</div>
            {nextStatus && <button type="button" disabled={!!busy} onClick={() => {
              if (nextStatus === "ARRIVED" && !window.confirm("상품이 국내에 실제 입고된 것을 확인했습니까?")) return;
              void mutate(`/api/me/group-buys/${encodeURIComponent(groupId)}/logistics`, { status: nextStatus },
                `${logisticsLabels[nextStatus]} 상태로 변경했습니다.`, "logistics");
            }} className="rounded-lg bg-black px-4 py-2 text-sm font-semibold text-white disabled:bg-neutral-400">
              {busy === "logistics" ? "저장 중..." : `${logisticsLabels[nextStatus]} 처리`}
            </button>}
          </div>
          <ol className="mt-4 grid gap-2 text-xs sm:grid-cols-4">{Object.entries(logisticsLabels).map(([status, label], index) => (
            <li key={status} className={`rounded-lg border p-3 ${index <= Object.keys(logisticsLabels).indexOf(data.logistics.status) ? "border-neutral-800 bg-neutral-50 font-semibold" : "text-neutral-500"}`}>{label}</li>
          ))}</ol>
        </div>}
        {mode !== "inbound" && data.logistics.status === "ARRIVED" && <>
          <div className="mt-5 rounded-xl border bg-white p-4">
            <h3 className="font-semibold">입금 확인 현황</h3>
            <nav aria-label="2차금 입금 상태 필터" className="mt-3 flex flex-wrap gap-2">
              {([["", "전체"], ["PENDING", "입금 대기"], ["OVERDUE", "기한 초과"], ["CONFIRMED", "입금 확인"], ["NO_PAYMENT", "0원"]] as const).map(([value, label]) =>
                <button key={value} type="button" aria-pressed={filter === value} onClick={() => setFilter(value)}
                  className={`rounded-full border px-3 py-2 text-xs ${filter === value ? "border-black bg-black text-white" : "bg-white"}`}>
                  {label} {rows.filter(row => !value || (value === "OVERDUE" ? row.overdue : row.status === value)).length}
                </button>)}
            </nav>
            {prioritizedRows.length === 0 ? <p className="mt-4 text-sm text-neutral-600">해당 상태의 2차금 안내가 없습니다.</p>
              : <ul className="mt-3 divide-y">{prioritizedRows.map(row => <li key={row.orderId} className="flex flex-wrap items-center justify-between gap-3 py-3 text-sm">
                <div><p className="font-medium">{row.participantNickname || "참여자"} · {row.status ? statusLabels[row.status] : "정산 전"}{row.overdue ? " · 기한 초과" : ""}</p>
                  <p className="mt-1 text-xs text-neutral-600">{row.status ? `${won(row.totalAmount)} · ${row.paymentDeadline ? `기한 ${formatDate(row.paymentDeadline)}` : ""}` : "아직 2차금이 확정되지 않았습니다."}</p>
                  {row.paymentReportedAt && row.status === "PENDING" && <p className="mt-1 text-xs text-amber-800">입금 신고 · {formatDate(row.paymentReportedAt)} · 실제 은행 내역 확인 전</p>}
                  {row.status === "CONFIRMED" && row.confirmedAt && <p className="mt-1 text-xs text-neutral-500">확인 · {formatDate(row.confirmedAt)}</p>}
                </div>
                {row.status === "PENDING" && row.billingEligible && <button type="button" disabled={!!busy} onClick={() => {
                  if (!window.confirm("은행 내역에서 이 주문의 실제 2차금 입금을 확인했습니까?")) return;
                  void mutate(`/api/me/orders/${encodeURIComponent(row.orderId)}/second-payment/confirm-payment`, {}, "2차금 입금을 확인했습니다.", row.orderId);
                }} className="rounded-lg bg-black px-3 py-2 text-xs font-semibold text-white disabled:bg-neutral-400">{busy === row.orderId ? "처리 중..." : row.paymentReportedAt ? "입금 확정" : "입금 확인"}</button>}
              </li>)}</ul>}
          </div>
          <div className="mt-5 rounded-xl border bg-white p-4 sm:p-5">
            <h3 className="font-semibold">{data.currentBatchId ? "2차금 안내 정정" : "2차금 안내 작성"}</h3>
            <p className="mt-1 text-xs leading-5 text-neutral-600">대상은 입금 확인 및 환불 가능 상태를 기준으로 계산됩니다. 참여자별 국제 배송비 합계는 입력한 총액과 같아야 합니다.</p>
            <div className="mt-4 grid gap-3 sm:grid-cols-3">
              <label className="grid gap-1 text-xs font-medium">국제배송비 총액 (원)
                <input inputMode="numeric" value={internationalTotal} onChange={event => setInternationalTotal(event.target.value.trim())} className="h-11 border px-3 text-sm font-normal" />
              </label>
              <label className="grid gap-1 text-xs font-medium">분담 방식
                <select value={method} onChange={event => setMethod(event.target.value as AllocationMethod)} className="h-11 border bg-white px-3 text-sm font-normal">
                  <option value="EQUAL">균등 분담</option><option value="QUANTITY_WEIGHTED">주문 수량 비례</option><option value="MANUAL">수동 분담</option>
                </select>
              </label>
              <label className="grid gap-1 text-xs font-medium">입금 기한 (시간)
                <input type="number" min={1} max={168} value={paymentHours} onChange={event => setPaymentHours(event.target.value)} className="h-11 border px-3 text-sm font-normal" />
              </label>
            </div>
            {data.currentBatchId && <label className="mt-3 grid gap-1 text-xs font-medium">정정 사유
              <input maxLength={500} value={correctionReason} onChange={event => setCorrectionReason(event.target.value)} className="h-11 border px-3 text-sm font-normal" />
            </label>}
            <p className="mt-3 text-xs text-neutral-600">현재 정산 대상 {data.eligibleParticipants}명 · {method === "EQUAL" ? "균등 분담" : method === "QUANTITY_WEIGHTED" ? "주문 수량 비례" : "참여자별 직접 입력"}</p>
            {!allRecipientsReady && <p role="alert" className="mt-3 rounded-lg bg-amber-50 p-3 text-sm text-amber-900">모든 정산 대상자가 배송 방법과 수령 정보를 제출해야 2차금을 안내할 수 있습니다.</p>}
            {rows.length === 0 ? <p className="mt-3 text-sm text-neutral-600">현재 2차금 정산 대상이 없습니다.</p>
              : <ul className="mt-4 space-y-3">{rows.map(row => {
                const draft = drafts[row.orderId] ?? { domesticFee: "0", adjustments: [], manualShare: "0" };
                const share = shares?.get(row.orderId);
                const extraAmount = draft.adjustments.reduce((total, adjustment) =>
                  total + (amountInput(adjustment.amount) ? Number(adjustment.amount) : 0), 0);
                const domesticFee = amountInput(draft.domesticFee) ? Number(draft.domesticFee) : 0;
                const total = share === undefined ? null : Number(share) + domesticFee + extraAmount;
                return <li key={row.orderId} className="rounded-lg border p-3">
                  <div className="flex flex-wrap items-start justify-between gap-2">
                    <div className="min-w-0"><p className="font-medium">{row.participantNickname || "참여자"} · {row.totalQuantity}개</p><p className="mt-1 break-all font-mono text-[11px] text-neutral-500">{row.orderId}</p>
                      {row.eligible && <p className="mt-2 text-xs text-neutral-600">{row.deliveryMethod === "HOME" ? "일반 택배" : row.deliveryMethod === "CU_HALF" ? "CU 알뜰택배" : "GS25 반값택배"} · {row.recipientName} · {row.recipientPhone}</p>}
                      {row.eligible && <p className="text-xs text-neutral-600">{row.deliveryMethod === "HOME" ? `(${row.postalCode}) ${row.addressLine1} ${row.addressLine2 ?? ""}` : `${row.storeName} · ${row.storeAddress}`}</p>}
                    </div>
                    {row.status && <span className="rounded-full bg-neutral-100 px-3 py-1 text-xs">{row.overdue ? "기한 초과" : statusLabels[row.status]}</span>}
                  </div>
                  {!row.billingEligible
                    ? <p className="mt-2 text-xs text-neutral-600">{row.exclusionReason ?? "현재 정산 대상에서 제외되었습니다."}</p>
                    : !row.eligible && <p className="mt-2 text-xs text-amber-800">수령 정보 미제출</p>}
                  {row.status === "CONFIRMED" && <p className="mt-2 text-xs text-muted-foreground">이미 입금 확인된 금액은 정정 배치에서도 변경할 수 없습니다.</p>}
                  <div className="mt-3 grid gap-2 sm:grid-cols-2 lg:grid-cols-4">
                    {method === "MANUAL" && <label className="grid gap-1 text-xs">국제배송비 분담액
                      <input disabled={!row.billingEligible || row.status === "CONFIRMED" || row.status === "NO_PAYMENT"} inputMode="numeric" value={draft.manualShare} onChange={event => changeDraft(row.orderId, { manualShare: event.target.value.trim() })} className="h-10 border px-2 text-sm disabled:bg-neutral-100" />
                    </label>}
                    <label className="grid gap-1 text-xs">국내배송비
                      <input disabled={!row.billingEligible || row.status === "CONFIRMED" || row.status === "NO_PAYMENT"} inputMode="numeric" value={draft.domesticFee} onChange={event => changeDraft(row.orderId, { domesticFee: event.target.value.trim() })} className="h-10 border px-2 text-sm disabled:bg-neutral-100" />
                    </label>
                  </div>
                  <div className="mt-3 space-y-2">
                    {draft.adjustments.map((adjustment, index) => <div key={`${row.orderId}-adjustment-${index}`} className="grid gap-2 rounded-lg bg-neutral-50 p-2 sm:grid-cols-2">
                      <label className="grid gap-1 text-xs">추가 비용 항목
                        <input disabled={!row.billingEligible || row.status === "CONFIRMED" || row.status === "NO_PAYMENT"} maxLength={100} value={adjustment.label} onChange={event => {
                          const next = [...draft.adjustments]; next[index] = { ...adjustment, label: event.target.value };
                          changeDraft(row.orderId, { adjustments: next });
                        }} placeholder="예: 포장비" className="h-10 border bg-white px-2 text-sm" />
                      </label>
                      <label className="grid gap-1 text-xs">추가 금액
                        <input disabled={!row.billingEligible || row.status === "CONFIRMED" || row.status === "NO_PAYMENT"} inputMode="numeric" value={adjustment.amount} onChange={event => {
                          const next = [...draft.adjustments]; next[index] = { ...adjustment, amount: event.target.value.trim() };
                          changeDraft(row.orderId, { adjustments: next });
                        }} className="h-10 border bg-white px-2 text-sm" />
                      </label>
                      <label className="grid gap-1 text-xs sm:col-span-2">설명 (선택)
                        <input disabled={!row.billingEligible || row.status === "CONFIRMED" || row.status === "NO_PAYMENT"} maxLength={500} value={adjustment.description} onChange={event => {
                          const next = [...draft.adjustments]; next[index] = { ...adjustment, description: event.target.value };
                          changeDraft(row.orderId, { adjustments: next });
                        }} className="h-10 border bg-white px-2 text-sm" />
                      </label>
                      <button type="button" disabled={!row.billingEligible || row.status === "CONFIRMED" || row.status === "NO_PAYMENT"} onClick={() => changeDraft(row.orderId, {
                        adjustments: draft.adjustments.filter((_, itemIndex) => itemIndex !== index),
                      })} className="justify-self-start text-xs underline disabled:opacity-50">항목 삭제</button>
                    </div>)}
                    <button type="button" disabled={!row.billingEligible || row.status === "CONFIRMED" || row.status === "NO_PAYMENT" || draft.adjustments.length >= 50} onClick={() => changeDraft(row.orderId, {
                      adjustments: [...draft.adjustments, { label: "", amount: "", description: "" }],
                    })} className="rounded-lg border px-3 py-2 text-xs disabled:opacity-50">추가 비용 항목 추가</button>
                  </div>
                  <p className="mt-3 text-right text-sm font-semibold">예상 2차금 · {total === null ? "국제배송비 분담을 확인해 주세요." : won(total)}</p>
                </li>;
              })}</ul>}
            {data.currentBatchId && <p className="mt-3 text-xs leading-5 text-neutral-600">정정 전 안내와 입금 이력은 보존됩니다. 수정된 금액은 새로운 안내 배치로 저장됩니다.</p>}
            <button type="button" disabled={!!busy || settlementRows.length === 0 || !allRecipientsReady || !shares || !costsValid || !amountInput(internationalTotal)}
              onClick={() => {
                try { publish(); } catch (failure) { setError(failure instanceof Error ? failure.message : "정산 입력을 확인해 주세요."); }
              }}
              className="mt-4 w-full rounded-lg bg-black px-4 py-3 text-sm font-semibold text-white disabled:bg-neutral-400">
              {busy === "main" ? "저장 중..." : data.currentBatchId ? "정정 안내 저장" : "2차금 확정 및 안내"}
            </button>
          </div>
        </>}
      </> : <div className="mt-4 rounded-xl border bg-white p-5"><p className="text-sm text-neutral-600">물류 정보를 표시할 수 없습니다.</p><button type="button" onClick={() => setRetry(value => value + 1)} className="mt-3 rounded-lg border px-4 py-2 text-sm">다시 불러오기</button></div>}
  </section>;
}

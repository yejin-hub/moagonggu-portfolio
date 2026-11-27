"use client";

import { type FormEvent, useCallback, useEffect, useState } from "react";
import { PostcodeSearch } from "@/components/PostcodeSearch";
import { backendMutation, backendUrl } from "@/lib/backend-auth";
import { formatDate, type DeliveryMethod, type ParticipantSecondPayment, type RecipientInformation } from "@/lib/group-buy-api";

type RecipientForm = {
  deliveryMethod: DeliveryMethod;
  recipientName: string;
  recipientPhone: string;
  postalCode: string;
  addressLine1: string;
  addressLine2: string;
  storeName: string;
  storeAddress: string;
  storeId: string;
};

const initialForm: RecipientForm = {
  deliveryMethod: "HOME", recipientName: "", recipientPhone: "", postalCode: "",
  addressLine1: "", addressLine2: "", storeName: "", storeAddress: "", storeId: "",
};

const logisticsLabels = {
  NOT_STARTED: "해외 주문 전",
  EXTERNAL_ORDERED: "해외 주문 완료",
  INTERNATIONAL_SHIPPING: "국제 배송 중",
  ARRIVED: "국내 입고 완료",
};

const formatWon = (amount: number) => `${amount.toLocaleString("ko-KR")}원`;

function formFromRecipient(recipient: RecipientInformation | null): RecipientForm {
  return {
    deliveryMethod: recipient?.deliveryMethod ?? "HOME",
    recipientName: recipient?.recipientName ?? "",
    recipientPhone: recipient?.recipientPhone ?? "",
    postalCode: recipient?.postalCode ?? "",
    addressLine1: recipient?.addressLine1 ?? "",
    addressLine2: recipient?.addressLine2 ?? "",
    storeName: recipient?.storeName ?? "",
    storeAddress: recipient?.storeAddress ?? "",
    storeId: recipient?.storeId ?? "",
  };
}

export function ParticipantSecondPayment({ orderId }: { orderId: string }) {
  const [data, setData] = useState<ParticipantSecondPayment | null>(null);
  const [form, setForm] = useState<RecipientForm>(initialForm);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");
  const [copyMessage, setCopyMessage] = useState("");
  const [retry, setRetry] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    setLoading(true);
    setError("");
    fetch(`${backendUrl}/api/me/orders/${encodeURIComponent(orderId)}/second-payment`, {
      credentials: "include", cache: "no-store", signal: controller.signal,
    }).then(async response => {
      if (!response.ok) {
        if (response.status === 401) throw new Error("로그인 세션이 만료되었습니다.");
        throw new Error(response.status === 404 ? "주문을 찾을 수 없습니다." : "입고·2차금 정보를 불러오지 못했습니다.");
      }
      return response.json() as Promise<ParticipantSecondPayment>;
    }).then(value => {
      if (controller.signal.aborted) return;
      setData(value);
      setForm(formFromRecipient(value.recipient));
    }).catch(failure => {
      if (!controller.signal.aborted) setError(failure instanceof Error ? failure.message : "입고 정보를 불러오지 못했습니다.");
    }).finally(() => {
      if (!controller.signal.aborted) setLoading(false);
    });
    return () => controller.abort();
  }, [orderId, retry]);

  const selectAddress = useCallback((postalCode: string, addressLine1: string) => {
    setForm(current => ({ ...current, postalCode, addressLine1, addressLine2: "" }));
  }, []);

  async function submitRecipient(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (saving || !data || data.logistics.status !== "ARRIVED" || data.payment) return;
    setSaving(true);
    setError("");
    setSuccess("");
    const common = { recipientName: form.recipientName.trim(), recipientPhone: form.recipientPhone.trim() };
    const destination = form.deliveryMethod === "HOME"
      ? {
        postalCode: form.postalCode.trim(), addressLine1: form.addressLine1.trim(),
        addressLine2: form.addressLine2.trim() || null, storeName: null, storeAddress: null, storeId: null,
      }
      : {
        postalCode: null, addressLine1: null, addressLine2: null,
        storeName: form.storeName.trim(), storeAddress: form.storeAddress.trim(), storeId: form.storeId.trim() || null,
      };
    try {
      const response = await backendMutation(`/api/me/orders/${encodeURIComponent(orderId)}/recipient`, {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ deliveryMethod: form.deliveryMethod, ...common, ...destination }),
      });
      if (!response.ok) {
        const problem = await response.json().catch(() => null) as { detail?: string } | null;
        throw new Error(problem?.detail || (response.status === 403
          ? "로그인 권한을 확인할 수 없습니다."
          : "입고 상태 또는 배송 정보가 변경되었습니다. 새로고침 후 확인해 주세요."));
      }
      setSuccess("수령 정보가 저장되었습니다.");
      setRetry(value => value + 1);
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : "수령 정보를 저장하지 못했습니다.");
    } finally {
      setSaving(false);
    }
  }

  async function copyAccount(account: string | null) {
    if (!account) return;
    try {
      await navigator.clipboard.writeText(account);
      setCopyMessage("계좌번호를 복사했습니다.");
    } catch {
      setCopyMessage("복사하지 못했습니다. 계좌번호를 직접 선택해 주세요.");
    }
  }

  const payment = data?.payment;
  const paymentDue = payment?.status === "PENDING";
  const paymentPanel = payment && <div className="mt-4 rounded-lg border p-4">
    <div className="flex flex-wrap items-center justify-between gap-2">
      <h3 className="font-semibold">2차금 안내</h3>
      <span className="rounded-full bg-neutral-100 px-3 py-1 text-xs">{payment.status === "NO_PAYMENT" ? "추가 입금 없음" : payment.status === "CONFIRMED" ? "입금 확인" : payment.overdue ? "입금 기한 초과" : "입금 대기"}</span>
    </div>
    <dl className="mt-3 grid gap-2 text-sm sm:grid-cols-2">
      <div><dt className="text-xs text-neutral-500">국제배송비 분담</dt><dd>{formatWon(payment.internationalShare)}</dd></div>
      <div><dt className="text-xs text-neutral-500">국내배송비</dt><dd>{formatWon(payment.domesticFee)}</dd></div>
      <div><dt className="text-xs text-neutral-500">추가 비용</dt><dd>{formatWon(payment.additionalFee)}</dd></div>
      <div><dt className="text-xs text-neutral-500">입금 금액</dt><dd className="font-semibold">{formatWon(payment.totalAmount)}</dd></div>
    </dl>
    {payment.adjustments.length > 0 && <ul className="mt-3 space-y-1 border-t pt-3 text-xs text-neutral-600">
      {payment.adjustments.map((adjustment, index) => <li key={`${adjustment.label}-${index}`}>{adjustment.label} · {formatWon(adjustment.amount)}{adjustment.description ? ` · ${adjustment.description}` : ""}</li>)}
    </ul>}
    {payment.status === "PENDING" && <div className="mt-4 border-t pt-3 text-sm">
      <p>{payment.bankName} · {payment.bankAccount} · 예금주 {payment.bankHolder}</p>
      {payment.paymentDeadline && <p className="mt-1 text-xs text-neutral-600">입금 기한 · {formatDate(payment.paymentDeadline)}</p>}
      <button type="button" disabled={!payment.bankAccount} onClick={() => void copyAccount(payment.bankAccount)}
        className="mt-3 rounded-lg border px-3 py-2 text-xs disabled:opacity-50">계좌번호 복사</button>
      {copyMessage && <p role="status" className="mt-2 text-xs text-neutral-600">{copyMessage}</p>}
      {payment.paymentReportedAt
        ? <p role="status" className="mt-3 rounded-lg bg-amber-50 p-3 text-xs text-amber-900">
            입금 신고됨 · {formatDate(payment.paymentReportedAt)} · 공구장의 실제 확인을 기다리고 있습니다.
          </p>
        : <button type="button" disabled={saving} onClick={() => void reportPayment()}
            className="mt-3 w-full rounded-lg bg-black px-4 py-3 text-sm font-semibold text-white disabled:bg-neutral-400">
            {saving ? "처리 중..." : "입금했어요"}
          </button>}
      <p className="mt-2 text-xs text-neutral-500">버튼은 입금 신고만 기록합니다. 실제 은행 입금 확인은 공구장이 별도로 진행합니다.</p>
    </div>}
    {payment.status === "NO_PAYMENT" && <p className="mt-3 text-sm text-neutral-600">정산 금액이 0원으로 확정되어 추가 입금이 필요하지 않습니다.</p>}
    {payment.status === "CONFIRMED" && payment.confirmedAt && <p className="mt-3 text-xs text-neutral-600">입금 확인 · {formatDate(payment.confirmedAt)}</p>}
  </div>;

  async function reportPayment() {
    if (!payment || payment.status !== "PENDING" || payment.paymentReportedAt || saving) return;
    setSaving(true);
    setError("");
    setSuccess("");
    try {
      const response = await backendMutation(`/api/me/orders/${encodeURIComponent(orderId)}/second-payment/report`, {});
      if (!response.ok) {
        const problem = await response.json().catch(() => null) as { detail?: string } | null;
        throw new Error(problem?.detail || "입금 신고를 저장하지 못했습니다. 상태를 새로고침해 주세요.");
      }
      setSuccess("입금 신고를 전달했습니다. 공구장이 실제 입금 내역을 확인한 뒤 확정합니다.");
      setRetry(value => value + 1);
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : "입금 신고를 저장하지 못했습니다.");
    } finally {
      setSaving(false);
    }
  }

  return <details open={loading || (!data && !!error) || paymentDue} className="mt-5 rounded-2xl border border-border bg-card shadow-sm">
    <summary className="cursor-pointer p-4 font-semibold sm:p-6">{paymentDue ? `2차금 입금 · ${formatWon(payment.totalAmount)}` : "국내 입고 · 수령 정보 · 2차금"}</summary>
    <section aria-labelledby="second-payment-title" className="border-t border-border p-4 sm:p-6">
    <p className="text-xs font-semibold text-brand-strong">ORDER JOURNEY</p><h2 id="second-payment-title" className="mt-1 text-lg font-bold">국내 입고 · 수령 정보 · 2차금</h2>
    {error && data && <p role="alert" className="mt-3 text-sm text-red-700">{error}</p>}
    {success && <p role="status" className="mt-3 text-sm text-success">{success}</p>}
    {loading ? <p role="status" className="mt-3 text-sm text-neutral-600">공구 입고 정보를 불러오는 중입니다.</p>
      : error && !data ? <p role="alert" className="mt-3 text-sm text-red-700">{error}</p>
        : data ? <>
          {paymentDue && paymentPanel}
          <ol aria-label="공구 물류 진행" className="mt-4 grid gap-2 text-xs sm:grid-cols-4">
            {Object.entries(logisticsLabels).map(([status, label]) => <li key={status}
              className={`rounded-xl border p-3 ${Object.keys(logisticsLabels).indexOf(status) <= Object.keys(logisticsLabels).indexOf(data.logistics.status) ? "border-primary/40 bg-secondary font-semibold text-brand-strong" : "border-border bg-muted text-muted-foreground"}`}>
              {label}
            </li>)}
          </ol>
          {data.logistics.arrivedAt && <p className="mt-2 text-xs text-neutral-500">국내 입고 확인 · {formatDate(data.logistics.arrivedAt)}</p>}
          {data.logistics.recipientDeadline && <p className="mt-2 rounded-lg bg-amber-50 p-3 text-sm font-semibold">배송지 제출 마감 · {formatDate(data.logistics.recipientDeadline)}</p>}
          {data.logistics.status !== "ARRIVED" && <p className="mt-4 text-sm text-neutral-600">국내 입고가 확인되면 배송 방법과 수령 정보를 입력할 수 있습니다. 2차금 안내 전까지 추가 비용은 확정되지 않습니다.</p>}
          {data.refundBlocked && <p className="mt-4 rounded-lg bg-neutral-100 p-3 text-sm text-neutral-700">환불 요청·검토 중이거나 환불 완료된 주문에는 2차금 입금 안내를 표시하지 않습니다. 기존 환불 안내를 확인해 주세요.</p>}
          {data.orderStatus !== "CONFIRMED" && !data.refundBlocked && <p className="mt-4 rounded-lg bg-neutral-100 p-3 text-sm text-neutral-700">취소된 주문에는 수령 정보 제출과 2차금 안내를 표시하지 않습니다. 기존 주문 상태 안내를 확인해 주세요.</p>}
          {data.logistics.status === "ARRIVED" && data.orderStatus === "CONFIRMED" && !payment && !data.refundBlocked && data.recipientSubmissionAllowed !== false && <form onSubmit={submitRecipient} className="mt-5 rounded-2xl border border-primary/15 bg-primary/5 p-4 sm:p-5">
            <p className="text-sm font-bold">수령 방법 및 정보</p><p className="mt-1 text-xs text-muted-foreground">2차금 확정 전에 실제 수령할 배송지를 제출해 주세요.</p>
            <label className="mt-3 grid gap-1 text-xs font-medium">배송 방법
              <select value={form.deliveryMethod} onChange={event => setForm(current => ({ ...current, deliveryMethod: event.target.value as DeliveryMethod }))}
                className="h-11 rounded-lg border border-input bg-card px-3 text-sm focus-visible:border-primary focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring/25">
                <option value="HOME">일반 택배</option><option value="CU_HALF">CU 알뜰택배</option><option value="GS_HALF">GS25 반값택배</option>
              </select>
            </label>
            <div className="mt-3 grid gap-3 sm:grid-cols-2">
              <label className="grid gap-1 text-xs font-medium">받는 분
                <input required maxLength={80} value={form.recipientName} onChange={event => setForm(current => ({ ...current, recipientName: event.target.value }))}
                  className="h-11 border px-3 text-sm font-normal" autoComplete="name" />
              </label>
              <label className="grid gap-1 text-xs font-medium">연락처
                <input required type="tel" maxLength={32} value={form.recipientPhone} onChange={event => setForm(current => ({ ...current, recipientPhone: event.target.value }))}
                  className="h-11 border px-3 text-sm font-normal" autoComplete="tel" />
              </label>
            </div>
            {form.deliveryMethod === "HOME" ? <div className="mt-3 grid gap-3">
              <div className="flex flex-wrap items-end gap-3">
                <label className="grid gap-1 text-xs font-medium">우편번호
                  <input readOnly value={form.postalCode} className="h-10 w-28 border bg-neutral-50 px-3 text-sm font-normal" autoComplete="postal-code" />
                </label>
                <PostcodeSearch onSelect={selectAddress} />
              </div>
              <label className="grid gap-1 text-xs font-medium">도로명 주소
                <input readOnly required value={form.addressLine1} className="h-11 border bg-neutral-50 px-3 text-sm font-normal" autoComplete="address-line1" />
              </label>
              <label className="grid gap-1 text-xs font-medium">상세 주소 (선택)
                <input maxLength={255} value={form.addressLine2} onChange={event => setForm(current => ({ ...current, addressLine2: event.target.value }))}
                  className="h-11 border px-3 text-sm font-normal" autoComplete="address-line2" />
              </label>
            </div> : <div className="mt-3 grid gap-3">
              <div className="rounded-lg border border-primary/20 bg-card p-3 sm:p-4">
                <p className="text-sm font-semibold">공식 사이트에서 수령 지점 확인</p>
                <p className="mt-1 text-xs leading-5 text-muted-foreground">
                  공식 사이트에서 점포를 확인하고, {form.deliveryMethod === "CU_HALF" ? "CU 알뜰택배" : "GS25 반값택배"} 수령이 가능한 지점인지 직접 확인해 주세요.
                  점포명과 주소를 확인한 뒤 아래에 입력해 주세요. 이 주문서에서는 점포 정보나 수령 가능 여부를 자동 검증하지 않습니다.
                </p>
                <a
                  href={form.deliveryMethod === "CU_HALF"
                    ? "https://cu.bgfretail.com/store/list.do?category=store"
                    : "https://www.cvsnet.co.kr/main/index.do"}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="mt-3 inline-flex min-h-11 w-full items-center justify-center rounded-lg border border-primary/30 bg-secondary px-4 py-2 text-sm font-semibold text-brand-strong hover:bg-primary/10 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring sm:w-fit"
                >
                  {form.deliveryMethod === "CU_HALF" ? "CU 공식 매장 검색 열기" : "GS Postbox 공식 사이트 열기"}
                </a>
              </div>
              <label className="grid gap-1 text-xs font-medium">편의점 점포명
                <input required maxLength={120} value={form.storeName} onChange={event => setForm(current => ({ ...current, storeName: event.target.value }))}
                  placeholder={form.deliveryMethod === "CU_HALF" ? "CU 점포명" : "GS25 점포명"} className="h-11 border px-3 text-sm font-normal" />
              </label>
              <label className="grid gap-1 text-xs font-medium">점포 주소
                <input required maxLength={255} value={form.storeAddress} onChange={event => setForm(current => ({ ...current, storeAddress: event.target.value }))}
                  className="h-11 border px-3 text-sm font-normal" />
              </label>
              <label className="grid gap-1 text-xs font-medium">점포 코드 (선택)
                <input maxLength={100} value={form.storeId} onChange={event => setForm(current => ({ ...current, storeId: event.target.value }))}
                  className="h-11 border px-3 text-sm font-normal" />
              </label>
            </div>}
            {error && <p role="alert" className="mt-3 text-sm text-red-700">{error}</p>}
            {success && <p role="status" className="mt-3 text-sm text-success">{success}</p>}
            <button type="submit" disabled={saving} className="mt-4 min-h-11 w-full rounded-lg bg-primary px-4 py-3 text-sm font-semibold text-primary-foreground hover:bg-[#69BFC4] disabled:opacity-50">
              {saving ? "저장 중..." : data.recipient ? "수령 정보 수정" : "수령 정보 저장"}
            </button>
            <p className="mt-2 text-xs text-neutral-500">2차금 안내가 확정된 뒤에는 직접 수정할 수 없습니다. 공구장에게 정정을 요청해 주세요.</p>
          </form>}
          {data.logistics.status === "ARRIVED" && data.recipientSubmissionAllowed === false && !data.recipient && <p className="mt-4 rounded-lg bg-amber-50 p-3 text-sm">배송지 제출 기한이 지났습니다. 공구장에게 개별 제출 허용을 요청해 주세요.</p>}
          {data.recipient && (data.logistics.status !== "ARRIVED" || payment) && <div className="mt-4 rounded-lg bg-neutral-50 p-3 text-sm">
            <p className="font-medium">{data.recipient.deliveryMethod === "HOME" ? "일반 택배" : data.recipient.deliveryMethod === "CU_HALF" ? "CU 알뜰택배" : "GS25 반값택배"} · {data.recipient.recipientName}</p>
            <p className="mt-1 text-neutral-600">{data.recipient.recipientPhone}</p>
            {data.recipient.deliveryMethod === "HOME"
              ? <p className="text-neutral-600">({data.recipient.postalCode}) {data.recipient.addressLine1} {data.recipient.addressLine2}</p>
              : <p className="text-neutral-600">{data.recipient.storeName} · {data.recipient.storeAddress}</p>}
          </div>}
          {!paymentDue && payment ? paymentPanel : !payment && data.logistics.status === "ARRIVED" && data.recipient && <p className="mt-4 text-sm text-neutral-600">수령 정보 제출이 완료되었습니다. 공구장이 정산을 확정하면 이곳에 2차금 안내가 표시됩니다.</p>}
        </> : null}
    </section>
  </details>;
}

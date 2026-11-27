"use client";

import Image from "next/image";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { ArrowLeft, ImagePlus, Plus, Trash2, X } from "lucide-react";
import SiteHeader from "@/components/SiteHeader";
import { backendUrl, getMemberSession, updateGroupBuy, type UpdateGroupBuyRequest } from "@/lib/backend-auth";
import { cancelPreviewCleanup, createPreviewUrl, releasePreviewUrl, schedulePreviewCleanup, uploadGroupImage } from "@/lib/group-buy-preview";
import type { GroupDetail } from "@/lib/group-buy-api";
import { CategorySelector } from "@/components/CategorySelector";

type EditableProduct = {
  id?: string;
  name: string;
  description: string;
  price: string;
  quantity: string;
  slotCode: string;
  image: string | null;
  originalImage: string | null;
};

const inputClass = "mt-1.5 h-10 w-full border border-[#e5e5e5] px-3 text-sm outline-none focus:border-[#111111] disabled:bg-neutral-50 disabled:text-neutral-500";
const labelClass = "block text-xs font-semibold";

function koreaInput(value: string) {
  return new Date(new Date(value).getTime() + 9 * 60 * 60 * 1000).toISOString().slice(0, 16);
}

function toUtc(value: string) {
  const date = new Date(`${value}+09:00`);
  if (!Number.isFinite(date.getTime())) throw new Error("모집 기간을 확인해 주세요.");
  return date.toISOString();
}

function formatError(status: number) {
  if (status === 401) return "로그인 세션이 만료되었습니다. 다시 로그인해 주세요.";
  if (status === 403) return "공구장 권한 또는 요청 보안 토큰을 확인해 주세요.";
  if (status === 404) return "공구를 찾을 수 없습니다. 이미 삭제되었을 수 있습니다.";
  if (status === 409) return "최신 주문·모집 상태를 확인해 주세요. 주문이 있는 공구는 총재고 증가와 종료 연장만 가능하며 시작 시각은 변경할 수 없습니다.";
  if (status === 400) return "입력값 또는 이미지 정보를 확인해 주세요.";
  return "공구 수정에 실패했습니다. 잠시 후 다시 시도해 주세요.";
}

export function GroupBuyEditForm({ id }: { id: string }) {
  const router = useRouter();
  const [detail, setDetail] = useState<GroupDetail | null>(null);
  const [title, setTitle] = useState("");
  const [description, setDescription] = useState("");
  const [purchaseType, setPurchaseType] = useState<"DOMESTIC" | "OVERSEAS" | "">("");
  const [purchaseCountry, setPurchaseCountry] = useState("");
  const [starts, setStarts] = useState("");
  const [ends, setEnds] = useState("");
  const [cover, setCover] = useState<string | null>(null);
  const [originalCover, setOriginalCover] = useState<string | null>(null);
  const [items, setItems] = useState<EditableProduct[]>([]);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  const [policy, setPolicy] = useState<{ inventoryOnly: boolean; canExtendRecruitment: boolean } | null>(null);
  const [categoryId,setCategoryId]=useState("");
  const submitting = useRef(false);
  const nextId = useRef(0);

  useEffect(() => {
    cancelPreviewCleanup();
    let active = true;
    async function load() {
      try {
        const session = await getMemberSession();
        if (!session.authenticated) {
          router.replace(`/auth/login?returnTo=${encodeURIComponent(`/group-buys/${id}/edit`)}`);
          return;
        }
        const response = await fetch(`${backendUrl}/api/group-buys/${encodeURIComponent(id)}`, {
          credentials: "include",
          cache: "no-store",
        });
        if (!response.ok) throw new Error(formatError(response.status));
        const value = await response.json() as GroupDetail;
        const policyResponse = await fetch(`${backendUrl}/api/me/group-buys/${encodeURIComponent(id)}/edit-policy`, { credentials: "include", cache: "no-store" });
        if (!policyResponse.ok) throw new Error(formatError(policyResponse.status));
        const editPolicy = await policyResponse.json();
        if (!active) return;
        setPolicy(editPolicy);
        setDetail(value);
        setCategoryId(value.groupBuy.categoryId||"");
        setTitle(value.groupBuy.title);
        setDescription(value.groupBuy.description || "");
        setPurchaseType(value.groupBuy.purchaseType || "");
        setPurchaseCountry(value.groupBuy.purchaseCountry || "");
        setStarts(koreaInput(value.groupBuy.recruitmentStartsAt));
        setEnds(koreaInput(value.groupBuy.recruitmentEndsAt));
        setCover(value.groupBuy.coverImageUrl || null);
        setOriginalCover(value.groupBuy.coverImageUrl || null);
        setItems(value.products.map(product => ({
          id: product.id,
          name: product.name,
          description: product.description || "",
          price: String(product.unitPrice),
          quantity: String(product.stockQuantity),
          slotCode: product.slotCode || "",
          image: product.imageUrl || null,
          originalImage: product.imageUrl || null,
        })));
        nextId.current = value.products.length;
      } catch (loadError) {
        if (active) setError(loadError instanceof Error ? loadError.message : "공구 정보를 불러오지 못했습니다.");
      } finally {
        if (active) setLoading(false);
      }
    }
    void load();
    return () => {
      active = false;
      schedulePreviewCleanup();
    };
  }, [id, router]);

  function setProduct(idOrKey: string, update: (item: EditableProduct) => EditableProduct) {
    setItems(current => current.map((item, index) => (item.id || `new-${index}`) === idOrKey ? update(item) : item));
  }

  function addProduct() {
    setItems(current => [...current, {
      name: "", description: "", price: "", quantity: "1", slotCode: "",
      image: null, originalImage: null,
    }]);
  }

  async function save() {
    if (submitting.current || !detail) return;
    setError("");
    submitting.current = true;
    setSaving(true);
    try {
      const titleValue = title.trim();
      if (!titleValue || titleValue.length > 200) throw new Error("공구 제목은 1~200자로 입력해 주세요.");
      const country = purchaseCountry.trim();
      if (purchaseType === "OVERSEAS" && (!country || country.length > 100)) {
        throw new Error("해외직구 구매 국가는 1~100자로 입력해 주세요.");
      }
      const start = detail.groupBuy.recruitmentStartsAt;
      const end = ends === koreaInput(detail.groupBuy.recruitmentEndsAt) ? detail.groupBuy.recruitmentEndsAt : toUtc(ends);
      if (Date.parse(end) <= Date.parse(start) || (end !== detail.groupBuy.recruitmentEndsAt &&
          (Date.parse(end) <= Date.now() || Date.parse(end) <= Date.parse(detail.groupBuy.recruitmentEndsAt)))) {
        throw new Error("모집 종료 시각은 기존 종료보다 늦은 미래 시각으로만 연장할 수 있습니다.");
      }
      if (!items.length || items.length > 100) throw new Error("상품은 1~100개여야 합니다.");
      for (const item of items) {
        if (!item.name.trim() || item.name.trim().length > 200) throw new Error("상품 이름은 1~200자로 입력해 주세요.");
        if (!/^\d{1,10}(\.\d{1,2})?$/.test(item.price)) throw new Error("가격은 0 이상, 소수 둘째 자리까지 입력해 주세요.");
        const quantity = Number(item.quantity);
        if (!Number.isInteger(quantity) || quantity < 1 || quantity > 2147483647) {
          throw new Error("수량은 1~2147483647 사이의 정수로 입력해 주세요.");
        }
        if (detail.groupBuy.type === "ORDER" && item.slotCode.trim()) {
          throw new Error("주문형 공구 상품에는 슬롯 코드를 입력할 수 없습니다.");
        }
      }

      const body: UpdateGroupBuyRequest = {
        categoryId,
        title: titleValue,
        description,
        type: detail.groupBuy.type,
        recruitmentStartsAt: start,
        recruitmentEndsAt: end,
        removeCoverImage: originalCover !== null && cover === null,
        products: [],
      };
      if (purchaseType) {
        body.purchaseType = purchaseType;
        body.purchaseCountry = purchaseType === "OVERSEAS" ? country : null;
      }
      if (cover?.startsWith("blob:")) {
        const uploaded = await uploadGroupImage(cover);
        if (uploaded) body.coverImageId = uploaded.id;
      }
      body.products = [];
      for (const item of items) {
        const product: UpdateGroupBuyRequest["products"][number] = {
          ...(item.id ? { id: item.id } : {}),
          name: item.name.trim(),
          description: item.description,
          unitPrice: item.price,
          stockQuantity: Number(item.quantity),
          ...(item.slotCode.trim() ? { slotCode: item.slotCode.trim() } : {}),
          removeImage: item.originalImage !== null && item.image === null,
        };
        if (item.image?.startsWith("blob:")) {
          const uploaded = await uploadGroupImage(item.image);
          if (uploaded) product.imageId = uploaded.id;
        }
        body.products.push(product);
      }
      const response = await updateGroupBuy(id, body);
      if (!response.ok) throw new Error(formatError(response.status));
      router.replace(`/group-buys/${id}`);
      router.refresh();
    } catch (saveError) {
      setError(saveError instanceof Error ? saveError.message : "수정 중 연결 오류가 발생했습니다.");
    } finally {
      submitting.current = false;
      setSaving(false);
    }
  }

  return (
    <main className="min-h-screen bg-white text-[#111111]">
      <SiteHeader active="mypage" />
      <div className="mx-auto max-w-[900px] px-4 pb-16 pt-6 sm:px-6 sm:pt-9">
        <Link href="/mypage#created" className="inline-flex items-center gap-1.5 text-xs text-[#666666] hover:text-black">
          <ArrowLeft size={14} aria-hidden="true" /> 내가 개설한 공구
        </Link>
        <header className="mt-4 border-b border-[#e5e5e5] pb-4">
          <p className="text-xs font-bold tracking-[0.14em]">MANAGE A GROUP BUY</p>
          <h1 className="mt-1 text-2xl font-bold tracking-[-0.04em]">공구 수정</h1>
          <p className="mt-1 text-xs leading-5 text-[#737373]">모집 시작 시각은 고정됩니다. 시간상 마감된 모집 중 공구는 종료일을 연장해 다시 모집할 수 있으며, 재고만 늘리면 종료 시각과 상태는 그대로입니다.</p>
        </header>
        {loading ? <p role="status" className="py-12 text-center text-sm text-[#737373]">공구 정보를 불러오는 중입니다.</p> : null}
        {!loading && error && !detail ? <p role="alert" className="mt-5 border border-[#e5e5e5] p-4 text-sm">{error}</p> : null}
        {detail ? <>
          <aside className="mt-4 border bg-neutral-50 p-4 text-xs leading-6">{policy?.inventoryOnly ? "주문·예약 이력 보호: 총재고 증가와 모집 종료 연장만 가능합니다. 가격·상품명·구성·이미지와 공구 설명은 잠겨 있습니다. 신규 상품 추가와 삭제는 지원하지 않습니다." : "주문이 없는 공구는 상품 정보를 수정할 수 있습니다. 저장 시 새 주문 여부를 서버에서 다시 확인합니다."} 기존 주문의 금액·수량·입금 기한·취소 상태는 변경되지 않습니다. 종료·취소된 공구는 재개하지 않으며 모집 완료(FULL) 공구의 상태도 자동 변경하지 않습니다.</aside>
          <div className="mt-5 grid gap-5">
            <section className="grid gap-4 rounded-xl border border-[#e5e5e5] p-4 sm:grid-cols-2">
              <div className="sm:col-span-2"><CategorySelector value={categoryId} onChange={setCategoryId}/><p className="mt-2 text-xs text-neutral-600">카테고리는 주문 금액·상품 스냅샷을 바꾸지 않습니다.</p></div>
              <label className={labelClass}>구매 방식
                <select className={`${inputClass} bg-white`} value={purchaseType} onChange={event => {
                  const nextType = event.target.value as "DOMESTIC" | "OVERSEAS" | "";
                  setPurchaseType(nextType);
                  if (nextType !== "OVERSEAS") setPurchaseCountry("");
                }}>
                  <option value="" disabled={detail.groupBuy.purchaseType != null}>미지정</option>
                  <option value="DOMESTIC">국내 구매</option>
                  <option value="OVERSEAS">해외직구</option>
                </select>
              </label>
              {purchaseType === "OVERSEAS" ? <label className={labelClass}>구매 국가 <span aria-hidden="true">*</span>
                <input required type="text" maxLength={100} className={inputClass} value={purchaseCountry} onChange={event => setPurchaseCountry(event.target.value)} />
              </label> : null}
              <label className={`${labelClass} sm:col-span-2`}>공구 제목
                <input disabled={policy?.inventoryOnly} className={inputClass} maxLength={200} value={title} onChange={event => setTitle(event.target.value)} />
              </label>
              <label className={labelClass}>모집 시작 · 한국 시간
                <input type="datetime-local" disabled className={inputClass} value={starts} />
              </label>
              <label className={labelClass}>모집 종료 · 한국 시간
                <input type="datetime-local" disabled={!policy?.canExtendRecruitment} min={koreaInput(detail.groupBuy.recruitmentEndsAt)} className={inputClass} value={ends} onChange={event => setEnds(event.target.value)} />
              </label>
              <label className={`${labelClass} sm:col-span-2`}>공구 설명
                <textarea disabled={policy?.inventoryOnly} rows={4} maxLength={10000} className="mt-1.5 w-full border border-[#e5e5e5] px-3 py-2 text-sm" value={description} onChange={event => setDescription(event.target.value)} />
              </label>
              <ImageField disabled={policy?.inventoryOnly} label="대표 이미지" value={cover} onChange={setCover} />
            </section>

            <section className="rounded-xl border border-[#e5e5e5] p-4">
              <div className="flex flex-wrap items-center justify-between gap-3">
                <div><h2 className="text-base font-semibold">상품 구성</h2><p className="mt-1 text-xs text-[#737373]">{policy?.inventoryOnly ? "수정 가능: 총재고 증가 · 잠김: 가격, 이름, 이미지, 구성" : "주문 전 상품 구성·가격·이미지를 수정할 수 있습니다."}</p></div>
                <button type="button" disabled={policy?.inventoryOnly || items.length >= 100 || saving} onClick={addProduct} className="inline-flex items-center gap-1 border border-[#e5e5e5] px-3 py-2 text-xs font-semibold disabled:opacity-50"><Plus size={14} /> 상품 추가</button>
              </div>
              <div className="mt-4 space-y-4">
                {items.map((item, index) => {
                  const key = item.id || `new-${index}`;
                  return <div key={key} className="grid gap-3 border border-[#eeeeee] p-3 sm:grid-cols-2">
                    <label className={labelClass}>상품명
                      <input disabled={policy?.inventoryOnly} className={inputClass} maxLength={200} value={item.name} onChange={event => setProduct(key, current => ({ ...current, name: event.target.value }))} />
                    </label>
                    <label className={labelClass}>가격
                      <input disabled={policy?.inventoryOnly} className={inputClass} type="number" min="0" max="9999999999.99" step="0.01" value={item.price} onChange={event => setProduct(key, current => ({ ...current, price: event.target.value }))} />
                    </label>
                    <label className={labelClass}>총재고 {policy?.inventoryOnly ? "(증가만 가능)" : ""}
                      <input className={inputClass} type="number" min={policy?.inventoryOnly ? detail.products.find(product => product.id === item.id)?.stockQuantity ?? 1 : 1} max="2147483647" step="1" value={item.quantity} onChange={event => setProduct(key, current => ({ ...current, quantity: event.target.value }))} />
                    </label>
                    {detail.groupBuy.type === "SLOT" ? <label className={labelClass}>슬롯 코드
                      <input disabled={policy?.inventoryOnly} className={inputClass} maxLength={80} value={item.slotCode} onChange={event => setProduct(key, current => ({ ...current, slotCode: event.target.value }))} />
                    </label> : null}
                    <label className={`${labelClass} sm:col-span-2`}>상품 설명
                      <textarea disabled={policy?.inventoryOnly} rows={2} maxLength={10000} className="mt-1.5 w-full border border-[#e5e5e5] px-3 py-2 text-sm" value={item.description} onChange={event => setProduct(key, current => ({ ...current, description: event.target.value }))} />
                    </label>
                    <ImageField disabled={policy?.inventoryOnly} label="상품 이미지" value={item.image} onChange={image => setProduct(key, current => ({ ...current, image }))} />
                    <button type="button" disabled={policy?.inventoryOnly || items.length <= 1 || saving} onClick={() => {
                      if (item.image?.startsWith("blob:")) releasePreviewUrl(item.image);
                      setItems(current => current.filter((_, itemIndex) => itemIndex !== index));
                    }} className="inline-flex h-10 items-center justify-center gap-1 self-end border border-[#e5e5e5] px-3 text-xs disabled:opacity-50"><Trash2 size={14} /> 상품 제거</button>
                  </div>;
                })}
              </div>
            </section>
          </div>
          {error ? <p role="alert" className="mt-4 border border-[#e5e5e5] bg-[#fafafa] p-3 text-sm">{error}</p> : null}
          <div className="mt-5 flex flex-wrap justify-end gap-2">
            <Link href={`/group-buys/${id}`} className="inline-flex min-h-11 items-center border border-[#e5e5e5] px-4 text-sm font-semibold">취소</Link>
            <button type="button" disabled={saving || loading || !policy || !["RECRUITING", "FULL"].includes(detail.groupBuy.status)} onClick={() => void save()} className="min-h-11 bg-black px-5 text-sm font-semibold text-white disabled:opacity-50">{saving ? "저장 중…" : "변경 내용 저장"}</button>
          </div>
        </> : null}
      </div>
    </main>
  );
}

function ImageField({ label, value, onChange, disabled = false }: { label: string; value: string | null; onChange: (url: string | null) => void; disabled?: boolean }) {
  const [error, setError] = useState("");
  return <fieldset disabled={disabled} className="min-w-0 sm:col-span-2 disabled:opacity-60">
    <span className={labelClass}>{label}</span>
    <div className="mt-1.5 flex min-h-24 items-center gap-3 border border-dashed border-[#d4d4d4] p-2.5">
      {value ? <Image src={value} alt={`${label} 미리보기`} width={96} height={76} unoptimized className="h-[76px] w-24 shrink-0 object-cover" /> : <span className="flex h-[76px] w-24 shrink-0 items-center justify-center bg-[#f5f5f5] text-[#737373]"><ImagePlus size={22} aria-hidden="true" /></span>}
      <label className="cursor-pointer border border-[#e5e5e5] px-3 py-2 text-xs font-semibold">
        사진 선택
        <input className="sr-only" type="file" accept="image/jpeg,image/png,image/webp" onChange={event => {
          const file = event.currentTarget.files?.[0];
          event.currentTarget.value = "";
          if (!file) return;
          if (!["image/jpeg", "image/png", "image/webp"].includes(file.type)) {
            setError("JPG·PNG·WEBP 형식만 선택할 수 있습니다.");
            return;
          }
          if (file.size > 5 * 1024 * 1024) {
            setError("이미지는 5MB 이하로 선택해 주세요.");
            return;
          }
          if (value?.startsWith("blob:")) releasePreviewUrl(value);
          onChange(createPreviewUrl(file));
          setError("");
        }} />
      </label>
      {value ? <button type="button" onClick={() => { if (value.startsWith("blob:")) releasePreviewUrl(value); onChange(null); }} aria-label={`${label} 제거`} className="ml-auto self-start p-2 text-[#666666]"><X size={16} /></button> : null}
    </div>
    <p className="mt-1 text-[11px] text-[#737373]">JPG·PNG·WEBP, 최대 5MB. 기존 이미지는 새로 선택하지 않으면 유지됩니다.</p>
    {error ? <p role="alert" className="mt-1 text-xs">{error}</p> : null}
  </fieldset>;
}

"use client";

import { ArrowLeft, CircleAlert, Eye, ImagePlus, Plus, Trash2, X } from "lucide-react";
import Image from "next/image";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useId, useRef, useState } from "react";
import SiteHeader from "@/components/SiteHeader";
import { createGroupBuy, getMemberSession } from "@/lib/backend-auth";
import { buildGroupRequest } from "@/lib/group-buy-draft";
import { pendingSubmission, keepSubmission, draftKey } from "@/lib/group-submission";
import { CategorySelector } from "@/components/CategorySelector";
import { loadCategories, resolveCategoryId } from "@/lib/categories";
import {
  clearGroupBuyPreview,
  createPreviewUrl,
  getGroupBuyPreview,
  releasePreviewUrl,
  saveGroupBuyPreview,
  uploadGroupImage, rememberImage, cancelPreviewCleanup, schedulePreviewCleanup,
} from "@/lib/group-buy-preview";

const MAX_IMAGE_SIZE = 5 * 1024 * 1024;
const ALLOWED_IMAGE_TYPES = ["image/jpeg", "image/png", "image/webp"];

type DraftItem = { id: number; name: string; price: string; image: string | null; quantity?: string };

function ImageUploadField({
  label,
  value,
  onChange,
}: {
  label: string;
  value: string | null;
  onChange: (url: string | null) => void;
}) {
  const [error, setError] = useState("");
  const inputId = `image-upload-${useId()}`;

  function selectImage(file: File | undefined, input: HTMLInputElement) {
    input.value = "";
    if (!file) return;

    if (!ALLOWED_IMAGE_TYPES.includes(file.type)) {
      setError("JPG, PNG, WEBP 형식의 이미지만 선택할 수 있습니다.");
      return;
    }
    if (file.size > MAX_IMAGE_SIZE) {
      setError("이미지 파일은 5MB 이하로 선택해 주세요.");
      return;
    }

    releasePreviewUrl(value);
    onChange(createPreviewUrl(file));
    setError("");
  }

  return (
    <div>
      <span className="block text-xs font-semibold">{label}</span>
      <div className="mt-1.5 flex min-h-[92px] items-center gap-3 border border-dashed border-[#d4d4d4] bg-[#ffffff] p-2.5">
        {value ? (
          <Image
            src={value}
            alt={`${label} 미리보기`}
            width={82}
            height={68}
            unoptimized
            className="h-[68px] w-[82px] shrink-0 object-cover"
          />
        ) : (
          <div className="flex h-[68px] w-[82px] shrink-0 items-center justify-center bg-[#f5f5f5] text-[#737373]">
            <ImagePlus size={21} strokeWidth={1.5} aria-hidden="true" />
          </div>
        )}
        <div className="min-w-0 flex-1">
          <label
            htmlFor={inputId}
            className="inline-flex cursor-pointer items-center border border-[#e5e5e5] bg-white px-2.5 py-1.5 text-xs font-semibold hover:border-[#111111] hover:text-[#111111]"
          >
            사진 선택
          </label>
          <input
            id={inputId}
            type="file"
            accept="image/jpeg,image/png,image/webp"
            className="sr-only"
            onChange={(event) => selectImage(event.currentTarget.files?.[0], event.currentTarget)}
          />
          <p className="mt-1 text-[9px] leading-4 text-[#737373]">JPG, PNG, WEBP · 최대 5MB</p>
          {error ? <p role="alert" className="mt-1 text-xs text-[#333333]">{error}</p> : null}
        </div>
        {value ? (
          <button
            type="button"
            onClick={() => {
              releasePreviewUrl(value);
              onChange(null);
              setError("");
            }}
            aria-label={`${label} 삭제`}
            className="self-start p-1 text-[#737373] hover:text-[#111111]"
          >
            <X size={15} aria-hidden="true" />
          </button>
        ) : null}
      </div>
    </div>
  );
}

export default function NewGroupBuyPage() {
  const router = useRouter();
  const [title, setTitle] = useState("");
  const [category, setCategory] = useState("");
  const [description, setDescription] = useState("");
  const [purchaseType, setPurchaseType] = useState<"DOMESTIC" | "OVERSEAS">("DOMESTIC");
  const [purchaseCountry, setPurchaseCountry] = useState("");
  const [bankName, setBankName] = useState("");
  const [accountNumber, setAccountNumber] = useState("");
  const [accountHolder, setAccountHolder] = useState("");
  const [starts, setStarts] = useState("");
  const [ends, setEnds] = useState("");
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  const submitting = useRef(false);
  const [coverImage, setCoverImage] = useState<string | null>(null);
  const [items, setItems] = useState<DraftItem[]>([
    { id: 1, name: "", price: "", image: null },
  ]);
  const nextItemId = useRef(2);
  const preservePreview = useRef(false);

  useEffect(() => {
    cancelPreviewCleanup();
    let active = true;
    void getMemberSession().then(session => {
    if (!active) return;
    const saved = getGroupBuyPreview();
    if (saved) {
      const purchasePreview = saved as typeof saved & { purchaseType?: "DOMESTIC" | "OVERSEAS"; purchaseCountry?: string };
      setPurchaseType(purchasePreview.purchaseType === "OVERSEAS" ? "OVERSEAS" : "DOMESTIC");
      setPurchaseCountry(purchasePreview.purchaseCountry || "");
      setTitle(saved.title);
      setCategory(saved.category);
      setDescription(saved.description);
      setCoverImage(saved.coverImage);
      setItems(saved.items);
      setStarts(saved.starts || ""); setEnds(saved.ends || "");
      nextItemId.current = Math.max(0, ...saved.items.map((item) => item.id)) + 1;
    } else {
      const pending = session.user ? pendingSubmission(session.user.id) : null;
      if (pending?.request?.products) {
        const request = pending.request;
        setPurchaseType(request.purchaseType === "OVERSEAS" ? "OVERSEAS" : "DOMESTIC");
        setPurchaseCountry(request.purchaseCountry || "");
        setCategory(request.categoryId || "");
        const koreaInput = (date: string) => new Date(new Date(date).getTime() + 9 * 3600000).toISOString().slice(0,16);
        setTitle(request.title); setDescription(request.description || "");
        setStarts(koreaInput(request.recruitmentStartsAt)); setEnds(koreaInput(request.recruitmentEndsAt));
        setCoverImage(pending.coverUrl || null);
        if (pending.coverUrl && request.coverImageId) rememberImage(pending.coverUrl, request.coverImageId);
        setItems(request.products.map((p, index) => {
          const image = pending.productUrls[index] || null;
          if (image && p.imageId) rememberImage(image, p.imageId);
          return { id: index + 1, name: p.name, price: p.unitPrice, quantity: String(p.stockQuantity), image };
        }));
        nextItemId.current = request.products.length + 1;
      }
    }
    }).catch(() => { if (active) setError("등록 초안을 불러오지 못했습니다. 새로고침해 주세요."); });
    return () => {
      active = false;
      if (!preservePreview.current) schedulePreviewCleanup();
    };
  }, []);

  function openPreview() {
    preservePreview.current = true;
    const preview = {
      title,
      category,
      description,
      purchaseType,
      purchaseCountry,
      coverImage,
      items,
      starts, ends,
    };
    saveGroupBuyPreview(preview);
    router.push("/group-buys/preview");
  }

  async function submit() {
    if (submitting.current) return;
    setError("");
    let completed = false;
    try {
      const body = buildGroupRequest(title, description, starts, ends, items);
      const country = purchaseCountry.trim();
      if (purchaseType === "OVERSEAS" && (!country || country.length > 100)) {
        throw new Error("해외직구 구매 국가는 1~100자로 입력해 주세요.");
      }
      body.purchaseType = purchaseType;
      body.purchaseCountry = purchaseType === "OVERSEAS" ? country : null;
      const name = bankName.trim();
      const number = accountNumber.trim();
      const holder = accountHolder.trim();
      if (!name || name.length > 80 || !holder || holder.length > 80
        || !/^[0-9 -]{6,64}$/.test(number) || number.replace(/[^0-9]/g, "").length < 6) {
        throw new Error("은행명, 계좌번호, 예금주를 확인해 주세요.");
      }
      body.bankName = name;
      body.accountNumber = number;
      body.accountHolder = holder;
      if (category) body.categoryId=resolveCategoryId(category,await loadCategories());
      submitting.current = true; setSaving(true);
      const session = await getMemberSession();
      if (!session.authenticated || !session.user) { router.replace("/auth/login?returnTo=%2Fgroup-buys%2Fnew"); return; }
      const cover = await uploadGroupImage(coverImage);
      const productImages: ({ id: string; url: string } | undefined)[] = [];
      for (const item of items) productImages.push(await uploadGroupImage(item.image));
      if (cover) body.coverImageId = cover.id;
      body.products.forEach((product, index) => { if (productImages[index]) product.imageId = productImages[index]!.id; });
      const request = keepSubmission(session.user.id, body, cover?.url, productImages.map(image => image?.url));
      const response = await createGroupBuy(request);
      if (!response.ok) {
        if (response.status === 401) { router.replace("/auth/login?returnTo=%2Fgroup-buys%2Fnew"); return; }
        if (response.status === 409) {
          const problem: { detail?: unknown } | null = await response.json().catch(() => null);
          if (problem?.detail === "Submission key already used for different content"
            || problem?.detail === "Submission key belongs to a deleted group buy") {
            throw new Error("이전에 공동구매가 생성되었을 수 있습니다. 내 공구 목록에서 생성 여부를 확인한 뒤 다시 시도해 주세요.");
          }
        }
        throw new Error(response.status === 403 ? "인증 또는 보안 토큰이 유효하지 않습니다. 새로고침 후 다시 시도해 주세요." : "공구 등록에 실패했습니다. 입력값을 확인한 후 다시 시도해 주세요.");
      }
      const created: { groupBuy: { id: string } } = await response.json();
      try { sessionStorage.setItem("moagonggu:created", created.groupBuy.id); } catch { /* Notification storage must not block successful navigation. */ }
      clearGroupBuyPreview();
      completed = true;
      router.replace(`/group-buys/${created.groupBuy.id}`);
    } catch (e) { setError(e instanceof Error ? e.message : "등록 중 연결 오류가 발생했습니다."); }
    finally { if (!completed) { submitting.current = false; setSaving(false); } }
  }

  return (
    <main className="min-h-screen bg-[#ffffff] text-[#111111]">
      <SiteHeader active="mypage" />
      <div className="mx-auto max-w-[960px] px-4 pb-16 pt-6 sm:px-6 sm:pt-9">
        <Link href="/mypage" className="inline-flex items-center gap-1.5 text-xs font-medium text-[#666666] hover:text-[#111111]">
          <ArrowLeft size={14} aria-hidden="true" /> 마이페이지
        </Link>
        <div className="mt-4 border-b border-[#e5e5e5] pb-4">
          <p className="text-xs font-bold tracking-[0.14em] text-[#111111]">CREATE A GROUP BUY</p>
          <h1 className="mt-1 text-[25px] font-bold tracking-[-0.05em]">새 공구 만들기</h1>
          <p className="mt-1 text-xs text-[#737373]">공구 정보를 입력하고 상품별 가격과 사진을 미리 확인할 수 있습니다.</p>
        </div>

        <div className="mt-4 flex gap-2 border border-[#e5e5e5] bg-white p-3 text-xs leading-5 text-[#666666]">
          <CircleAlert className="mt-0.5 shrink-0 text-[#111111]" size={15} aria-hidden="true" />
          <p>공구·상품·카테고리와 이미지를 저장합니다. 실제 송금은 자동으로 진행하지 않습니다.</p>
        </div>
        <button type="button" disabled={saving} className="mt-4 text-xs underline underline-offset-4" onClick={() => {
          sessionStorage.removeItem(draftKey); clearGroupBuyPreview();
          setTitle(""); setDescription(""); setCategory(""); setStarts(""); setEnds("");
          setPurchaseType("DOMESTIC"); setPurchaseCountry("");
          setBankName(""); setAccountNumber(""); setAccountHolder("");
          setCoverImage(null); setItems([{ id: 1, name: "", price: "", image: null }]); nextItemId.current = 2; setError("");
        }}>입력을 비우고 새 등록 시작</button>

        <form onSubmit={(event) => { event.preventDefault(); void submit(); }} className="mt-4 grid gap-3 lg:grid-cols-[1fr_300px]">
          <fieldset disabled={saving} className="contents">
          <div className="space-y-3">
            <section className="rounded-2xl border border-[#e5e5e5] bg-white p-6 sm:p-5" aria-labelledby="group-info-heading">
              <h2 id="group-info-heading" className="text-lg font-semibold">01. 공구 기본 정보</h2>
              <div className="mt-3 grid gap-3 sm:grid-cols-2">
                <label className="block text-xs font-semibold sm:col-span-2">
                  공구 제목
                  <input
                    value={title}
                    onChange={(event) => setTitle(event.target.value)}
                    type="text"
                    required maxLength={200}
                    placeholder="상품명과 모집 내용을 입력하세요"
                    className="mt-1.5 h-10 w-full border border-[#e5e5e5] px-3 text-xs font-normal outline-none focus:border-[#111111]"
                  />
                </label>
                <div className="sm:col-span-2"><CategorySelector value={category} onChange={setCategory} /></div>
                <label className="block text-xs font-semibold">
                  구매 방식 <span aria-hidden="true">*</span>
                  <select
                    required
                    value={purchaseType}
                    onChange={(event) => {
                      const nextType = event.target.value as "DOMESTIC" | "OVERSEAS";
                      setPurchaseType(nextType);
                      if (nextType === "DOMESTIC") setPurchaseCountry("");
                    }}
                    className="mt-1.5 h-10 w-full border border-[#e5e5e5] bg-white px-3 text-xs font-normal outline-none focus:border-[#111111]"
                  >
                    <option value="DOMESTIC">국내 구매</option>
                    <option value="OVERSEAS">해외직구</option>
                  </select>
                </label>
                {purchaseType === "OVERSEAS" && (
                  <label className="block text-xs font-semibold">
                    구매 국가 <span aria-hidden="true">*</span>
                    <input
                      required
                      type="text"
                      maxLength={100}
                      value={purchaseCountry}
                      onChange={(event) => setPurchaseCountry(event.target.value)}
                      className="mt-1.5 h-10 w-full border border-[#e5e5e5] px-3 text-xs font-normal outline-none focus:border-[#111111]"
                    />
                  </label>
                )}
                <label className="block text-xs font-semibold">모집 시작 · 한국 시간<input required type="datetime-local" value={starts} onChange={e => setStarts(e.target.value)} className="mt-1.5 w-full border px-3" /></label>
                <label className="block text-xs font-semibold">모집 종료 · 한국 시간<input required type="datetime-local" value={ends} onChange={e => setEnds(e.target.value)} className="mt-1.5 w-full border px-3" /></label>
                <div className="sm:col-span-2">
                  <ImageUploadField label="대표 이미지" value={coverImage} onChange={setCoverImage} />
                  <p className="mt-1 text-xs leading-5 text-[#737373]">JPG·PNG·정적 WEBP, 파일당 최대 5MB. 실제 등록 시 서버를 통해 저장합니다.</p>
                </div>
                <label className="block text-xs font-semibold sm:col-span-2">
                  공구 설명
                  <textarea
                    rows={3}
                    value={description}
                    onChange={(event) => setDescription(event.target.value)}
                    placeholder="구매 조건, 유의 사항을 입력하세요."
                    className="mt-1.5 w-full resize-y border border-[#e5e5e5] px-3 py-2 text-xs font-normal outline-none focus:border-[#111111]"
                  />
                </label>
              </div>
            </section>

            <section className="rounded-2xl border border-[#e5e5e5] bg-white p-6 sm:p-5" aria-labelledby="bank-heading">
              <h2 id="bank-heading" className="text-lg font-semibold">입금계좌 정보</h2>
              <div className="mt-3 grid gap-3 sm:grid-cols-2">
                <label className="block text-xs font-semibold">
                  은행명 <span aria-hidden="true">*</span>
                  <input required type="text" maxLength={80} value={bankName} onChange={(event) => setBankName(event.target.value)} className="mt-1.5 h-10 w-full border border-[#e5e5e5] px-3 text-xs font-normal outline-none focus:border-[#111111]" />
                </label>
                <label className="block text-xs font-semibold">
                  예금주 <span aria-hidden="true">*</span>
                  <input required type="text" maxLength={80} value={accountHolder} onChange={(event) => setAccountHolder(event.target.value)} className="mt-1.5 h-10 w-full border border-[#e5e5e5] px-3 text-xs font-normal outline-none focus:border-[#111111]" />
                </label>
                <label className="block text-xs font-semibold sm:col-span-2">
                  계좌번호 <span aria-hidden="true">*</span>
                  <input required type="text" inputMode="numeric" pattern="[0-9 -]{6,64}" maxLength={64} value={accountNumber} onChange={(event) => setAccountNumber(event.target.value)} className="mt-1.5 h-10 w-full border border-[#e5e5e5] px-3 text-xs font-normal outline-none focus:border-[#111111]" />
                </label>
              </div>
            </section>

            <section className="rounded-2xl border border-[#e5e5e5] bg-white p-6 sm:p-5" aria-labelledby="items-heading">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div>
                  <h2 id="items-heading" className="text-lg font-semibold">02. 상품과 이미지</h2>
                  <p className="mt-1 text-xs leading-5 text-[#737373]">각 항목마다 이름, 1차금, 사진을 따로 입력할 수 있습니다.</p>
                </div>
                <button
                  type="button"
                  disabled={items.length >= 100}
                  onClick={() => setItems((current) => [...current, { id: nextItemId.current++, name: "", price: "", image: null }])}
                  className="inline-flex items-center gap-1 border border-[#e5e5e5] px-2.5 py-1.5 text-xs font-semibold text-[#111111] hover:border-[#111111]"
                >
                  <Plus size={13} aria-hidden="true" /> 항목 추가
                </button>
              </div>

              <div className="mt-3 space-y-3">
                {items.map((item, index) => (
                  <div key={item.id} className="grid gap-3 border border-[#eeeeee] p-3 sm:grid-cols-[1fr_1fr_auto] sm:items-end">
                    <label className="block text-xs font-semibold">
                      상품 / 캐릭터 이름
                      <input required maxLength={200}
                        type="text"
                        value={item.name}
                        onChange={(event) => setItems((current) => current.map((entry) => entry.id === item.id ? { ...entry, name: event.target.value } : entry))}
                        placeholder={`상품 ${index + 1} 또는 캐릭터 이름`}
                        className="mt-1.5 h-10 w-full border border-[#e5e5e5] px-3 text-xs font-normal outline-none focus:border-[#111111]"
                      />
                    </label>
                    <label className="block text-xs font-semibold">
                      1차금 · 이 상품 가격
                      <span className="relative mt-1.5 block">
                        <input
                          type="number"
                          required step="0.01" max="9999999999.99"
                          min="0"
                          value={item.price}
                          onChange={(event) => setItems((current) => current.map((entry) => entry.id === item.id ? { ...entry, price: event.target.value } : entry))}
                          placeholder="가격 입력"
                          className="h-10 w-full border border-[#e5e5e5] px-3 pr-8 text-xs font-normal outline-none focus:border-[#111111]"
                        />
                        <span className="absolute right-3 top-2.5 text-xs font-normal text-[#737373]">원</span>
                      </span>
                    </label>
                    <label className="block text-xs font-semibold sm:col-span-3">모집 수량
                      <input required type="number" min="1" max="2147483647" step="1" value={item.quantity || ""} onChange={e => setItems(current => current.map(p => p.id === item.id ? { ...p, quantity: e.target.value } : p))} className="mt-1.5 w-full border px-3" />
                    </label>
                    <button
                      type="button"
                      onClick={() => {
                        releasePreviewUrl(item.image);
                        setItems((current) => current.filter((entry) => entry.id !== item.id));
                      }}
                      aria-label={`${item.name || `상품 ${index + 1}`} 삭제`}
                      className="justify-self-end p-2 text-[#737373] hover:text-[#111111]"
                    >
                      <Trash2 size={15} aria-hidden="true" />
                    </button>
                    <div className="sm:col-span-3">
                      <ImageUploadField
                        label="상품 / 캐릭터 이미지"
                        value={item.image}
                        onChange={(image) => setItems((current) => current.map((entry) => entry.id === item.id ? { ...entry, image } : entry))}
                      />
                    </div>
                  </div>
                ))}
                {items.length === 0 ? (
                  <p className="border border-dashed border-[#d4d4d4] px-4 py-6 text-center text-xs text-[#737373]">
                    항목을 추가해 상품별 금액과 사진을 입력해 주세요.
                  </p>
                ) : null}
              </div>
            </section>

            <section className="rounded-2xl border border-[#e5e5e5] bg-white p-6 sm:p-5">
              <h2 className="text-lg font-semibold">03. 배송비 안내</h2>
              <p className="mt-1 text-xs leading-5 text-[#737373]">
                2차금은 실제 배송비 확인 후 별도 정산할 수 있도록 안내합니다. 현재는 계산하거나 청구하지 않습니다.
              </p>
              <div className="mt-3 border-l-2 border-[#111111] bg-[#ffffff] px-3 py-2.5 text-xs leading-5 text-[#666666]">
                배송비와 기타 비용은 미산출 · 실제 청구 및 정산 기능은 제공하지 않습니다.
              </div>
            </section>
          </div>

          <aside className="h-fit rounded-2xl border border-[#e5e5e5] bg-white p-6 lg:sticky lg:top-[74px]">
            <h2 className="text-xs font-bold">개설 전 확인</h2>
            <ul className="mt-3 space-y-2 text-xs leading-5 text-[#666666]">
              <li>· 상품별 금액과 이미지를 각각 입력</li>
              <li>· 분야는 게임·애니·케이팝·기타로 구분</li>
              <li>· 로그인 회원을 총대로 등록</li>
              <li>· 사진은 등록 시 저장, 분야는 미리보기 전용</li>
            </ul>
            <button type="submit" disabled={saving} className="mt-5 w-full bg-black px-4 py-3 text-sm font-semibold text-white">{saving ? "등록 중…" : "공구 등록하기"}</button>
            {error && <p role="alert" className="mt-3 text-sm">{error}</p>}
            <button
              type="button"
              onClick={openPreview}
              className="mt-4 inline-flex w-full items-center justify-center gap-2 bg-[#111111] px-4 py-3 text-xs font-semibold text-white transition hover:bg-[#333333] focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#111111]"
            >
              <Eye size={15} aria-hidden="true" /> 상세 화면 미리보기
            </button>
            <p className="mt-2 text-xs leading-5 text-[#737373]">
              미리보기는 저장하지 않습니다. 실제 등록은 위 등록 버튼을 이용해 주세요.
            </p>
          </aside>
          </fieldset>
        </form>
      </div>
    </main>
  );
}

import type { CreateGroupBuyRequest } from "@/lib/backend-auth";

export type DraftProduct = { name: string; price: string; quantity?: string };
export function buildGroupRequest(title: string, description: string, starts: string, ends: string, products: DraftProduct[], now = Date.now()): CreateGroupBuyRequest {
  if (!title.trim() || title.trim().length > 200) throw new Error("공구 제목은 1~200자로 입력해 주세요.");
  const start = new Date(`${starts}+09:00`), end = new Date(`${ends}+09:00`);
  if (!starts || !ends || !Number.isFinite(start.getTime()) || !Number.isFinite(end.getTime()) || end.getTime() <= now || end <= start) throw new Error("한국 시간 기준 모집 시작·종료를 확인해 주세요. 종료는 시작 이후이며 미래여야 합니다.");
  if (!products.length || products.length > 100) throw new Error("상품은 1~100개 등록할 수 있습니다.");
  return { title: title.trim(), description, type: "ORDER", recruitmentStartsAt: start.toISOString(), recruitmentEndsAt: end.toISOString(), products: products.map(p => {
    if (!p.name.trim() || p.name.trim().length > 200) throw new Error("상품 이름은 1~200자로 입력해 주세요.");
    if (!/^\d{1,10}(\.\d{1,2})?$/.test(p.price) || !Number.isFinite(Number(p.price))) throw new Error("가격은 0 이상, 정수 10자리·소수 2자리 이내로 입력해 주세요.");
    const quantity = Number(p.quantity);
    if (!Number.isInteger(quantity) || quantity < 1 || quantity > 2147483647) throw new Error("수량은 1~2147483647 사이의 정수로 입력해 주세요.");
    return { name: p.name.trim(), unitPrice: p.price, stockQuantity: quantity };
  }) };
}

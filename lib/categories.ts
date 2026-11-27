import { backendUrl } from "@/lib/backend-auth";
export type Category = { id: string; name: string; parentId: string | null; sortOrder: number };
let pending: Promise<Category[]> | null = null;
export function loadCategories(): Promise<Category[]> {
  if (!pending) pending=fetch(`${backendUrl}/api/categories`,{cache:"no-store"}).then(async response=>{if(!response.ok)throw new Error("카테고리를 불러오지 못했습니다.");return response.json();}).catch(error=>{pending=null;throw error;});
  return pending;
}
export function resolveCategoryId(value:string,categories:Category[]) {
  if(!value)return "";
  const legacy:Record<string,string>={"애니":"애니메이션","케이팝":"K-POP"};
  const found=categories.find(category=>category.id===value||category.name===(legacy[value]||value));
  if(!found)throw new Error("이전 분야를 확인하지 못했습니다. 카테고리를 다시 선택해 주세요.");
  return found.id;
}

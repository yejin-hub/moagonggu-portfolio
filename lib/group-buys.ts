export const categories = ["전체", "게임", "애니", "케이팝", "기타"] as const;

export type Category = (typeof categories)[number];

export type GroupBuyItem = {
  id: number;
  name: string;
  price: number;
  image: string | null;
};

export type GroupBuy = {
  id: number;
  title: string;
  category: Exclude<Category, "전체">;
  description: string;
  coverImage: string | null;
  items: GroupBuyItem[];
};

export const groupBuys: GroupBuy[] = [];

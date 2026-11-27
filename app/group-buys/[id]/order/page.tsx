import { OrderCheckout } from "@/components/OrderCheckout";
export const instant = false;

export default async function OrderPage({
  params,
  searchParams,
}: {
  params: Promise<{ id: string }>;
  searchParams: Promise<{ items?: string }>;
}) {
  const [{ id }, query] = await Promise.all([params, searchParams]);
  return <OrderCheckout groupBuyId={id} selection={query.items ?? ""} />;
}

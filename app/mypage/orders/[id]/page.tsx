import { OrderDetails } from "@/components/OrderDetails";
export const instant = false;

export default async function OrderPage({
  params,
  searchParams,
}: {
  params: Promise<{ id: string }>;
  searchParams: Promise<{ completed?: string }>;
}) {
  const [{ id }, query] = await Promise.all([params, searchParams]);
  return <OrderDetails orderId={id} completed={query.completed === "1"} />;
}

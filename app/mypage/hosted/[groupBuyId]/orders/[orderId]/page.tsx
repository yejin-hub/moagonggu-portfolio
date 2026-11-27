import { OrderDetails } from "@/components/OrderDetails";
export default async function Page({params}:{params:Promise<{groupBuyId:string;orderId:string}>}) {const {groupBuyId,orderId}=await params;return <OrderDetails orderId={orderId} hostGroupId={groupBuyId} completed={false}/>;}

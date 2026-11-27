import { RequireMember } from "@/components/RequireMember";
import { Suspense } from "react";
import Loading from "./loading";
export default function Layout({ children }: { children: React.ReactNode }) {
  return <Suspense fallback={<Loading />}><RequireMember>{children}</RequireMember></Suspense>;
}

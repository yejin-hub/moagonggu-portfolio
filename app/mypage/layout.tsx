import { RequireMember } from "@/components/RequireMember";
export default function Layout({ children }: { children: React.ReactNode }) {
  return <RequireMember>{children}</RequireMember>;
}

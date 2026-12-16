import type { Metadata } from "next";
import "./globals.css";

export const metadata: Metadata = {
  title: "MY CYBER | إدارة مركز الألعاب",
  description: "نظام ذكي لإدارة وتشغيل محلات البلايستيشن ومراكز الألعاب.",
  manifest: "/manifest.webmanifest"
};

export default function RootLayout({ children }: Readonly<{ children: React.ReactNode }>) {
  return (
    <html lang="ar" dir="rtl">
      <body>{children}</body>
    </html>
  );
}
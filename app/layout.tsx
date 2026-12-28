import type { Metadata, Viewport } from "next";
import "./globals.css";

export const metadata: Metadata = {
  title: "ANISH_OS — Sovereign Control Center",
  description: "Personal Sovereign OS dashboard, cockpit, and Wear OS device controller by Anish Enterprises.",
  applicationName: "ANISH_OS",
  icons: { icon: "/icon.svg" }
};

export const viewport: Viewport = {
  themeColor: "#0F1419",
  colorScheme: "dark"
};

export default function RootLayout({ children }: Readonly<{ children: React.ReactNode }>) {
  return (
    <html lang="en">
      <body>{children}</body>
    </html>
  );
}

import type { Metadata } from 'next';
import { DM_Sans, JetBrains_Mono, Plus_Jakarta_Sans } from 'next/font/google';
import './globals.css';

const plusJakartaSans = Plus_Jakarta_Sans({
  subsets: ['latin'],
  variable: '--font-plus-jakarta',
  display: 'swap',
});

const dmSans = DM_Sans({
  subsets: ['latin'],
  variable: '--font-dm-sans',
  display: 'swap',
});

const jetbrainsMono = JetBrains_Mono({
  subsets: ['latin'],
  variable: '--font-jetbrains-mono',
  display: 'swap',
});

export const metadata: Metadata = {
  title: 'HearthChat Kotlin Studio',
  description: '前后端分离的 Kotlin 家庭私密聊天双 APK 工程与 GitHub Actions 自动打包工作流工作台',
  openGraph: {
    title: 'HearthChat Kotlin Studio',
    description: '前后端分离的 Kotlin 家庭私密聊天双 APK 工程与 GitHub Actions 自动打包工作流工作台',
    type: 'website',
  },
  twitter: {
    card: 'summary_large_image',
    title: 'HearthChat Kotlin Studio',
    description: '前后端分离的 Kotlin 家庭私密聊天双 APK 工程与 GitHub Actions 自动打包工作流工作台',
  },
};

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return (
    <html
      lang="zh-CN"
      className={`${plusJakartaSans.variable} ${dmSans.variable} ${jetbrainsMono.variable}`}
    >
      <body suppressHydrationWarning>{children}</body>
    </html>
  );
}

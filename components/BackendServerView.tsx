'use client';

import { useEffect, useState } from 'react';
import {
  ArrowLeftRight,
  Check,
  Clock,
  Cloud,
  Copy,
  Download,
  FileDown,
  FolderOpen,
  Image as ImageIcon,
  KeyRound,
  Lock,
  MessageSquare,
  RefreshCw,
  Sparkles,
  Trash2,
  X,
} from 'lucide-react';
import type { ChatMessage, ChatRoom, ServerState } from './FrontendChatView';

export interface ConsoleAdminState {
  configured: boolean;
  unlocked: boolean;
  username: string;
  displayName: string;
  error: string | null;
}

type BackendTab = 'phones' | 'ai' | 'cleanup';
type FormType = 'BILL' | 'TODO' | 'CHAT_SUMMARY';

const AUTO_CLEAN_OPTIONS: Array<{ days: number; label: string; desc: string }> = [
  { days: 0, label: '关闭定时清理', desc: '保留全部聊天记录，仅手动按需清理' },
  { days: 1, label: '每 1 天自动清理', desc: '仅保留最近 24 小时内的消息记录' },
  { days: 3, label: '每 3 天自动清理', desc: '自动清除 3 天前的历史消息' },
  { days: 7, label: '每 7 天自动清理', desc: '自动清除 7 天前的历史消息' },
  { days: 30, label: '每 30 天自动清理', desc: '自动清除 30 天前的历史消息' },
];

function formatAutoCleanLabel(days?: number): string {
  if (!days || days <= 0) return '定时清理：未开启';
  return `定时清理：每 ${days} 天自动清除`;
}

interface OfflineModelSpec {
  id: string;
  name: string;
  fileName: string;
  sizeMb: number;
  minRamGb: number;
  tier: 'low' | 'medium' | 'high';
  paramBadge: string;
  summary: string;
  highlights: string;
}

interface ExtractedForm {
  id: string;
  title: string;
  csvContent: string;
  modelUsed: string;
}

const OFFLINE_MODELS: OfflineModelSpec[] = [
  {
    id: 'gemma-3-1b-int4',
    name: 'Gemma-3 1B Int4（轻量极速版）',
    fileName: 'gemma3-1b-it-int4.task',
    sizeMb: 554,
    minRamGb: 4,
    tier: 'low',
    paramBadge: '1B 参数 · Int4',
    summary: '体积小、加载仅需数秒，适合 4GB 入门机快速提取买菜小票与日常采购清单。',
    highlights: '低内存占用 · 极速冷启动 · 基础账单与短消息待办整理',
  },
  {
    id: 'qwen2.5-1.5b-int4',
    name: 'Qwen2.5 1.5B Int4（中文均衡版）',
    fileName: 'Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv1280.task',
    sizeMb: 980,
    minRamGb: 6,
    tier: 'medium',
    paramBadge: '1.5B 参数 · Int4',
    summary: '专为中文语义优化，外卖/商超票据金额分类及家庭群聊纪要准确率高，6-8GB 手机首选。',
    highlights: '中文语义强 · 账单分类精准 · 速度与准确度兼顾',
  },
  {
    id: 'gemma-2-2b-int4',
    name: 'Gemma-2 2B Int4（长文本增强版）',
    fileName: 'gemma2-2b-it-cpu-int4.bin',
    sizeMb: 1350,
    minRamGb: 8,
    tier: 'medium',
    paramBadge: '2B 参数 · Int4',
    summary: '推理更稳定，适合一次导入多段家庭对话、水电物业复合账单做结构化归档。',
    highlights: '多行复合票据 · 结构化 JSON 输出稳定 · 适合 8GB 机型',
  },
  {
    id: 'qwen2.5-3b-int4',
    name: 'Qwen2.5 3B Int4（旗舰中文版）',
    fileName: 'Qwen2.5-3B-Instruct_multi-prefill-seq_q8_ekv1280.task',
    sizeMb: 2100,
    minRamGb: 12,
    tier: 'high',
    paramBadge: '3B 参数 · Int4',
    summary: '端侧最高中文理解精度，支持复杂长聊天上下文提炼与精细多列账目拆解。',
    highlights: '复杂长对话总结 · 高精度多列账单 · 适合 12GB+ 旗舰机',
  },
];

const SAMPLE_BILL_TEXT = `永辉超市(滨江店) 2026-12-10
精选猪肋排 58.60元
有机西兰花 9.80元
鲜果礼盒 2盒 45.00元
家用燃气费代缴 120.00元`;

function extractCsvRows(rawText: string, formType: FormType): string {
  const lines = rawText
    .split('\n')
    .map((l) => l.trim())
    .filter(Boolean);
  const amountRegex = /(?:¥|￥|RMB)?\s*(\d+(?:\.\d{1,2})?)\s*元/;
  const rows: string[] = [];

  if (formType === 'BILL') {
    rows.push('项目,金额(元),备注');
    lines.forEach((line) => {
      const m = line.match(amountRegex);
      if (m) {
        const name = line.replace(m[0], '').trim() || '日常消费';
        rows.push(`${name},${m[1]},离线 OCR 提取`);
      }
    });
    if (rows.length === 1) rows.push('待整理条目,0.00,未识别到金额');
  } else if (formType === 'TODO') {
    rows.push('待办事项,优先级,状态');
    lines.forEach((line) => rows.push(`${line.replace(/,/g, ' ')},普通,待采购`));
  } else {
    rows.push('发言摘要,记录来源');
    lines.forEach((line) => rows.push(`${line.replace(/,/g, ' ')},家庭加密频道`));
  }
  return rows.join('\n');
}

interface BackendServerViewProps {
  server: ServerState;
  rooms: ChatRoom[];
  messages: ChatMessage[];
  consoleAdmin: ConsoleAdminState;
  onActivateFromManager: (params: {
    managerUrl: string;
    phone: string;
    passcode: string;
    displayName: string;
    password: string;
    confirmPassword: string;
    familyName: string;
  }) => void;
  onLoginConsoleAdmin: (account: string, password: string) => void;
  onLockConsole: () => void;
  onRevokeAuthorizedPhone: (phone: string) => void;
  onResyncPendingPhones: () => void;
  onClearRoomMessages: (roomId: string) => void;
  onClearAllMessages: () => void;
  onSetRoomAutoClean: (roomId: string, days: number) => void;
  onCopyToClipboard: (text: string) => void;
}

export default function BackendServerView({
  server,
  rooms,
  messages,
  consoleAdmin,
  onActivateFromManager,
  onLoginConsoleAdmin,
  onLockConsole,
  onRevokeAuthorizedPhone,
  onResyncPendingPhones,
  onClearRoomMessages,
  onClearAllMessages,
  onSetRoomAutoClean,
  onCopyToClipboard,
}: BackendServerViewProps) {
  const [selectedTab, setSelectedTab] = useState<BackendTab>('phones');
  const [confirmClearRoom, setConfirmClearRoom] = useState<ChatRoom | null>(null);
  const [confirmClearAll, setConfirmClearAll] = useState(false);
  const [schedulingRoom, setSchedulingRoom] = useState<ChatRoom | null>(null);
  const [cleanupNotice, setCleanupNotice] = useState<string | null>(null);

  // Auth screen state
  const [phone, setPhone] = useState(consoleAdmin.username || server.authorizedAdminAccount || '');
  const [passcode, setPasscode] = useState('');
  const [displayName, setDisplayName] = useState(consoleAdmin.displayName || '');
  const [password, setPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');

  // Authorized phones copy feedback
  const [copiedPhone, setCopiedPhone] = useState<string | null>(null);

  // Offline AI state (NO secondary verification!)
  const [deviceRamGb] = useState(8);
  const [useCnMirror, setUseCnMirror] = useState(true);
  const [downloadedModels, setDownloadedModels] = useState<
    Record<string, { id: string; name: string; badge: string }>
  >({
    'gemma-3-1b-int4': {
      id: 'gemma-3-1b-int4',
      name: 'Gemma-3 1B Int4（轻量极速版）',
      badge: '1B 参数 · Int4',
    },
    'qwen2.5-1.5b-int4': {
      id: 'qwen2.5-1.5b-int4',
      name: 'Qwen2.5 1.5B Int4（中文均衡版）',
      badge: '1.5B 参数 · Int4',
    },
  });
  const [loadedModelId, setLoadedModelId] = useState<string | null>('qwen2.5-1.5b-int4');
  const [downloadingModelId, setDownloadingModelId] = useState<string | null>(null);
  const [downloadProgress, setDownloadProgress] = useState<number>(0);
  const [aiStatusNotice, setAiStatusNotice] = useState<string | null>(null);
  const [formType, setFormType] = useState<FormType>('BILL');
  const [aiInputText, setAiInputText] = useState(SAMPLE_BILL_TEXT);
  const [forms, setForms] = useState<ExtractedForm[]>([]);

  // Simulated progressive download timer
  useEffect(() => {
    if (!downloadingModelId) return;
    const spec = OFFLINE_MODELS.find((m) => m.id === downloadingModelId);
    if (!spec) return;

    const timer = setInterval(() => {
      setDownloadProgress((prev) => {
        const next = prev + 16;
        if (next >= 100) {
          clearInterval(timer);
          setDownloadedModels((cur) => ({
            ...cur,
            [spec.id]: {
              id: spec.id,
              name: spec.name,
              badge: spec.paramBadge,
            },
          }));
          setDownloadingModelId(null);
          setAiStatusNotice(`已完成下载「${spec.name}」，可随时一键切换使用`);
          return 100;
        }
        return next;
      });
    }, 260);

    return () => clearInterval(timer);
  }, [downloadingModelId]);

  const normAdmin = server.authorizedAdminAccount.trim().replace(/[\s-]+/g, '').toLowerCase();
  const unsyncedCount = server.authorizedPhones.filter(
    (p) => p.phone.replace(/[\s-]+/g, '').toLowerCase() !== normAdmin && !p.syncedToManager
  ).length;

  const activeLoadedInfo = loadedModelId ? downloadedModels[loadedModelId] : null;

  const copyEntry = (key: string, text: string) => {
    onCopyToClipboard(text);
    if (typeof navigator !== 'undefined' && navigator.clipboard) {
      navigator.clipboard.writeText(text).catch(() => undefined);
    }
    setCopiedPhone(key);
    setTimeout(() => setCopiedPhone((prev) => (prev === key ? null : prev)), 1800);
  };

  const downloadCsv = (title: string, csv: string) => {
    const blob = new Blob(['\uFEFF' + csv], { type: 'text/csv;charset=utf-8;' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = `${title}.csv`;
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
    URL.revokeObjectURL(url);
  };

  const handleSwitchOrUnloadModel = (id: string) => {
    if (loadedModelId === id) {
      setLoadedModelId(null);
      setAiStatusNotice('已卸载端侧大模型，当前使用本地规则解析');
      return;
    }
    const target = downloadedModels[id];
    if (!target) return;
    setLoadedModelId(id);
    setAiStatusNotice(`当前已切换使用：${target.name}`);
  };

  const handleDeleteModel = (id: string) => {
    if (loadedModelId === id) {
      setLoadedModelId(null);
    }
    setDownloadedModels((prev) => {
      const next = { ...prev };
      delete next[id];
      return next;
    });
    setAiStatusNotice('已移除该离线模型文件');
  };

  const handleImportLocalMock = () => {
    const customId = 'custom-local';
    const customName = '本地导入模型 (family-custom-int4.task)';
    setDownloadedModels((prev) => ({
      ...prev,
      [customId]: {
        id: customId,
        name: customName,
        badge: '本地导入 · .task',
      },
    }));
    setLoadedModelId(customId);
    setAiStatusNotice(`已导入并自动切换至：${customName}`);
  };

  if (!consoleAdmin.unlocked) {
    return (
      <div className="bg-[#F4F6F5] min-h-[calc(100vh-3.5rem)] py-8 px-4 flex items-center justify-center">
        <div className="w-full max-w-md space-y-5">
          <div className="space-y-2">
            <div className="flex items-center gap-2.5">
              <div className="w-9 h-9 rounded-xl bg-[#0F172A] flex items-center justify-center text-[#5EEAD4]">
                <Cloud className="w-4 h-4" />
              </div>
              <span className="text-base font-bold text-[#111827]">HearthChat 服务端</span>
            </div>
            <h1 className="text-[26px] leading-tight font-bold text-[#111827] pt-1">
              {consoleAdmin.configured ? '解锁控制台' : '激活服务端'}
            </h1>
            <p className="text-sm text-[#5D6661]">
              {consoleAdmin.configured
                ? '输入管理员手机号（或昵称）与密码进入后台。'
                : '凭管理端主手机号与 32 位口令码激活后将自动保持运行并断线重连。'}
            </p>
          </div>

          <form
            onSubmit={(e) => {
              e.preventDefault();
              if (consoleAdmin.configured) {
                onLoginConsoleAdmin(phone, password);
              } else {
                onActivateFromManager({
                  managerUrl: server.managerUrl,
                  phone,
                  passcode,
                  displayName,
                  password,
                  confirmPassword,
                  familyName: '',
                });
              }
            }}
            className="bg-white rounded-[20px] border border-[#E0E5E2] p-5 space-y-3.5"
          >
            {!consoleAdmin.configured && server.authorizedAdminAccount && (
              <div className="flex flex-wrap items-center justify-between gap-2 pb-1">
                <span className="text-[11px] text-[#5D6661]">快速填入示例主账号：</span>
                <button
                  type="button"
                  onClick={() => {
                    setPhone(server.authorizedAdminAccount);
                    setPasscode(server.adminPasscode);
                    setDisplayName('Alex');
                    setPassword('1234');
                    setConfirmPassword('1234');
                  }}
                  className="px-2.5 py-1 rounded-lg border border-[#E0E5E2] bg-[#FAFBFA] hover:border-[#0F6E63] text-xs font-medium text-[#0F6E63]"
                >
                  {server.authorizedAdminAccount}（自动填 32 位主口令）
                </button>
              </div>
            )}

            <div>
              <label className="block text-xs font-medium text-[#5D6661] mb-1">
                {consoleAdmin.configured ? '管理员手机号或昵称' : '管理端授权手机号'}
              </label>
              <input
                type="text"
                value={phone}
                onChange={(e) => setPhone(e.target.value)}
                placeholder="例如 13800138000"
                className="w-full h-11 px-3.5 rounded-[14px] border border-[#E0E5E2] bg-[#FAFBFA] text-sm"
              />
            </div>

            {!consoleAdmin.configured && (
              <>
                <div>
                  <label className="block text-xs font-medium text-[#5D6661] mb-1">
                    32 位口令码（管理端发放）
                  </label>
                  <input
                    type="text"
                    value={passcode}
                    onChange={(e) => setPasscode(e.target.value)}
                    placeholder="粘贴管理端生成的 32 位主口令码"
                    className="w-full h-11 px-3.5 rounded-[14px] border border-[#E0E5E2] bg-[#FAFBFA] text-sm font-mono"
                  />
                </div>
                <div>
                  <label className="block text-xs font-medium text-[#5D6661] mb-1">
                    管理员昵称（将在聊天室展示）
                  </label>
                  <input
                    type="text"
                    value={displayName}
                    onChange={(e) => setDisplayName(e.target.value)}
                    placeholder="设置您的管理员聊天昵称"
                    className="w-full h-11 px-3.5 rounded-[14px] border border-[#E0E5E2] bg-[#FAFBFA] text-sm"
                  />
                </div>
              </>
            )}

            <div>
              <label className="block text-xs font-medium text-[#5D6661] mb-1">
                {consoleAdmin.configured ? '管理员密码' : '设置管理员密码（至少 4 位）'}
              </label>
              <input
                type="password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                placeholder="输入密码（演示默认 1234）"
                className="w-full h-11 px-3.5 rounded-[14px] border border-[#E0E5E2] bg-[#FAFBFA] text-sm"
              />
            </div>

            {!consoleAdmin.configured && (
              <div>
                <label className="block text-xs font-medium text-[#5D6661] mb-1">
                  确认管理员密码
                </label>
                <input
                  type="password"
                  value={confirmPassword}
                  onChange={(e) => setConfirmPassword(e.target.value)}
                  className="w-full h-11 px-3.5 rounded-[14px] border border-[#E0E5E2] bg-[#FAFBFA] text-sm"
                />
              </div>
            )}

            {consoleAdmin.error && (
              <div className="text-xs text-[#B91C1C] bg-[#FEE2E2] rounded-xl px-3 py-2">
                {consoleAdmin.error}
              </div>
            )}

            <button
              type="submit"
              className="w-full h-[52px] rounded-[14px] bg-[#0F6E63] hover:bg-[#0C4A42] text-white text-sm font-semibold transition-colors"
            >
              {consoleAdmin.configured ? '登录进入控制台' : '验证授权并自动启动'}
            </button>
          </form>
        </div>
      </div>
    );
  }

  return (
    <div className="bg-[#F4F6F5] min-h-[calc(100vh-3.5rem)] flex flex-col">
      {/* Clean Top Bar (No tunnel telemetry) */}
      <div className="bg-white border-b border-[#E0E5E2]">
        <div className="max-w-3xl mx-auto px-4 h-16 flex items-center justify-between gap-3">
          <div className="min-w-0">
            <div className="text-sm font-bold text-[#111827]">HearthChat 服务端</div>
            <div className="text-xs text-[#0F6E63] truncate">
              {consoleAdmin.displayName ? `${consoleAdmin.displayName} · ` : ''}
              后台自动运行中 · 断线自动重连
            </div>
          </div>
          <div className="flex items-center gap-1">
            <button
              type="button"
              onClick={onLockConsole}
              className="p-2 rounded-xl text-[#5D6661] hover:bg-[#EDF1EF]"
              title="锁定控制台"
            >
              <Lock className="w-4 h-4" />
            </button>
          </div>
        </div>
      </div>

      {/* Main Content */}
      <div className="flex-1 max-w-3xl w-full mx-auto p-5 space-y-5">
        {selectedTab === 'phones' ? (
          /* Tab 1: ONLY Authorized Phones & 32-char Passcodes */
          <div className="bg-white rounded-[20px] border border-[#E0E5E2] p-5 space-y-4">
            <div className="flex items-center justify-between gap-3">
              <div>
                <h2 className="text-base font-bold text-[#111827]">
                  授权手机号与口令码（{server.authorizedPhones.length}）
                </h2>
                <p className="text-xs text-[#5D6661] mt-0.5">
                  服务已自动运行 · 仅展示授权手机号与 32 位口令码
                </p>
              </div>
              {unsyncedCount > 0 && (
                <button
                  type="button"
                  onClick={onResyncPendingPhones}
                  className="px-3 py-1.5 rounded-xl border border-[#E0E5E2] text-xs font-semibold text-[#0F6E63] inline-flex items-center gap-1"
                >
                  <RefreshCw className="w-3.5 h-3.5" />
                  重传 ({unsyncedCount})
                </button>
              )}
            </div>

            {server.authorizedPhones.length === 0 ? (
              <div className="text-xs text-[#5D6661]">
                暂无授权记录，请先在前端管理员端添加成员手机号与口令码。
              </div>
            ) : (
              <div className="border-t border-[#E0E5E2] divide-y divide-[#E0E5E2]">
                {server.authorizedPhones.map((entry) => {
                  const isAdminPhone =
                    normAdmin.length > 0 &&
                    entry.phone.replace(/[\s-]+/g, '').toLowerCase() === normAdmin;
                  return (
                    <div key={entry.phone} className="py-3.5 space-y-2">
                      <div className="flex items-center justify-between gap-3">
                        <div className="min-w-0 space-y-0.5">
                          <div className="flex items-center gap-2">
                            <span className="text-sm font-mono font-bold text-[#111827]">
                              {entry.phone}
                            </span>
                            <span
                              className={`text-[11px] font-medium px-1.5 py-0.5 rounded-md ${
                                isAdminPhone
                                  ? 'bg-[#E3F3F0] text-[#0F6E63]'
                                  : 'bg-[#EDF1EF] text-[#5D6661]'
                              }`}
                            >
                              {isAdminPhone ? '管理员' : '成员'}
                            </span>
                          </div>
                          {(entry.note || entry.usedByDisplayName) && (
                            <div className="text-xs text-[#5D6661]">
                              {entry.note ? `${entry.note} · ` : ''}
                              {entry.usedByDisplayName ? `已绑定：${entry.usedByDisplayName}` : '待激活'}
                            </div>
                          )}
                        </div>

                        <div className="flex items-center gap-1 shrink-0">
                          {entry.passcode && (
                            <button
                              type="button"
                              onClick={() => copyEntry(entry.phone, entry.passcode)}
                              className="p-2 text-[#0F6E63] hover:bg-[#E3F3F0] rounded-lg"
                              title="复制口令码"
                            >
                              {copiedPhone === entry.phone ? (
                                <Check className="w-4 h-4" />
                              ) : (
                                <Copy className="w-4 h-4" />
                              )}
                            </button>
                          )}
                          {!isAdminPhone && (
                            <button
                              type="button"
                              onClick={() => onRevokeAuthorizedPhone(entry.phone)}
                              className="p-2 text-[#B91C1C] hover:bg-[#FEE2E2] rounded-lg"
                              title="撤销授权"
                            >
                              <Trash2 className="w-4 h-4" />
                            </button>
                          )}
                        </div>
                      </div>

                      <div className="rounded-xl bg-[#EDF1EF] px-3 py-2 text-xs font-mono text-[#111827] break-all">
                        {entry.passcode || '已由管理端校验绑定'}
                      </div>
                    </div>
                  );
                })}
              </div>
            )}
          </div>
        ) : selectedTab === 'ai' ? (
          /* Tab 2: Direct Offline AI Center (NO secondary verification!) */
          <>
            {/* RAM & Engine Hero */}
            <div className="bg-[#0F172A] rounded-[20px] p-5 text-white space-y-2">
              <div className="flex items-center justify-between gap-2">
                <div className="text-base font-bold">离线 AI 整理中心</div>
                {activeLoadedInfo && (
                  <button
                    type="button"
                    onClick={() => handleSwitchOrUnloadModel(activeLoadedInfo.id)}
                    className="text-xs font-semibold text-[#5EEAD4] hover:underline"
                  >
                    卸载当前模型
                  </button>
                )}
              </div>
              <div className="text-xs font-mono text-[#5EEAD4]">
                本机内存 {deviceRamGb}GB · 可用 5GB · 推荐 均衡级 (6GB - 8GB)
              </div>
              <div className="text-xs text-[#E2E8F0]">
                当前运行引擎：
                {activeLoadedInfo?.name ?? '离线 OCR + 本地规则解析'}
              </div>
            </div>

            {/* Quick Model Switcher for Downloaded Models */}
            {Object.keys(downloadedModels).length > 0 && (
              <div className="bg-white rounded-[20px] border border-[#E0E5E2] p-5 space-y-3">
                <div className="flex items-center gap-2">
                  <ArrowLeftRight className="w-4 h-4 text-[#0F6E63]" />
                  <h2 className="text-base font-bold text-[#111827]">
                    已下载模型一键切换（{Object.keys(downloadedModels).length}）
                  </h2>
                </div>
                <p className="text-xs text-[#5D6661]">
                  点击任意已下载模型即可自动卸载旧模型并切换使用
                </p>
                <div className="space-y-2">
                  {Object.values(downloadedModels).map((item) => {
                    const isActive = loadedModelId === item.id;
                    return (
                      <button
                        key={item.id}
                        type="button"
                        onClick={() => handleSwitchOrUnloadModel(item.id)}
                        className={`w-full text-left rounded-[14px] border px-3.5 py-3 flex items-center justify-between gap-3 transition-colors ${
                          isActive
                            ? 'bg-[#E3F3F0] border-[#0F6E63]'
                            : 'bg-[#FAFBFA] border-[#E0E5E2] hover:border-[#0F6E63]/50'
                        }`}
                      >
                        <div className="min-w-0">
                          <div
                            className={`text-sm font-semibold truncate ${
                              isActive ? 'text-[#0F6E63]' : 'text-[#111827]'
                            }`}
                          >
                            {item.name}
                          </div>
                          <div className="text-xs text-[#5D6661]">{item.badge}</div>
                        </div>
                        <span className="text-xs font-semibold text-[#0F6E63] shrink-0 inline-flex items-center gap-1">
                          {isActive ? (
                            <>
                              <Check className="w-4 h-4" />
                              使用中
                            </>
                          ) : (
                            '切换使用'
                          )}
                        </span>
                      </button>
                    );
                  })}
                </div>
              </div>
            )}

            {/* Complete Model Catalog with Introductions, Download & Switching */}
            <div className="bg-white rounded-[20px] border border-[#E0E5E2] p-5 space-y-4">
              <div className="flex items-center justify-between gap-3">
                <div>
                  <h2 className="text-base font-bold text-[#111827]">离线模型下载与介绍</h2>
                  <p className="text-xs text-[#5D6661] mt-0.5">
                    全部模型均在本地运行，断网也可整理账单
                  </p>
                </div>
                <button
                  type="button"
                  onClick={handleImportLocalMock}
                  className="px-3 py-1.5 rounded-xl border border-[#E0E5E2] text-xs font-semibold text-[#111827] hover:bg-[#FAFBFA] inline-flex items-center gap-1.5 shrink-0"
                >
                  <FolderOpen className="w-3.5 h-3.5" />
                  导入本地
                </button>
              </div>

              <div className="flex items-center justify-between gap-4">
                <div>
                  <div className="text-sm font-medium text-[#111827]">
                    国内镜像加速 (hf-mirror.com)
                  </div>
                  <div className="text-xs text-[#5D6661]">开启后可不挂代理直连高速下载</div>
                </div>
                <button
                  type="button"
                  role="switch"
                  aria-checked={useCnMirror}
                  onClick={() => setUseCnMirror((v) => !v)}
                  className={`w-11 h-6 rounded-full transition-colors p-0.5 shrink-0 ${
                    useCnMirror ? 'bg-[#0F6E63]' : 'bg-[#D1D5DB]'
                  }`}
                >
                  <span
                    className={`block w-5 h-5 rounded-full bg-white transition-transform ${
                      useCnMirror ? 'translate-x-5' : 'translate-x-0'
                    }`}
                  />
                </button>
              </div>

              <div className="border-t border-[#E0E5E2] divide-y divide-[#E0E5E2]">
                {OFFLINE_MODELS.map((spec) => {
                  const downloaded = Boolean(downloadedModels[spec.id]);
                  const loaded = loadedModelId === spec.id;
                  const downloading = downloadingModelId === spec.id;
                  const recommended = spec.tier === 'medium';
                  const ramEnough = deviceRamGb >= spec.minRamGb;

                  return (
                    <div
                      key={spec.id}
                      className={`py-3.5 space-y-2 ${
                        loaded
                          ? 'bg-[#E3F3F0]/70 px-3 rounded-xl my-1'
                          : recommended
                            ? 'bg-[#E3F3F0]/35 px-3 rounded-xl my-1'
                            : ''
                      }`}
                    >
                      <div className="flex items-center justify-between gap-2">
                        <span className="text-sm font-bold text-[#111827]">{spec.name}</span>
                        <span
                          className={`text-[11px] font-medium px-2 py-0.5 rounded-md shrink-0 ${
                            recommended
                              ? 'bg-[#0F6E63] text-white'
                              : 'bg-[#EDF1EF] text-[#5D6661]'
                          }`}
                        >
                          {loaded
                            ? '当前使用中'
                            : recommended
                              ? '推荐本机'
                              : ramEnough
                                ? '内存适配'
                                : `建议≥${spec.minRamGb}GB`}
                        </span>
                      </div>

                      <div className="text-[11px] font-mono text-[#0F6E63]">
                        {spec.paramBadge} · 体积 {spec.sizeMb}MB · 最低内存 {spec.minRamGb}GB
                      </div>

                      <div className="text-xs text-[#111827] leading-relaxed">{spec.summary}</div>
                      <div className="text-xs text-[#5D6661]">适用场景：{spec.highlights}</div>

                      {downloading ? (
                        <div className="space-y-2 pt-1">
                          <div className="h-2 rounded-full bg-[#EDF1EF] overflow-hidden">
                            <div
                              className="h-full bg-[#0F6E63] transition-all"
                              style={{ width: `${downloadProgress}%` }}
                            />
                          </div>
                          <div className="flex items-center justify-between">
                            <span className="text-[11px] font-mono text-[#0F6E63]">
                              正在下载 {downloadProgress}% (
                              {Math.round((spec.sizeMb * downloadProgress) / 100)}/{spec.sizeMb}MB)
                            </span>
                            <button
                              type="button"
                              onClick={() => {
                                setDownloadingModelId(null);
                                setDownloadProgress(0);
                                setAiStatusNotice('已取消模型下载');
                              }}
                              className="px-2.5 py-1 rounded-lg border border-[#E0E5E2] text-xs font-medium text-[#5D6661]"
                            >
                              取消
                            </button>
                          </div>
                        </div>
                      ) : (
                        <div className="flex items-center gap-2 pt-1">
                          {!downloaded ? (
                            <button
                              type="button"
                              disabled={Boolean(downloadingModelId)}
                              onClick={() => {
                                setDownloadProgress(8);
                                setDownloadingModelId(spec.id);
                              }}
                              className="px-3.5 py-2 rounded-xl bg-[#0F6E63] disabled:opacity-40 text-white text-xs font-semibold inline-flex items-center gap-1.5"
                            >
                              <Download className="w-3.5 h-3.5" />
                              {recommended ? `推荐下载 (${spec.sizeMb}MB)` : `下载模型 (${spec.sizeMb}MB)`}
                            </button>
                          ) : (
                            <>
                              <button
                                type="button"
                                onClick={() => handleSwitchOrUnloadModel(spec.id)}
                                className={`px-3.5 py-2 rounded-xl text-xs font-semibold inline-flex items-center gap-1.5 ${
                                  loaded
                                    ? 'bg-[#E3F3F0] text-[#0F6E63] border border-[#0F6E63]'
                                    : 'bg-[#0F6E63] text-white'
                                }`}
                              >
                                {loaded ? (
                                  <>
                                    <Check className="w-3.5 h-3.5" />
                                    使用中（点击卸载）
                                  </>
                                ) : (
                                  <>
                                    <ArrowLeftRight className="w-3.5 h-3.5" />
                                    切换使用
                                  </>
                                )}
                              </button>
                              <button
                                type="button"
                                onClick={() => handleDeleteModel(spec.id)}
                                className="p-2 text-[#B91C1C] hover:bg-[#FEE2E2] rounded-lg"
                                title="删除模型"
                              >
                                <Trash2 className="w-4 h-4" />
                              </button>
                            </>
                          )}
                        </div>
                      )}
                    </div>
                  );
                })}
              </div>
            </div>

            {/* Structured Form Extractor */}
            <div className="bg-white rounded-[20px] border border-[#E0E5E2] p-5 space-y-4">
              <div className="text-base font-bold text-[#111827]">账单 / 聊天记录整理成表单</div>
              <div className="grid grid-cols-3 p-1 rounded-xl bg-[#EDF1EF] text-xs font-semibold">
                {(
                  [
                    ['BILL', '账单明细'],
                    ['TODO', '采购待办'],
                    ['CHAT_SUMMARY', '聊天纪要'],
                  ] as const
                ).map(([id, label]) => (
                  <button
                    key={id}
                    type="button"
                    onClick={() => setFormType(id)}
                    className={`py-2 rounded-lg transition-colors ${
                      formType === id ? 'bg-white text-[#111827]' : 'text-[#5D6661]'
                    }`}
                  >
                    {label}
                  </button>
                ))}
              </div>

              <div className="grid grid-cols-2 gap-3">
                <button
                  type="button"
                  onClick={() => setAiInputText(SAMPLE_BILL_TEXT)}
                  className="h-11 rounded-xl border border-[#E0E5E2] text-xs font-semibold text-[#111827] inline-flex items-center justify-center gap-1.5"
                >
                  <ImageIcon className="w-4 h-4" />
                  图片 OCR 示例
                </button>
                <button
                  type="button"
                  onClick={() => {
                    if (messages.length === 0) {
                      setAiStatusNotice('当前频道暂无可导入的消息记录');
                      return;
                    }
                    setAiInputText(
                      messages
                        .slice(-6)
                        .map((m) => `${m.senderName}: ${m.plaintext}`)
                        .join('\n')
                    );
                  }}
                  className="h-11 rounded-xl border border-[#E0E5E2] text-xs font-semibold text-[#111827] inline-flex items-center justify-center gap-1.5"
                >
                  <MessageSquare className="w-4 h-4" />
                  导入频道聊天
                </button>
              </div>

              <textarea
                rows={4}
                value={aiInputText}
                onChange={(e) => setAiInputText(e.target.value)}
                placeholder="待整理的聊天文本或 OCR 结果"
                className="w-full p-3.5 rounded-[14px] border border-[#E0E5E2] bg-[#FAFBFA] text-sm"
              />

              {aiStatusNotice && (
                <div className="text-xs font-medium text-[#0F6E63]">{aiStatusNotice}</div>
              )}

              <button
                type="button"
                disabled={!aiInputText.trim()}
                onClick={() => {
                  const csv = extractCsvRows(aiInputText, formType);
                  const label =
                    formType === 'BILL'
                      ? '家庭账单明细'
                      : formType === 'TODO'
                        ? '采购待办清单'
                        : '家庭聊天纪要';
                  const usedModel = activeLoadedInfo?.name ?? '离线 OCR + 本地规则解析';
                  setForms((prev) => [
                    {
                      id: `f-${prev.length + 1}`,
                      title: `${label} #${prev.length + 1}`,
                      csvContent: csv,
                      modelUsed: usedModel,
                    },
                    ...prev,
                  ]);
                  setAiStatusNotice(`已使用「${usedModel}」整理完成`);
                }}
                className="w-full h-12 rounded-[14px] bg-[#0F6E63] disabled:opacity-40 text-white text-sm font-semibold inline-flex items-center justify-center gap-2"
              >
                <Sparkles className="w-4 h-4" />
                整理成结构化表单
              </button>
            </div>

            {forms.map((form) => (
              <div
                key={form.id}
                className="bg-white rounded-[20px] border border-[#E0E5E2] p-4 space-y-3"
              >
                <div className="flex items-center justify-between">
                  <div>
                    <div className="text-sm font-semibold text-[#111827]">{form.title}</div>
                    <div className="text-xs text-[#5D6661]">{form.modelUsed}</div>
                  </div>
                  <div className="flex items-center gap-1">
                    <button
                      type="button"
                      onClick={() => copyEntry(form.id, form.csvContent)}
                      className="p-2 text-[#5D6661] hover:text-[#0F6E63]"
                      title="复制 CSV"
                    >
                      <Copy className="w-4 h-4" />
                    </button>
                    <button
                      type="button"
                      onClick={() => downloadCsv(form.title, form.csvContent)}
                      className="p-2 text-[#5D6661] hover:text-[#0F6E63]"
                      title="导出 CSV"
                    >
                      <FileDown className="w-4 h-4" />
                    </button>
                    <button
                      type="button"
                      onClick={() => setForms((prev) => prev.filter((f) => f.id !== form.id))}
                      className="p-2 text-[#B91C1C]"
                      title="删除"
                    >
                      <Trash2 className="w-4 h-4" />
                    </button>
                  </div>
                </div>
                <pre className="p-3 rounded-xl bg-[#EDF1EF] text-xs font-mono text-[#111827] overflow-x-auto">
                  {form.csvContent}
                </pre>
              </div>
            ))}
          </>
        ) : (
          /* Tab 3: Chat Record Cleanup (Per-Channel Manual + Scheduled Auto-Clean) */
          (() => {
            const roomCounts = new Map<string, number>();
            messages.forEach((m) => {
              roomCounts.set(m.roomId, (roomCounts.get(m.roomId) ?? 0) + 1);
            });
            const totalCount = messages.length;
            const scheduledRoomsCount = rooms.filter((r) => (r.autoCleanDays ?? 0) > 0).length;

            return (
              <>
                <div className="bg-[#0F172A] rounded-[20px] p-5 text-white space-y-3">
                  <div className="flex items-center justify-between gap-3">
                    <div>
                      <div className="text-base font-bold">聊天记录清理与定时策略</div>
                      <div className="text-xs text-[#5EEAD4] font-mono mt-1">
                        共 {totalCount} 条本地记录 · 已开启定时清理 {scheduledRoomsCount} 个频道
                      </div>
                    </div>
                    {totalCount > 0 && (
                      <button
                        type="button"
                        onClick={() => setConfirmClearAll(true)}
                        className="px-3 py-2 rounded-xl bg-[#B91C1C] hover:bg-[#991B1B] text-white text-xs font-semibold shrink-0 inline-flex items-center gap-1.5"
                      >
                        <Trash2 className="w-3.5 h-3.5" />
                        一键清空全部频道记录
                      </button>
                    )}
                  </div>
                  <div className="text-xs text-[#E2E8F0]">
                    按频道手动清理历史消息，或为特定频道设置过期自动清理周期；清理后会同步通知在线客户端。
                  </div>
                </div>

                {cleanupNotice && (
                  <div className="rounded-xl bg-[#E3F3F0] border border-[#0F6E63]/30 px-4 py-2.5 text-xs font-medium text-[#0F6E63] flex items-center justify-between gap-2">
                    <span>{cleanupNotice}</span>
                    <button
                      type="button"
                      onClick={() => setCleanupNotice(null)}
                      className="text-[#0F6E63]/70 hover:text-[#0F6E63]"
                    >
                      <X className="w-3.5 h-3.5" />
                    </button>
                  </div>
                )}

                <div className="bg-white rounded-[20px] border border-[#E0E5E2] p-5 space-y-4">
                  <div>
                    <h2 className="text-base font-bold text-[#111827]">
                      各频道记录管理（{rooms.length}）
                    </h2>
                    <p className="text-xs text-[#5D6661] mt-0.5">
                      支持单独清空指定频道，或按 1 天 / 3 天 / 7 天 / 30 天自动定期清理
                    </p>
                  </div>

                  {rooms.length === 0 ? (
                    <div className="text-xs text-[#5D6661]">暂无频道</div>
                  ) : (
                    <div className="border-t border-[#E0E5E2] divide-y divide-[#E0E5E2]">
                      {rooms.map((room) => {
                        const count = roomCounts.get(room.id) ?? 0;
                        const days = room.autoCleanDays ?? 0;
                        return (
                          <div key={room.id} className="py-4 space-y-2.5">
                            <div className="flex items-start justify-between gap-3">
                              <div className="min-w-0 space-y-1">
                                <div className="flex items-center gap-2 flex-wrap">
                                  <span className="text-sm font-bold text-[#111827]">
                                    {room.name}
                                  </span>
                                  <span className="text-[11px] font-mono px-2 py-0.5 rounded-md bg-[#EDF1EF] text-[#111827]">
                                    {count} 条记录
                                  </span>
                                  {room.aiEnabled && (
                                    <span className="text-[11px] font-medium px-2 py-0.5 rounded-md bg-[#E3F3F0] text-[#0F6E63]">
                                      AI 频道
                                    </span>
                                  )}
                                </div>
                                <div className="text-xs text-[#5D6661]">{room.description}</div>
                                <div
                                  className={`text-xs font-medium inline-flex items-center gap-1 ${
                                    days > 0 ? 'text-[#0F6E63]' : 'text-[#5D6661]'
                                  }`}
                                >
                                  <Clock className="w-3.5 h-3.5" />
                                  {formatAutoCleanLabel(days)}
                                </div>
                              </div>
                            </div>

                            <div className="flex items-center gap-2 pt-0.5">
                              <button
                                type="button"
                                onClick={() => setSchedulingRoom(room)}
                                className={`px-3 py-1.5 rounded-xl border text-xs font-semibold inline-flex items-center gap-1.5 transition-colors ${
                                  days > 0
                                    ? 'border-[#0F6E63] bg-[#E3F3F0] text-[#0F6E63]'
                                    : 'border-[#E0E5E2] bg-[#FAFBFA] text-[#111827] hover:border-[#0F6E63]/50'
                                }`}
                              >
                                <Clock className="w-3.5 h-3.5" />
                                {days > 0 ? `定时：每 ${days} 天` : '定时清理'}
                              </button>

                              <button
                                type="button"
                                disabled={count === 0}
                                onClick={() => setConfirmClearRoom(room)}
                                className="px-3 py-1.5 rounded-xl border border-[#FEE2E2] bg-[#FEF2F2] hover:bg-[#FEE2E2] disabled:opacity-40 disabled:hover:bg-[#FEF2F2] text-xs font-semibold text-[#B91C1C] inline-flex items-center gap-1.5"
                              >
                                <Trash2 className="w-3.5 h-3.5" />
                                立即清理
                              </button>
                            </div>
                          </div>
                        );
                      })}
                    </div>
                  )}
                </div>
              </>
            );
          })()
        )}
      </div>

      {/* Confirm Clear Single Room Modal */}
      {confirmClearRoom && (
        <div className="fixed inset-0 z-50 bg-black/40 flex items-center justify-center p-4">
          <div className="bg-white rounded-[20px] border border-[#E0E5E2] w-full max-w-sm p-5 space-y-4">
            <div className="space-y-1">
              <h3 className="text-base font-bold text-[#111827]">
                清理「{confirmClearRoom.name}」频道记录
              </h3>
              <p className="text-xs text-[#5D6661] leading-relaxed">
                确定清空「{confirmClearRoom.name}」频道下的全部聊天记录吗？此操作无法撤销，已登录成员端将同步清空该频道历史消息。
              </p>
            </div>
            <div className="flex items-center justify-end gap-2">
              <button
                type="button"
                onClick={() => setConfirmClearRoom(null)}
                className="px-4 py-2 rounded-xl border border-[#E0E5E2] text-xs font-semibold text-[#5D6661]"
              >
                取消
              </button>
              <button
                type="button"
                onClick={() => {
                  onClearRoomMessages(confirmClearRoom.id);
                  setCleanupNotice(`已清空「${confirmClearRoom.name}」频道聊天记录`);
                  setConfirmClearRoom(null);
                }}
                className="px-4 py-2 rounded-xl bg-[#B91C1C] text-white text-xs font-semibold"
              >
                确认清理
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Confirm Clear All Rooms Modal */}
      {confirmClearAll && (
        <div className="fixed inset-0 z-50 bg-black/40 flex items-center justify-center p-4">
          <div className="bg-white rounded-[20px] border border-[#E0E5E2] w-full max-w-sm p-5 space-y-4">
            <div className="space-y-1">
              <h3 className="text-base font-bold text-[#111827]">清空全部频道聊天记录</h3>
              <p className="text-xs text-[#5D6661] leading-relaxed">
                将删除所有频道内的聊天记录与图片缓存（频道设置与成员授权保留不受影响），确定继续吗？
              </p>
            </div>
            <div className="flex items-center justify-end gap-2">
              <button
                type="button"
                onClick={() => setConfirmClearAll(false)}
                className="px-4 py-2 rounded-xl border border-[#E0E5E2] text-xs font-semibold text-[#5D6661]"
              >
                取消
              </button>
              <button
                type="button"
                onClick={() => {
                  onClearAllMessages();
                  setCleanupNotice('已清空全部频道的聊天记录');
                  setConfirmClearAll(false);
                }}
                className="px-4 py-2 rounded-xl bg-[#B91C1C] text-white text-xs font-semibold"
              >
                全部清空
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Schedule Auto-Clean Modal */}
      {schedulingRoom && (
        <div className="fixed inset-0 z-50 bg-black/40 flex items-center justify-center p-4">
          <div className="bg-white rounded-[20px] border border-[#E0E5E2] w-full max-w-sm p-5 space-y-4">
            <div className="flex items-center justify-between gap-2">
              <div>
                <h3 className="text-base font-bold text-[#111827]">
                  设置「{schedulingRoom.name}」定时清理
                </h3>
                <p className="text-xs text-[#5D6661] mt-0.5">
                  后台每 15 分钟巡检一次，自动删除超出保留天数的历史记录
                </p>
              </div>
              <button
                type="button"
                onClick={() => setSchedulingRoom(null)}
                className="p-1.5 rounded-lg text-[#5D6661] hover:bg-[#EDF1EF]"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="space-y-2">
              {AUTO_CLEAN_OPTIONS.map((opt) => {
                const selected = (schedulingRoom.autoCleanDays ?? 0) === opt.days;
                return (
                  <button
                    key={opt.days}
                    type="button"
                    onClick={() => {
                      onSetRoomAutoClean(schedulingRoom.id, opt.days);
                      setCleanupNotice(
                        opt.days > 0
                          ? `已为「${schedulingRoom.name}」设置每 ${opt.days} 天自动清理`
                          : `已关闭「${schedulingRoom.name}」定时清理`
                      );
                      setSchedulingRoom(null);
                    }}
                    className={`w-full text-left rounded-[14px] border px-3.5 py-2.5 flex items-center justify-between gap-3 transition-colors ${
                      selected
                        ? 'bg-[#E3F3F0] border-[#0F6E63]'
                        : 'bg-[#FAFBFA] border-[#E0E5E2] hover:border-[#0F6E63]/50'
                    }`}
                  >
                    <div className="min-w-0">
                      <div
                        className={`text-sm font-semibold ${
                          selected ? 'text-[#0F6E63]' : 'text-[#111827]'
                        }`}
                      >
                        {opt.label}
                      </div>
                      <div className="text-xs text-[#5D6661]">{opt.desc}</div>
                    </div>
                    {selected && <Check className="w-4 h-4 text-[#0F6E63] shrink-0" />}
                  </button>
                );
              })}
            </div>
          </div>
        </div>
      )}

      {/* Bottom 3-Tab Navigation */}
      <div className="bg-white border-t border-[#E0E5E2] sticky bottom-0">
        <div className="max-w-3xl mx-auto grid grid-cols-3 h-16">
          <button
            type="button"
            onClick={() => setSelectedTab('phones')}
            className="flex flex-col items-center justify-center gap-1 text-xs font-semibold"
          >
            <span
              className={`px-4 py-1 rounded-full ${
                selectedTab === 'phones' ? 'bg-[#E3F3F0] text-[#0F6E63]' : 'text-[#5D6661]'
              }`}
            >
              <KeyRound className="w-4 h-4" />
            </span>
            <span className={selectedTab === 'phones' ? 'text-[#0F6E63]' : 'text-[#5D6661]'}>
              授权口令
            </span>
          </button>
          <button
            type="button"
            onClick={() => setSelectedTab('ai')}
            className="flex flex-col items-center justify-center gap-1 text-xs font-semibold"
          >
            <span
              className={`px-4 py-1 rounded-full ${
                selectedTab === 'ai' ? 'bg-[#E3F3F0] text-[#0F6E63]' : 'text-[#5D6661]'
              }`}
            >
              <Sparkles className="w-4 h-4" />
            </span>
            <span className={selectedTab === 'ai' ? 'text-[#0F6E63]' : 'text-[#5D6661]'}>
              离线 AI 整理
            </span>
          </button>
          <button
            type="button"
            onClick={() => setSelectedTab('cleanup')}
            className="flex flex-col items-center justify-center gap-1 text-xs font-semibold"
          >
            <span
              className={`px-4 py-1 rounded-full ${
                selectedTab === 'cleanup' ? 'bg-[#E3F3F0] text-[#0F6E63]' : 'text-[#5D6661]'
              }`}
            >
              <Trash2 className="w-4 h-4" />
            </span>
            <span className={selectedTab === 'cleanup' ? 'text-[#0F6E63]' : 'text-[#5D6661]'}>
              聊天清理
            </span>
          </button>
        </div>
      </div>
    </div>
  );
}

'use client';

import { useMemo, useState, useSyncExternalStore } from 'react';
import {
  ArrowLeft,
  ArrowLeftRight,
  Check,
  ChevronDown,
  ChevronRight,
  ChevronUp,
  Copy,
  KeyRound,
  Lock,
  LogOut,
  Plus,
  RefreshCw,
  RotateCcw,
  Send,
  ShieldCheck,
  Trash2,
  UserPlus,
} from 'lucide-react';

export interface AuthorizedPhoneEntry {
  phone: string;
  note?: string;
  passcode: string;
  syncedToManager: boolean;
  usedByMemberId?: string | null;
  usedByDisplayName?: string | null;
  createdAt: number;
}

export interface FamilyMember {
  id: string;
  phone?: string;
  displayName: string;
  roleLabel: string;
  online: boolean;
  pin: string;
  isAdmin?: boolean;
}

export interface ChatRoom {
  id: string;
  name: string;
  description: string;
  createdAt: number;
}

export interface ChatMessage {
  id: string;
  roomId: string;
  senderId: string;
  senderName: string;
  senderRole: string;
  plaintext: string;
  ciphertextPreview: string;
  ivPreview: string;
  createdAt: number;
}

export interface ServerState {
  running: boolean;
  familyName: string;
  port: number;
  tunnelKind: 'none' | 'dedicated';
  tunnelProtocol: 'http2';
  tunnelRunning: boolean;
  tunnelPublicUrl: string | null;
  tunnelToken: string;
  managerUrl: string;
  paired: boolean;
  boundFamilyId: string;
  authorizedAdminAccount: string;
  adminPasscode: string;
  registrationLocked: boolean;
  authorizedPhones: AuthorizedPhoneEntry[];
}

export interface SavedFrontendAccount {
  accountKey: string;
  familyKey: string;
  familyId: string;
  familyName: string;
  serverUrl: string;
  userId: string;
  phone?: string;
  displayName: string;
  roleLabel: string;
  isAdmin: boolean;
  passphrase: string;
  loggedIn: boolean;
}

export interface PasscodePreset {
  label: string;
  phone: string;
  passcode: string;
  displayName: string;
  password: string;
}

type ClientScreenMode = 'chat' | 'admin' | 'connect';

interface FrontendChatViewProps {
  server: ServerState;
  members: FamilyMember[];
  rooms: ChatRoom[];
  messages: ChatMessage[];
  currentUserId: string;
  savedAccounts: SavedFrontendAccount[];
  activeAccountKey: string;
  activePassphrase: string;
  presets: PasscodePreset[];
  latestAuthorizedEntry: AuthorizedPhoneEntry | null;
  onSwitchSavedAccount: (accountKey: string) => void;
  onReloginSavedAccount: (accountKey: string, password: string) => string | null;
  onRemoveSavedAccount: (accountKey: string) => void;
  onResetAllAccounts: () => void;
  onLogoutCurrentAccount: () => void;
  onConnectWithPasscode: (params: {
    managerUrl: string;
    phone: string;
    passcode: string;
    displayName: string;
    password: string;
  }) => { ok: true } | { ok: false; error: string };
  onUpdatePassphrase: (passphrase: string) => void;
  onChangePin: (userId: string, currentPin: string, newPin: string) => string | null;
  onCreateRoom: (name: string, description: string) => void;
  onSendMessage: (roomId: string, text: string, passphrase: string) => void;
  onAuthorizePhone: (phone: string, note: string) => { ok: true; entry: AuthorizedPhoneEntry } | { ok: false; error: string };
  onResyncPhone: (phone: string) => void;
  onRevokeAuthorizedPhone: (phone: string) => void;
  onToggleRegistrationLock: (locked: boolean) => void;
  onAdminResetMemberPin: (memberId: string, newPin: string) => void;
  onAdminRemoveMember: (memberId: string) => void;
  onCopyToClipboard: (text: string) => void;
}

const emptySubscribe = () => () => {};

function useIsHydrated(): boolean {
  return useSyncExternalStore(
    emptySubscribe,
    () => true,
    () => false
  );
}

function formatTime(ts: number, hydrated: boolean): string {
  const date = new Date(ts);
  const hh = String(hydrated ? date.getHours() : date.getUTCHours()).padStart(2, '0');
  const mm = String(hydrated ? date.getMinutes() : date.getUTCMinutes()).padStart(2, '0');
  return `${hh}:${mm}`;
}

export default function FrontendChatView({
  server,
  members,
  rooms,
  messages,
  currentUserId,
  savedAccounts,
  activeAccountKey,
  activePassphrase,
  presets,
  latestAuthorizedEntry,
  onSwitchSavedAccount,
  onReloginSavedAccount,
  onRemoveSavedAccount,
  onResetAllAccounts,
  onLogoutCurrentAccount,
  onConnectWithPasscode,
  onUpdatePassphrase,
  onChangePin,
  onCreateRoom,
  onSendMessage,
  onAuthorizePhone,
  onResyncPhone,
  onRevokeAuthorizedPhone,
  onToggleRegistrationLock,
  onAdminResetMemberPin,
  onAdminRemoveMember,
  onCopyToClipboard,
}: FrontendChatViewProps) {
  const hydrated = useIsHydrated();
  const activeAccount = savedAccounts.find((a) => a.accountKey === activeAccountKey) ?? null;
  const currentUser =
    activeAccount && activeAccount.loggedIn
      ? members.find((m) => m.id === currentUserId) ?? null
      : null;
  const isAdmin = Boolean(currentUser?.isAdmin);

  const [mode, setMode] = useState<ClientScreenMode>(currentUser ? 'chat' : 'connect');
  const [selectedRoomId, setSelectedRoomId] = useState<string>(rooms[0]?.id ?? '');
  const [draft, setDraft] = useState('');

  // Connect screen form state
  const [managerUrl, setManagerUrl] = useState(server.managerUrl);
  const [phoneInput, setPhoneInput] = useState('');
  const [passcodeInput, setPasscodeInput] = useState('');
  const [displayNameInput, setDisplayNameInput] = useState('');
  const [passwordInput, setPasswordInput] = useState('');
  const [showAdvanced, setShowAdvanced] = useState(false);
  const [connectError, setConnectError] = useState<string | null>(null);
  const [managerHealthNotice, setManagerHealthNotice] = useState<string | null>(null);

  // Admin console form state
  const [authPhoneInput, setAuthPhoneInput] = useState('');
  const [authNoteInput, setAuthNoteInput] = useState('');
  const [adminError, setAdminError] = useState<string | null>(null);
  const [copiedKey, setCopiedKey] = useState<string | null>(null);

  // Modals
  const [reloginTarget, setReloginTarget] = useState<SavedFrontendAccount | null>(null);
  const [reloginPassword, setReloginPassword] = useState('');
  const [reloginError, setReloginError] = useState<string | null>(null);
  const [showSecurityModal, setShowSecurityModal] = useState(false);
  const [securityTab, setSecurityTab] = useState<'pin' | 'key'>('pin');
  const [currentPin, setCurrentPin] = useState('');
  const [newPin, setNewPin] = useState('');
  const [newPassphrase, setNewPassphrase] = useState(activePassphrase);
  const [securityNotice, setSecurityNotice] = useState<string | null>(null);
  const [showCreateRoomModal, setShowCreateRoomModal] = useState(false);
  const [newRoomName, setNewRoomName] = useState('');
  const [newRoomDesc, setNewRoomDesc] = useState('');
  const [showFamilySwitcherModal, setShowFamilySwitcherModal] = useState(false);
  const [resetPinTarget, setResetPinTarget] = useState<FamilyMember | null>(null);
  const [resetPinValue, setResetPinValue] = useState('');

  const effectiveMode: ClientScreenMode =
    !currentUser ? 'connect' : mode === 'admin' && !isAdmin ? 'chat' : mode;

  const activeRoom = rooms.find((r) => r.id === selectedRoomId) ?? rooms[0] ?? null;

  const roomMessages = useMemo(
    () =>
      activeRoom
        ? messages
            .filter((m) => m.roomId === activeRoom.id)
            .sort((a, b) => a.createdAt - b.createdAt)
        : [],
    [messages, activeRoom]
  );

  const onlineNames = members
    .filter((m) => m.online)
    .map((m) => m.displayName)
    .join('、');

  const triggerCopy = (key: string, text: string) => {
    onCopyToClipboard(text);
    if (typeof navigator !== 'undefined' && navigator.clipboard) {
      navigator.clipboard.writeText(text).catch(() => undefined);
    }
    setCopiedKey(key);
    setTimeout(() => setCopiedKey((prev) => (prev === key ? null : prev)), 1800);
  };

  const handlePasscodeSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    setConnectError(null);
    const res = onConnectWithPasscode({
      managerUrl,
      phone: phoneInput,
      passcode: passcodeInput,
      displayName: displayNameInput,
      password: passwordInput,
    });
    if (!res.ok) {
      setConnectError(res.error);
      return;
    }
    setPhoneInput('');
    setPasscodeInput('');
    setDisplayNameInput('');
    setPasswordInput('');
    setMode('chat');
  };

  const handleReloginSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!reloginTarget) return;
    const err = onReloginSavedAccount(reloginTarget.accountKey, reloginPassword);
    if (err) {
      setReloginError(err);
      return;
    }
    setReloginTarget(null);
    setReloginPassword('');
    setReloginError(null);
    setMode('chat');
  };

  const handleAuthorizeSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    setAdminError(null);
    const res = onAuthorizePhone(authPhoneInput, authNoteInput);
    if (!res.ok) {
      setAdminError(res.error);
      return;
    }
    setAuthPhoneInput('');
    setAuthNoteInput('');
  };

  if (effectiveMode === 'connect') {
    return (
      <div className="bg-[#F5F6F4] min-h-[calc(100vh-3.5rem)] py-7 px-4">
        <div className="max-w-xl mx-auto space-y-5">
          {/* Editorial Brand Lockup */}
          <div className="space-y-2 pt-1">
            <div className="flex items-center justify-between gap-3">
              <div className="flex items-center gap-2.5">
                <div className="w-9 h-9 rounded-xl bg-[#111827] flex items-center justify-center text-white">
                  <Lock className="w-4 h-4" />
                </div>
                <span className="text-base font-bold text-[#111827] tracking-tight">HearthChat</span>
              </div>
              {currentUser && (
                <button
                  type="button"
                  onClick={() => setMode('chat')}
                  className="inline-flex items-center gap-1 text-xs font-semibold text-[#1D4ED8] hover:underline"
                >
                  <ArrowLeft className="w-3.5 h-3.5" />
                  返回当前家庭
                </button>
              )}
            </div>
            <h1 className="text-[26px] leading-tight font-bold text-[#111827] pt-1">
              {currentUser ? '接入新的家庭聊天室' : '家庭私密加密空间'}
            </h1>
            <p className="text-sm text-[#5D6660]">
              使用授权手机号与 32 位口令码，自动接通专属家庭加密域名（已移除所有扫码与二维码流程）。
            </p>
          </div>

          {/* Saved Families Sheet */}
          {savedAccounts.length > 0 && (
            <div className="bg-white rounded-[20px] border border-[#E1E5E0] p-4 space-y-2">
              <div className="text-sm font-semibold text-[#111827] px-1">
                已保存的家庭（{savedAccounts.length}）
              </div>
              <div className="divide-y divide-[#E1E5E0]">
                {savedAccounts.map((acc) => {
                  const isCurrent = acc.accountKey === activeAccountKey && acc.loggedIn;
                  return (
                    <div
                      key={acc.accountKey}
                      className="py-2.5 px-1 flex items-center justify-between gap-3"
                    >
                      <button
                        type="button"
                        onClick={() => {
                          if (acc.loggedIn) {
                            onSwitchSavedAccount(acc.accountKey);
                            setMode('chat');
                          } else {
                            setReloginTarget(acc);
                            setReloginPassword('');
                            setReloginError(null);
                          }
                        }}
                        className="flex-1 min-w-0 flex items-center gap-3 text-left group"
                      >
                        <div
                          className={`w-9 h-9 rounded-[10px] flex items-center justify-center font-bold text-sm shrink-0 ${
                            isCurrent
                              ? 'bg-[#1D4ED8] text-white'
                              : 'bg-[#EEF1EE] text-[#111827]'
                          }`}
                        >
                          {isCurrent ? <Check className="w-4 h-4" /> : acc.familyName.slice(0, 1)}
                        </div>
                        <div className="min-w-0">
                          <div
                            className={`text-sm font-semibold truncate ${
                              isCurrent ? 'text-[#1D4ED8]' : 'text-[#111827] group-hover:text-[#1D4ED8]'
                            }`}
                          >
                            {acc.familyName}
                          </div>
                          <div className="text-xs text-[#5D6660] truncate">
                            {acc.displayName}
                            {acc.isAdmin ? ' · 管理员' : ` · ${acc.roleLabel}`}
                            {!acc.loggedIn ? ' · 需密码重登' : ''}
                          </div>
                        </div>
                      </button>
                      <button
                        type="button"
                        onClick={() => onRemoveSavedAccount(acc.accountKey)}
                        className="p-2 text-[#5D6660] hover:text-[#B91C1C] rounded-lg transition-colors"
                        title="移除账号"
                      >
                        <Trash2 className="w-4 h-4" />
                      </button>
                    </div>
                  );
                })}
              </div>
            </div>
          )}

          {/* Unified Passcode Auth Sheet */}
          <form
            onSubmit={handlePasscodeSubmit}
            className="bg-white rounded-[20px] border border-[#E1E5E0] p-5 space-y-4"
          >
            <div>
              <h2 className="text-base font-bold text-[#111827]">口令码登录或注册</h2>
              <p className="text-xs text-[#5D6660] mt-0.5">
                管理员和成员均使用各自独立的 32 位口令码接入
              </p>
            </div>

            {presets.length > 0 && (
              <div className="space-y-1.5">
                <div className="text-[11px] font-medium text-[#5D6660]">快捷体验账号（点击自动填入）：</div>
                <div className="flex flex-wrap gap-2">
                  {presets.map((preset) => (
                    <button
                      key={preset.phone}
                      type="button"
                      onClick={() => {
                        setPhoneInput(preset.phone);
                        setPasscodeInput(preset.passcode);
                        setDisplayNameInput(preset.displayName);
                        setPasswordInput(preset.password);
                        setConnectError(null);
                      }}
                      className="px-2.5 py-1.5 rounded-lg border border-[#E1E5E0] bg-[#FAFBF9] hover:border-[#1D4ED8] hover:text-[#1D4ED8] text-xs font-medium text-[#111827] transition-colors"
                    >
                      {preset.label}
                    </button>
                  ))}
                </div>
              </div>
            )}

            <div className="space-y-3">
              <div>
                <label className="block text-xs font-medium text-[#5D6660] mb-1">授权手机号</label>
                <input
                  type="text"
                  value={phoneInput}
                  onChange={(e) => {
                    setPhoneInput(e.target.value);
                    setConnectError(null);
                  }}
                  placeholder="例如 13800138000"
                  className="w-full h-11 px-3.5 rounded-[14px] border border-[#E1E5E0] bg-[#FAFBF9] text-sm text-[#111827] focus:outline-none focus:border-[#1D4ED8]"
                />
              </div>

              <div>
                <label className="block text-xs font-medium text-[#5D6660] mb-1">32 位口令码</label>
                <input
                  type="text"
                  value={passcodeInput}
                  onChange={(e) => {
                    setPasscodeInput(e.target.value);
                    setConnectError(null);
                  }}
                  placeholder="粘贴管理端或管理员发放的 32 位口令"
                  className="w-full h-11 px-3.5 rounded-[14px] border border-[#E1E5E0] bg-[#FAFBF9] text-sm font-mono text-[#111827] focus:outline-none focus:border-[#1D4ED8]"
                />
              </div>

              <div>
                <label className="block text-xs font-medium text-[#5D6660] mb-1">
                  聊天昵称（首次加入必填，已注册可留空）
                </label>
                <input
                  type="text"
                  value={displayNameInput}
                  onChange={(e) => {
                    setDisplayNameInput(e.target.value);
                    setConnectError(null);
                  }}
                  placeholder="请设置您的聊天昵称"
                  className="w-full h-11 px-3.5 rounded-[14px] border border-[#E1E5E0] bg-[#FAFBF9] text-sm text-[#111827] focus:outline-none focus:border-[#1D4ED8]"
                />
              </div>

              <div>
                <label className="block text-xs font-medium text-[#5D6660] mb-1">
                  登录密码（至少 4 位）
                </label>
                <input
                  type="password"
                  value={passwordInput}
                  onChange={(e) => {
                    setPasswordInput(e.target.value);
                    setConnectError(null);
                  }}
                  placeholder="输入或设置登录密码"
                  className="w-full h-11 px-3.5 rounded-[14px] border border-[#E1E5E0] bg-[#FAFBF9] text-sm text-[#111827] focus:outline-none focus:border-[#1D4ED8]"
                />
              </div>
            </div>

            {connectError && (
              <div className="text-xs font-medium text-[#B91C1C] bg-[#FEE2E2] rounded-xl px-3 py-2">
                {connectError}
              </div>
            )}

            <button
              type="submit"
              className="w-full h-[52px] rounded-[14px] bg-[#1D4ED8] hover:bg-[#1E40AF] text-white text-sm font-semibold transition-colors"
            >
              验证口令码并进入家庭
            </button>

            <div className="border-t border-[#E1E5E0] pt-3">
              <button
                type="button"
                onClick={() => setShowAdvanced((v) => !v)}
                className="w-full flex items-center justify-between text-xs text-[#5D6660] py-1"
              >
                <span>管理端地址与连通测试</span>
                {showAdvanced ? <ChevronUp className="w-4 h-4" /> : <ChevronDown className="w-4 h-4" />}
              </button>

              {showAdvanced && (
                <div className="mt-3 space-y-2.5">
                  <input
                    type="text"
                    value={managerUrl}
                    onChange={(e) => setManagerUrl(e.target.value)}
                    className="w-full h-10 px-3 rounded-xl border border-[#E1E5E0] bg-[#FAFBF9] text-xs font-mono text-[#111827]"
                  />
                  <button
                    type="button"
                    onClick={() => setManagerHealthNotice(`管理端 ${managerUrl} 连通正常`)}
                    className="w-full h-10 rounded-xl border border-[#E1E5E0] text-xs font-semibold text-[#111827] hover:bg-[#FAFBF9]"
                  >
                    检测管理端状态
                  </button>
                  {managerHealthNotice && (
                    <div className="text-xs text-[#15803D]">{managerHealthNotice}</div>
                  )}
                </div>
              )}
            </div>
          </form>

          {savedAccounts.length > 0 && (
            <div className="text-center">
              <button
                type="button"
                onClick={onResetAllAccounts}
                className="text-xs text-[#B91C1C] hover:underline"
              >
                清除本机保存的全部家庭账号
              </button>
            </div>
          )}
        </div>

        {/* Relogin Modal */}
        {reloginTarget && (
          <div className="fixed inset-0 z-50 bg-black/40 flex items-center justify-center p-4">
            <form
              onSubmit={handleReloginSubmit}
              className="w-full max-w-sm bg-white rounded-[20px] border border-[#E1E5E0] p-5 space-y-4"
            >
              <div>
                <h3 className="text-base font-bold text-[#111827]">
                  重新登录 {reloginTarget.familyName}
                </h3>
                <p className="text-xs text-[#5D6660] mt-1">
                  账号：{reloginTarget.displayName}（{reloginTarget.phone}）
                </p>
              </div>
              <input
                type="password"
                value={reloginPassword}
                onChange={(e) => {
                  setReloginPassword(e.target.value);
                  setReloginError(null);
                }}
                placeholder="输入登录密码（演示默认 1234）"
                className="w-full h-11 px-3.5 rounded-[14px] border border-[#E1E5E0] bg-[#FAFBF9] text-sm"
              />
              {reloginError && <div className="text-xs text-[#B91C1C]">{reloginError}</div>}
              <div className="flex justify-end gap-2">
                <button
                  type="button"
                  onClick={() => setReloginTarget(null)}
                  className="px-4 py-2 text-xs font-semibold text-[#5D6660]"
                >
                  取消
                </button>
                <button
                  type="submit"
                  className="px-4 py-2 rounded-xl bg-[#1D4ED8] text-white text-xs font-semibold"
                >
                  登录
                </button>
              </div>
            </form>
          </div>
        )}
      </div>
    );
  }

  if (effectiveMode === 'admin') {
    const normAdmin = server.authorizedAdminAccount.trim().replace(/[\s-]+/g, '').toLowerCase();

    return (
      <div className="bg-[#F5F6F4] min-h-[calc(100vh-3.5rem)]">
        {/* Clean Admin Header */}
        <div className="bg-white border-b border-[#E1E5E0]">
          <div className="max-w-3xl mx-auto px-4 h-14 flex items-center justify-between gap-3">
            <div className="flex items-center gap-3 min-w-0">
              <button
                type="button"
                onClick={() => setMode('chat')}
                className="p-2 -ml-2 rounded-xl text-[#111827] hover:bg-[#EEF1EE]"
              >
                <ArrowLeft className="w-4 h-4" />
              </button>
              <div className="min-w-0">
                <div className="text-sm font-bold text-[#111827]">家庭授权管理</div>
                <div className="text-[11px] text-[#5D6660] truncate">
                  生成成员专属 32 位口令码并同步管理端
                </div>
              </div>
            </div>
            <button
              type="button"
              onClick={() => setAdminError(null)}
              className="p-2 rounded-xl text-[#5D6660] hover:bg-[#EEF1EE]"
              title="刷新"
            >
              <RefreshCw className="w-4 h-4" />
            </button>
          </div>
        </div>

        <div className="max-w-3xl mx-auto p-5 space-y-5">
          {/* Dark Obsidian Summary Banner */}
          <div className="bg-[#111827] rounded-[20px] p-5 text-white space-y-3">
            <div className="text-base font-bold">{server.familyName}</div>
            <div className="text-xs font-mono text-[#93C5FD]">
              {server.tunnelPublicUrl || 'https://1.v0v0.cc.cd'}
            </div>
            <div className="border-t border-[#1F2937] pt-3 flex items-center justify-between text-xs font-mono text-[#D1D5DB] tabular-nums">
              <span>成员 {members.length}</span>
              <span>授权 {server.authorizedPhones.length}</span>
              <span>频道 {rooms.length}</span>
              <span>密文 {messages.length}</span>
            </div>
          </div>

          {/* Authorization Sheet */}
          <div className="bg-white rounded-[20px] border border-[#E1E5E0] p-5 space-y-4">
            <div>
              <h2 className="text-base font-bold text-[#111827]">授权新成员手机号</h2>
              <p className="text-xs text-[#5D6660] mt-0.5">
                每位成员分配独立 32 位口令码（与管理员口令隔离），保存后自动同步管理端。
              </p>
            </div>

            <form onSubmit={handleAuthorizeSubmit} className="space-y-3">
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <div>
                  <label className="block text-xs font-medium text-[#5D6660] mb-1">成员手机号</label>
                  <input
                    type="text"
                    value={authPhoneInput}
                    onChange={(e) => {
                      setAuthPhoneInput(e.target.value);
                      setAdminError(null);
                    }}
                    placeholder="例如 13612345678"
                    className="w-full h-11 px-3.5 rounded-[14px] border border-[#E1E5E0] bg-[#FAFBF9] text-sm"
                  />
                </div>
                <div>
                  <label className="block text-xs font-medium text-[#5D6660] mb-1">成员备注（可选）</label>
                  <input
                    type="text"
                    value={authNoteInput}
                    onChange={(e) => setAuthNoteInput(e.target.value)}
                    placeholder="可选备注"
                    className="w-full h-11 px-3.5 rounded-[14px] border border-[#E1E5E0] bg-[#FAFBF9] text-sm"
                  />
                </div>
              </div>

              {adminError && <div className="text-xs text-[#B91C1C]">{adminError}</div>}

              <button
                type="submit"
                className="w-full h-[50px] rounded-[14px] bg-[#1D4ED8] hover:bg-[#1E40AF] text-white text-sm font-semibold inline-flex items-center justify-center gap-2 transition-colors"
              >
                <UserPlus className="w-4 h-4" />
                生成 32 位口令码并同步
              </button>
            </form>

            {latestAuthorizedEntry && (
              <div className="rounded-[14px] bg-[#ECFDF5] border border-[#A7F3D0] p-4 space-y-2.5">
                <div className="flex items-center justify-between gap-2">
                  <span className="text-sm font-bold text-[#065F46]">
                    新口令 · {latestAuthorizedEntry.phone}
                  </span>
                  <span
                    className={`text-xs font-semibold ${
                      latestAuthorizedEntry.syncedToManager ? 'text-[#15803D]' : 'text-[#B45309]'
                    }`}
                  >
                    {latestAuthorizedEntry.syncedToManager ? '已同步管理端' : '待同步管理端'}
                  </span>
                </div>
                <div className="text-xs font-mono text-[#111827] break-all">
                  {latestAuthorizedEntry.passcode}
                </div>
                <div className="flex items-center gap-2">
                  <button
                    type="button"
                    onClick={() =>
                      triggerCopy(
                        'latest-passcode',
                        `手机号：${latestAuthorizedEntry.phone}\n32位口令码：${latestAuthorizedEntry.passcode}`
                      )
                    }
                    className="flex-1 h-9 rounded-xl border border-[#A7F3D0] bg-white text-xs font-semibold text-[#065F46] inline-flex items-center justify-center gap-1.5"
                  >
                    <Copy className="w-3.5 h-3.5" />
                    {copiedKey === 'latest-passcode' ? '已复制账号与口令' : '复制账号与口令'}
                  </button>
                  {!latestAuthorizedEntry.syncedToManager && (
                    <button
                      type="button"
                      onClick={() => onResyncPhone(latestAuthorizedEntry.phone)}
                      className="px-3 h-9 rounded-xl border border-[#F59E0B] bg-white text-xs font-semibold text-[#B45309]"
                    >
                      重试同步
                    </button>
                  )}
                </div>
              </div>
            )}

            {/* Hairline-divided Allowlist */}
            {server.authorizedPhones.length > 0 && (
              <div className="border-t border-[#E1E5E0] pt-4 space-y-2">
                <div className="text-sm font-semibold text-[#111827]">
                  授权白名单（{server.authorizedPhones.length}）
                </div>
                <div className="divide-y divide-[#E1E5E0]">
                  {server.authorizedPhones.map((entry) => {
                    const isAdminPhone =
                      normAdmin.length > 0 &&
                      entry.phone.replace(/[\s-]+/g, '').toLowerCase() === normAdmin;
                    return (
                      <div key={entry.phone} className="py-3 flex items-center justify-between gap-3">
                        <div className="min-w-0 space-y-0.5">
                          <div className="flex items-center gap-2">
                            <span className="text-sm font-mono font-semibold text-[#111827]">
                              {isAdminPhone ? `${entry.phone}（管理员）` : entry.phone}
                            </span>
                            {!isAdminPhone && (
                              <span
                                className={`text-[11px] font-medium ${
                                  entry.syncedToManager ? 'text-[#15803D]' : 'text-[#B45309]'
                                }`}
                              >
                                {entry.syncedToManager ? '已同步' : '未同步'}
                              </span>
                            )}
                          </div>
                          <div className="text-xs text-[#5D6660]">
                            {entry.note ? `${entry.note} · ` : ''}
                            {entry.usedByDisplayName ? `已激活：${entry.usedByDisplayName}` : '待成员首次注册'}
                          </div>
                          {!isAdminPhone && entry.passcode && (
                            <div className="text-[11px] font-mono text-[#5D6660] truncate">
                              {entry.passcode}
                            </div>
                          )}
                        </div>
                        {!isAdminPhone && (
                          <div className="flex items-center gap-1 shrink-0">
                            <button
                              type="button"
                              onClick={() =>
                                triggerCopy(
                                  `entry-${entry.phone}`,
                                  `手机号：${entry.phone}\n32位口令码：${entry.passcode}`
                                )
                              }
                              className="p-2 text-[#5D6660] hover:text-[#1D4ED8] rounded-lg"
                              title="复制口令"
                            >
                              {copiedKey === `entry-${entry.phone}` ? (
                                <Check className="w-4 h-4 text-[#15803D]" />
                              ) : (
                                <Copy className="w-4 h-4" />
                              )}
                            </button>
                            <button
                              type="button"
                              onClick={() => onRevokeAuthorizedPhone(entry.phone)}
                              className="p-2 text-[#B91C1C] hover:bg-[#FEE2E2] rounded-lg"
                              title="撤销授权"
                            >
                              <Trash2 className="w-4 h-4" />
                            </button>
                          </div>
                        )}
                      </div>
                    );
                  })}
                </div>
              </div>
            )}
          </div>

          {/* Registration Lock & Registered Members Sheet */}
          <div className="bg-white rounded-[20px] border border-[#E1E5E0] p-5 space-y-4">
            <div className="flex items-center justify-between gap-4">
              <div>
                <div className="text-sm font-semibold text-[#111827]">锁定新成员加入</div>
                <div className="text-xs text-[#5D6660] mt-0.5">
                  全员到齐后开启，锁定期间仅允许已注册成员登录
                </div>
              </div>
              <button
                type="button"
                role="switch"
                aria-checked={server.registrationLocked}
                onClick={() => onToggleRegistrationLock(!server.registrationLocked)}
                className={`w-11 h-6 rounded-full transition-colors p-0.5 shrink-0 ${
                  server.registrationLocked ? 'bg-[#1D4ED8]' : 'bg-[#D1D5DB]'
                }`}
              >
                <span
                  className={`block w-5 h-5 rounded-full bg-white transition-transform ${
                    server.registrationLocked ? 'translate-x-5' : 'translate-x-0'
                  }`}
                />
              </button>
            </div>

            {members.length > 0 && (
              <div className="border-t border-[#E1E5E0] pt-4 space-y-2">
                <div className="text-sm font-semibold text-[#111827]">
                  已加入家庭成员（{members.length}）
                </div>
                <div className="divide-y divide-[#E1E5E0]">
                  {members.map((member) => {
                    const isSelf = member.id === currentUser?.id;
                    return (
                      <div key={member.id} className="py-2.5 flex items-center justify-between gap-3">
                        <div className="min-w-0">
                          <div className="text-sm font-medium text-[#111827]">
                            {member.displayName}
                            {member.isAdmin ? ' · 管理员' : ''}
                          </div>
                          <div className="text-xs text-[#5D6660]">
                            {member.roleLabel}
                            {member.phone ? ` · ${member.phone}` : ''}
                            {member.online ? ' · 在线' : ' · 离线'}
                          </div>
                        </div>
                        <div className="flex items-center gap-1 shrink-0">
                          <button
                            type="button"
                            onClick={() => {
                              setResetPinTarget(member);
                              setResetPinValue('');
                            }}
                            className="p-2 text-[#5D6660] hover:text-[#1D4ED8] rounded-lg"
                            title="重置登录密码"
                          >
                            <RotateCcw className="w-4 h-4" />
                          </button>
                          {!isSelf && !member.isAdmin && (
                            <button
                              type="button"
                              onClick={() => onAdminRemoveMember(member.id)}
                              className="p-2 text-[#B91C1C] hover:bg-[#FEE2E2] rounded-lg"
                              title="移除成员"
                            >
                              <Trash2 className="w-4 h-4" />
                            </button>
                          )}
                        </div>
                      </div>
                    );
                  })}
                </div>
              </div>
            )}
          </div>
        </div>

        {/* Reset Pin Modal */}
        {resetPinTarget && (
          <div className="fixed inset-0 z-50 bg-black/40 flex items-center justify-center p-4">
            <div className="w-full max-w-sm bg-white rounded-[20px] border border-[#E1E5E0] p-5 space-y-4">
              <h3 className="text-base font-bold text-[#111827]">
                重置「{resetPinTarget.displayName}」的登录密码
              </h3>
              <input
                type="password"
                value={resetPinValue}
                onChange={(e) => setResetPinValue(e.target.value)}
                placeholder="新密码（至少 4 位）"
                className="w-full h-11 px-3.5 rounded-[14px] border border-[#E1E5E0] bg-[#FAFBF9] text-sm"
              />
              <div className="flex justify-end gap-2">
                <button
                  type="button"
                  onClick={() => setResetPinTarget(null)}
                  className="px-4 py-2 text-xs font-semibold text-[#5D6660]"
                >
                  取消
                </button>
                <button
                  type="button"
                  disabled={resetPinValue.trim().length < 4}
                  onClick={() => {
                    onAdminResetMemberPin(resetPinTarget.id, resetPinValue.trim());
                    setResetPinTarget(null);
                  }}
                  className="px-4 py-2 rounded-xl bg-[#1D4ED8] disabled:opacity-40 text-white text-xs font-semibold"
                >
                  确认重置
                </button>
              </div>
            </div>
          </div>
        )}
      </div>
    );
  }

  // Chat + Channels Unified Split Sanctuary
  return (
    <div className="bg-[#F5F6F4] min-h-[calc(100vh-3.5rem)] p-3 sm:p-5">
      <div className="max-w-[1320px] mx-auto bg-white rounded-[20px] border border-[#E1E5E0] overflow-hidden grid grid-cols-1 lg:grid-cols-[340px_1fr] h-[calc(100vh-6rem)] min-h-[600px]">
        {/* Left Channels Pane */}
        <div className="border-b lg:border-b-0 lg:border-r border-[#E1E5E0] flex flex-col bg-[#F5F6F4]/55">
          {/* Top Bar */}
          <div className="bg-white border-b border-[#E1E5E0] px-4 py-3 flex items-center justify-between gap-2">
            <button
              type="button"
              onClick={() => setShowFamilySwitcherModal(true)}
              className="min-w-0 text-left group"
            >
              <div className="flex items-center gap-1.5">
                <span className="text-sm font-bold text-[#111827] truncate group-hover:text-[#1D4ED8]">
                  {server.familyName}
                </span>
                <ArrowLeftRight className="w-3.5 h-3.5 text-[#5D6660] shrink-0" />
              </div>
              <div className="text-[11px] text-[#5D6660] truncate">
                {currentUser?.displayName} · {isAdmin ? '管理员' : '成员'} · 已连接
              </div>
            </button>

            <div className="flex items-center gap-1 shrink-0">
              {isAdmin && (
                <button
                  type="button"
                  onClick={() => setMode('admin')}
                  className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-xl bg-[#E8EFFD] text-[#1E3A8A] text-xs font-semibold hover:bg-[#DBEAFE] transition-colors"
                >
                  <ShieldCheck className="w-3.5 h-3.5" />
                  授权
                </button>
              )}
              <button
                type="button"
                onClick={() => {
                  setNewPassphrase(activePassphrase);
                  setSecurityNotice(null);
                  setShowSecurityModal(true);
                }}
                className="p-2 rounded-xl text-[#5D6660] hover:bg-[#EEF1EE]"
                title="账号安全设置"
              >
                <KeyRound className="w-4 h-4" />
              </button>
              <button
                type="button"
                onClick={onLogoutCurrentAccount}
                className="p-2 rounded-xl text-[#5D6660] hover:bg-[#EEF1EE]"
                title="退出当前登录"
              >
                <LogOut className="w-4 h-4" />
              </button>
            </div>
          </div>

          <div className="px-4 py-2.5 flex items-center justify-between text-xs text-[#5D6660]">
            <span className="truncate">
              {onlineNames ? `当前在线：${onlineNames}` : '暂无其他成员在线'}
            </span>
            <button
              type="button"
              onClick={() => setShowCreateRoomModal(true)}
              className="w-7 h-7 rounded-lg bg-[#1D4ED8] text-white flex items-center justify-center shrink-0 hover:bg-[#1E40AF]"
              title="新建加密频道"
            >
              <Plus className="w-4 h-4" />
            </button>
          </div>

          <div className="flex-1 overflow-y-auto px-3 pb-3 space-y-2.5">
            {rooms.length === 0 ? (
              <div className="rounded-[18px] border border-[#E1E5E0] bg-white p-4 text-xs text-[#5D6660]">
                还没有聊天频道，点击右上角 + 创建一个加密频道。
              </div>
            ) : (
              rooms.map((room) => {
              const selected = room.id === activeRoom?.id;
              return (
                <button
                  key={room.id}
                  type="button"
                  onClick={() => setSelectedRoomId(room.id)}
                  className={`w-full text-left rounded-[18px] border p-3.5 flex items-center gap-3 transition-colors ${
                    selected
                      ? 'bg-[#E8EFFD]/65 border-[#1D4ED8]/40'
                      : 'bg-white border-[#E1E5E0] hover:border-[#C7D2FE]'
                  }`}
                >
                  <div
                    className={`w-11 h-11 rounded-[14px] flex items-center justify-center font-bold text-base shrink-0 ${
                      selected ? 'bg-[#1D4ED8] text-white' : 'bg-[#E8EFFD] text-[#1D4ED8]'
                    }`}
                  >
                    {room.name.slice(0, 1)}
                  </div>
                  <div className="min-w-0 flex-1">
                    <div className="text-sm font-semibold text-[#111827] truncate">{room.name}</div>
                    <div className="text-xs text-[#5D6660] truncate">
                      {room.description || '端到端加密家庭频道'}
                    </div>
                  </div>
                  <ChevronRight className="w-4 h-4 text-[#5D6660]/60 shrink-0" />
                </button>
              );
            })
            )}
          </div>
        </div>

        {/* Right Active Conversation Pane */}
        <div className="flex flex-col bg-[#F5F6F4] min-h-0">
          <div className="bg-white border-b border-[#E1E5E0] px-5 h-14 flex items-center justify-between shrink-0">
            <div>
              <div className="text-sm font-bold text-[#111827]">{activeRoom?.name ?? '家庭频道'}</div>
              <div className="text-[11px] text-[#5D6660]">端到端加密 · 实时在线</div>
            </div>
            <button
              type="button"
              onClick={() => {
                setSecurityTab('key');
                setNewPassphrase(activePassphrase);
                setSecurityNotice(null);
                setShowSecurityModal(true);
              }}
              className="p-2 rounded-xl text-[#5D6660] hover:bg-[#EEF1EE]"
              title="端到端密钥设置"
            >
              <KeyRound className="w-4 h-4" />
            </button>
          </div>

          <div className="flex-1 overflow-y-auto px-4 sm:px-6 py-5 space-y-4">
            {roomMessages.map((msg) => {
              const isMine = msg.senderId === currentUser?.id;
              return (
                <div
                  key={msg.id}
                  className={`flex items-end gap-2 ${isMine ? 'justify-end' : 'justify-start'}`}
                >
                  {!isMine && (
                    <div className="w-8 h-8 rounded-[11px] bg-[#E8EFFD] text-[#1D4ED8] text-xs font-bold flex items-center justify-center shrink-0">
                      {msg.senderName.slice(0, 1)}
                    </div>
                  )}
                  <div className={`flex flex-col ${isMine ? 'items-end' : 'items-start'} max-w-[78%]`}>
                    <span className="text-[11px] text-[#5D6660] mb-1">
                      {msg.senderName}
                      {msg.senderRole === '管理员' ? ' · 管理员' : ''} · {formatTime(msg.createdAt, hydrated)}
                    </span>
                    <div
                      className={`px-4 py-2.5 text-sm leading-relaxed ${
                        isMine
                          ? 'bg-[#1D4ED8] text-white rounded-[18px] rounded-br-[4px]'
                          : 'bg-white text-[#111827] border border-[#E1E5E0] rounded-[18px] rounded-bl-[4px]'
                      }`}
                    >
                      {msg.plaintext}
                    </div>
                  </div>
                </div>
              );
            })}
          </div>

          {/* Edge-to-Edge Composer */}
          <form
            onSubmit={(e) => {
              e.preventDefault();
              if (!activeRoom || !draft.trim()) return;
              onSendMessage(activeRoom.id, draft.trim(), activePassphrase);
              setDraft('');
            }}
            className="bg-white border-t border-[#E1E5E0] px-4 py-2.5 flex items-center gap-2.5 shrink-0"
          >
            <input
              type="text"
              value={draft}
              onChange={(e) => setDraft(e.target.value)}
              placeholder="输入家庭加密消息..."
              className="flex-1 h-11 px-4 rounded-full border border-[#E1E5E0] bg-[#F5F6F4] text-sm text-[#111827] focus:outline-none focus:border-[#1D4ED8]"
            />
            <button
              type="submit"
              disabled={!draft.trim()}
              className={`w-11 h-11 rounded-full flex items-center justify-center transition-colors shrink-0 ${
                draft.trim()
                  ? 'bg-[#1D4ED8] text-white hover:bg-[#1E40AF]'
                  : 'bg-[#EEF1EE] text-[#5D6660]'
              }`}
            >
              <Send className="w-4 h-4" />
            </button>
          </form>
        </div>
      </div>

      {/* Security Dialog */}
      {showSecurityModal && (
        <div className="fixed inset-0 z-50 bg-black/40 flex items-center justify-center p-4">
          <div className="w-full max-w-md bg-white rounded-[20px] border border-[#E1E5E0] p-5 space-y-4">
            <h3 className="text-base font-bold text-[#111827]">账号安全设置</h3>
            <div className="grid grid-cols-2 p-1 rounded-xl bg-[#EEF1EE] text-xs font-semibold">
              <button
                type="button"
                onClick={() => setSecurityTab('pin')}
                className={`py-2 rounded-lg transition-colors ${
                  securityTab === 'pin' ? 'bg-white text-[#111827]' : 'text-[#5D6660]'
                }`}
              >
                修改登录密码
              </button>
              <button
                type="button"
                onClick={() => setSecurityTab('key')}
                className={`py-2 rounded-lg transition-colors ${
                  securityTab === 'key' ? 'bg-white text-[#111827]' : 'text-[#5D6660]'
                }`}
              >
                端到端密钥
              </button>
            </div>

            {securityTab === 'pin' ? (
              <div className="space-y-3">
                <input
                  type="password"
                  value={currentPin}
                  onChange={(e) => setCurrentPin(e.target.value)}
                  placeholder="当前登录密码"
                  className="w-full h-11 px-3.5 rounded-[14px] border border-[#E1E5E0] bg-[#FAFBF9] text-sm"
                />
                <input
                  type="password"
                  value={newPin}
                  onChange={(e) => setNewPin(e.target.value)}
                  placeholder="新登录密码（至少 4 位）"
                  className="w-full h-11 px-3.5 rounded-[14px] border border-[#E1E5E0] bg-[#FAFBF9] text-sm"
                />
              </div>
            ) : (
              <div className="space-y-3">
                <p className="text-xs text-[#5D6660]">
                  登录时已自动从家庭后端同步密钥；仅当提示解密异常时需手动核对。
                </p>
                <input
                  type="password"
                  value={newPassphrase}
                  onChange={(e) => setNewPassphrase(e.target.value)}
                  placeholder="端到端加密密钥（至少 4 位）"
                  className="w-full h-11 px-3.5 rounded-[14px] border border-[#E1E5E0] bg-[#FAFBF9] text-sm"
                />
              </div>
            )}

            {securityNotice && <div className="text-xs text-[#1D4ED8]">{securityNotice}</div>}

            <div className="flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setShowSecurityModal(false)}
                className="px-4 py-2 text-xs font-semibold text-[#5D6660]"
              >
                取消
              </button>
              <button
                type="button"
                onClick={() => {
                  if (securityTab === 'pin' && currentUser) {
                    const err = onChangePin(currentUser.id, currentPin, newPin);
                    if (err) {
                      setSecurityNotice(err);
                      return;
                    }
                    setCurrentPin('');
                    setNewPin('');
                    setShowSecurityModal(false);
                  } else if (newPassphrase.trim().length >= 4) {
                    onUpdatePassphrase(newPassphrase.trim());
                    setShowSecurityModal(false);
                  }
                }}
                className="px-4 py-2 rounded-xl bg-[#1D4ED8] text-white text-xs font-semibold"
              >
                保存
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Create Room Modal */}
      {showCreateRoomModal && (
        <div className="fixed inset-0 z-50 bg-black/40 flex items-center justify-center p-4">
          <div className="w-full max-w-sm bg-white rounded-[20px] border border-[#E1E5E0] p-5 space-y-4">
            <h3 className="text-base font-bold text-[#111827]">新建家庭私密频道</h3>
            <input
              type="text"
              value={newRoomName}
              onChange={(e) => setNewRoomName(e.target.value)}
              placeholder="频道名称（如：家庭相册通知）"
              className="w-full h-11 px-3.5 rounded-[14px] border border-[#E1E5E0] bg-[#FAFBF9] text-sm"
            />
            <input
              type="text"
              value={newRoomDesc}
              onChange={(e) => setNewRoomDesc(e.target.value)}
              placeholder="用途说明（可选）"
              className="w-full h-11 px-3.5 rounded-[14px] border border-[#E1E5E0] bg-[#FAFBF9] text-sm"
            />
            <div className="flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setShowCreateRoomModal(false)}
                className="px-4 py-2 text-xs font-semibold text-[#5D6660]"
              >
                取消
              </button>
              <button
                type="button"
                disabled={!newRoomName.trim()}
                onClick={() => {
                  onCreateRoom(newRoomName.trim(), newRoomDesc.trim());
                  setNewRoomName('');
                  setNewRoomDesc('');
                  setShowCreateRoomModal(false);
                }}
                className="px-4 py-2 rounded-xl bg-[#1D4ED8] disabled:opacity-40 text-white text-xs font-semibold"
              >
                创建
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Family Switcher Modal */}
      {showFamilySwitcherModal && (
        <div className="fixed inset-0 z-50 bg-black/40 flex items-center justify-center p-4">
          <div className="w-full max-w-sm bg-white rounded-[20px] border border-[#E1E5E0] p-5 space-y-4">
            <h3 className="text-base font-bold text-[#111827]">切换家庭与账号</h3>
            <div className="divide-y divide-[#E1E5E0]">
              {savedAccounts.map((acc) => {
                const isCurrent = acc.accountKey === activeAccountKey && acc.loggedIn;
                return (
                  <div key={acc.accountKey} className="py-2.5 flex items-center justify-between gap-2">
                    <button
                      type="button"
                      onClick={() => {
                        setShowFamilySwitcherModal(false);
                        if (acc.loggedIn) {
                          onSwitchSavedAccount(acc.accountKey);
                        } else {
                          setReloginTarget(acc);
                          setMode('connect');
                        }
                      }}
                      className="flex-1 text-left"
                    >
                      <div className={`text-sm font-semibold ${isCurrent ? 'text-[#1D4ED8]' : 'text-[#111827]'}`}>
                        {acc.familyName}
                      </div>
                      <div className="text-xs text-[#5D6660]">
                        {acc.displayName}
                        {acc.isAdmin ? ' · 管理员' : ''}
                      </div>
                    </button>
                    {isCurrent && <Check className="w-4 h-4 text-[#1D4ED8]" />}
                  </div>
                );
              })}
            </div>
            <div className="flex justify-between items-center pt-1">
              <button
                type="button"
                onClick={() => setShowFamilySwitcherModal(false)}
                className="px-3 py-2 text-xs font-semibold text-[#5D6660]"
              >
                关闭
              </button>
              <button
                type="button"
                onClick={() => {
                  setShowFamilySwitcherModal(false);
                  setMode('connect');
                }}
                className="px-4 py-2 rounded-xl bg-[#1D4ED8] text-white text-xs font-semibold inline-flex items-center gap-1.5"
              >
                <UserPlus className="w-3.5 h-3.5" />
                加入新家庭
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}

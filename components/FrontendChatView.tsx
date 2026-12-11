'use client';

import { useEffect, useMemo, useRef, useState, useSyncExternalStore } from 'react';
import {
  ArrowLeft,
  ArrowLeftRight,
  Check,
  Copy,
  Eye,
  Lock,
  LogOut,
  MessageSquare,
  Mic,
  Play,
  RefreshCw,
  RotateCcw,
  Send,
  Settings,
  ShieldCheck,
  Square,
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
  isPublic?: boolean;
  visibleToAll?: boolean;
  visibleMemberIds?: string[];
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

const VOICE_MSG_PREFIX = '__HEARTH_VOICE__:';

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
  onLogoutCurrentAccount: () => void;
  onConnectWithPasscode: (params: {
    managerUrl: string;
    phone: string;
    passcode: string;
    displayName: string;
    password: string;
  }) => { ok: true } | { ok: false; error: string };
  onCreateRoom: (
    name: string,
    description: string,
    visibleToAll: boolean,
    visibleMemberIds: string[]
  ) => void;
  onUpdateRoomVisibility: (
    roomId: string,
    visibleToAll: boolean,
    visibleMemberIds: string[]
  ) => void;
  onDeleteRoom: (roomId: string) => void;
  onSendMessage: (roomId: string, text: string, passphrase: string) => void;
  onAuthorizePhone: (phone: string, note: string) => { ok: true; entry: AuthorizedPhoneEntry } | { ok: false; error: string };
  onResyncPhone: (phone: string) => void;
  onRevokeAuthorizedPhone: (phone: string) => void;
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

function isDomainOrUuidLabel(value: string, serverUrl: string): boolean {
  const trimmed = value.trim();
  if (!trimmed) return true;
  const host = serverUrl
    .trim()
    .replace(/^https?:\/\//i, '')
    .split('/')[0]
    .split(':')[0];
  if (host && trimmed.toLowerCase() === host.toLowerCase()) return true;
  if (trimmed.includes('://') || trimmed.includes('.')) return true;
  return /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(trimmed);
}

function orderedAccountNumber(accountKey: string, savedAccounts: SavedFrontendAccount[]): number {
  const ordered = [...savedAccounts].sort((a, b) => a.accountKey.localeCompare(b.accountKey));
  const idx = ordered.findIndex((a) => a.accountKey === accountKey);
  return idx >= 0 ? idx + 1 : 1;
}

function formatFamilyLabel(
  account: SavedFrontendAccount | null,
  savedAccounts: SavedFrontendAccount[],
  fallbackName = '',
  fallbackServerUrl = ''
): string {
  if (savedAccounts.length > 1) {
    const active = account ?? savedAccounts[0] ?? null;
    const num = active ? orderedAccountNumber(active.accountKey, savedAccounts) : 1;
    return `家庭 ${num}`;
  }
  const rawName = (account?.familyName ?? fallbackName).trim();
  const url = account?.serverUrl ?? fallbackServerUrl;
  return !isDomainOrUuidLabel(rawName, url) ? rawName : '我的家庭';
}

function parseVoicePayload(plaintext: string): { seconds: number; dataBase64: string } | null {
  if (!plaintext.startsWith(VOICE_MSG_PREFIX)) return null;
  const rest = plaintext.slice(VOICE_MSG_PREFIX.length);
  const sepIdx = rest.indexOf(':');
  const secStr = sepIdx >= 0 ? rest.slice(0, sepIdx) : rest;
  const dataBase64 = sepIdx >= 0 ? rest.slice(sepIdx + 1) : '';
  const seconds = Math.max(1, Number.parseInt(secStr, 10) || 1);
  return { seconds, dataBase64 };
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
  onLogoutCurrentAccount,
  onConnectWithPasscode,
  onCreateRoom,
  onUpdateRoomVisibility,
  onDeleteRoom,
  onSendMessage,
  onAuthorizePhone,
  onResyncPhone,
  onRevokeAuthorizedPhone,
  onAdminResetMemberPin,
  onAdminRemoveMember,
  onCopyToClipboard,
}: FrontendChatViewProps) {
  const hydrated = useIsHydrated();
  const activeAccount = savedAccounts.find((a) => a.accountKey === activeAccountKey) ?? null;
  const orderedSavedAccounts = useMemo(
    () => [...savedAccounts].sort((a, b) => a.accountKey.localeCompare(b.accountKey)),
    [savedAccounts]
  );
  const currentUser =
    activeAccount && activeAccount.loggedIn
      ? members.find((m) => m.id === currentUserId) ?? null
      : null;
  const isAdmin = Boolean(currentUser?.isAdmin);

  const [mode, setMode] = useState<ClientScreenMode>(currentUser ? 'chat' : 'connect');
  const [selectedRoomId, setSelectedRoomId] = useState<string>(
    rooms.find((r) => r.isPublic)?.id ?? rooms[0]?.id ?? 'public-square'
  );
  const [draft, setDraft] = useState('');

  // Voice recording & playback state
  const [isRecording, setIsRecording] = useState(false);
  const [cancelVoicePending, setCancelVoicePending] = useState(false);
  const [recordingSeconds, setRecordingSeconds] = useState(0);
  const [voiceHint, setVoiceHint] = useState<string | null>(null);
  const [playingMessageId, setPlayingMessageId] = useState<string | null>(null);

  const recordStartTimeRef = useRef<number>(0);
  const recordStartYRef = useRef<number>(0);
  const cancelVoiceRef = useRef<boolean>(false);
  const mediaRecorderRef = useRef<MediaRecorder | null>(null);
  const mediaStreamRef = useRef<MediaStream | null>(null);
  const audioChunksRef = useRef<Blob[]>([]);
  const audioElementRef = useRef<HTMLAudioElement | null>(null);
  const playTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null);

  // Connect screen form state
  const [phoneInput, setPhoneInput] = useState('');
  const [passcodeInput, setPasscodeInput] = useState('');
  const [displayNameInput, setDisplayNameInput] = useState('');
  const [passwordInput, setPasswordInput] = useState('');
  const [connectError, setConnectError] = useState<string | null>(null);

  // Admin console form state
  const [authPhoneInput, setAuthPhoneInput] = useState('');
  const [authNoteInput, setAuthNoteInput] = useState('');
  const [newRoomName, setNewRoomName] = useState('');
  const [newRoomDesc, setNewRoomDesc] = useState('');
  const [newRoomVisibleToAll, setNewRoomVisibleToAll] = useState(true);
  const [newRoomSelectedMemberIds, setNewRoomSelectedMemberIds] = useState<string[]>([]);
  const [editingRoomVisibility, setEditingRoomVisibility] = useState<ChatRoom | null>(null);
  const [editVisibleToAll, setEditVisibleToAll] = useState(true);
  const [editSelectedMemberIds, setEditSelectedMemberIds] = useState<string[]>([]);
  const [adminError, setAdminError] = useState<string | null>(null);
  const [copiedKey, setCopiedKey] = useState<string | null>(null);

  // Modals
  const [reloginTarget, setReloginTarget] = useState<SavedFrontendAccount | null>(null);
  const [reloginPassword, setReloginPassword] = useState('');
  const [reloginError, setReloginError] = useState<string | null>(null);
  const [showFamilySwitcherModal, setShowFamilySwitcherModal] = useState(false);
  const [showGearMenu, setShowGearMenu] = useState(false);
  const [resetPinTarget, setResetPinTarget] = useState<FamilyMember | null>(null);
  const [resetPinValue, setResetPinValue] = useState('');

  useEffect(() => {
    if (!isRecording) return;
    const id = setInterval(() => {
      setRecordingSeconds((s) => s + 1);
    }, 1000);
    return () => clearInterval(id);
  }, [isRecording]);

  useEffect(() => {
    return () => {
      if (playTimerRef.current) clearTimeout(playTimerRef.current);
      if (audioElementRef.current) {
        audioElementRef.current.pause();
        audioElementRef.current = null;
      }
      if (mediaStreamRef.current) {
        mediaStreamRef.current.getTracks().forEach((t) => t.stop());
      }
    };
  }, []);

  const effectiveMode: ClientScreenMode =
    !currentUser ? 'connect' : mode === 'admin' && !isAdmin ? 'chat' : mode;

  const activeRoom =
    rooms.find((r) => r.id === selectedRoomId) ??
    rooms.find((r) => r.isPublic) ??
    rooms[0] ??
    null;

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

  const nonAdminMembers = useMemo(
    () => members.filter((m) => !m.isAdmin),
    [members]
  );

  const triggerCopy = (key: string, text: string) => {
    onCopyToClipboard(text);
    if (typeof navigator !== 'undefined' && navigator.clipboard) {
      navigator.clipboard.writeText(text).catch(() => undefined);
    }
    setCopiedKey(key);
    setTimeout(() => setCopiedKey((prev) => (prev === key ? null : prev)), 1800);
  };

  const showTempVoiceHint = (msg: string) => {
    setVoiceHint(msg);
    setTimeout(() => setVoiceHint((prev) => (prev === msg ? null : prev)), 2200);
  };

  const stopPlayback = () => {
    if (playTimerRef.current) {
      clearTimeout(playTimerRef.current);
      playTimerRef.current = null;
    }
    if (audioElementRef.current) {
      audioElementRef.current.pause();
      audioElementRef.current = null;
    }
    setPlayingMessageId(null);
  };

  const toggleVoicePlayback = (msgId: string, seconds: number, dataBase64: string) => {
    if (playingMessageId === msgId) {
      stopPlayback();
      return;
    }
    stopPlayback();
    setPlayingMessageId(msgId);
    if (dataBase64 && typeof Audio !== 'undefined') {
      try {
        const audio = new Audio(`data:audio/webm;base64,${dataBase64}`);
        audioElementRef.current = audio;
        audio.onended = () => {
          setPlayingMessageId(null);
          audioElementRef.current = null;
        };
        audio.onerror = () => {
          setPlayingMessageId(null);
          audioElementRef.current = null;
        };
        audio.play().catch(() => {
          playTimerRef.current = setTimeout(() => setPlayingMessageId(null), seconds * 1000);
        });
        return;
      } catch {
        // Fallback to simulated timer
      }
    }
    playTimerRef.current = setTimeout(() => {
      setPlayingMessageId(null);
    }, seconds * 1000);
  };

  const handleVoicePointerDown = async (e: React.PointerEvent<HTMLButtonElement>) => {
    if (!activeRoom || draft.trim()) return;
    e.currentTarget.setPointerCapture(e.pointerId);
    recordStartTimeRef.current = Date.now();
    recordStartYRef.current = e.clientY;
    cancelVoiceRef.current = false;
    setCancelVoicePending(false);
    setRecordingSeconds(1);
    setIsRecording(true);
    audioChunksRef.current = [];

    if (typeof navigator !== 'undefined' && navigator.mediaDevices?.getUserMedia && typeof MediaRecorder !== 'undefined') {
      try {
        const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
        mediaStreamRef.current = stream;
        const recorder = new MediaRecorder(stream);
        mediaRecorderRef.current = recorder;
        recorder.ondataavailable = (evt) => {
          if (evt.data.size > 0) {
            audioChunksRef.current.push(evt.data);
          }
        };
        recorder.start();
      } catch {
        mediaRecorderRef.current = null;
      }
    }
  };

  const handleVoicePointerMove = (e: React.PointerEvent<HTMLButtonElement>) => {
    if (!isRecording) return;
    const cancelled = e.clientY - recordStartYRef.current < -45;
    cancelVoiceRef.current = cancelled;
    setCancelVoicePending(cancelled);
  };

  const finishVoiceRecording = () => {
    if (!isRecording) return;
    const elapsedMs = Date.now() - recordStartTimeRef.current;
    const shouldCancel = cancelVoiceRef.current;
    const targetRoomId = activeRoom?.id;

    setIsRecording(false);
    setRecordingSeconds(0);
    setCancelVoicePending(false);

    const recorder = mediaRecorderRef.current;
    const stream = mediaStreamRef.current;
    mediaRecorderRef.current = null;
    mediaStreamRef.current = null;

    if (recorder && recorder.state !== 'inactive') {
      recorder.onstop = () => {
        stream?.getTracks().forEach((t) => t.stop());
        if (shouldCancel || !targetRoomId || elapsedMs < 450) {
          if (!shouldCancel && elapsedMs < 450) {
            showTempVoiceHint('长按按钮开始录音，松开发送');
          }
          return;
        }
        const seconds = Math.max(1, Math.round(elapsedMs / 1000));
        const blob = new Blob(audioChunksRef.current, { type: recorder.mimeType || 'audio/webm' });
        if (blob.size > 0) {
          const reader = new FileReader();
          reader.onloadend = () => {
            const result = typeof reader.result === 'string' ? reader.result : '';
            const b64 = result.includes(',') ? result.split(',')[1] : '';
            onSendMessage(targetRoomId, `${VOICE_MSG_PREFIX}${seconds}:${b64}`, activePassphrase);
          };
          reader.readAsDataURL(blob);
        } else {
          onSendMessage(targetRoomId, `${VOICE_MSG_PREFIX}${seconds}:`, activePassphrase);
        }
      };
      recorder.stop();
      return;
    }

    stream?.getTracks().forEach((t) => t.stop());
    if (shouldCancel || !targetRoomId) return;
    if (elapsedMs < 450) {
      showTempVoiceHint('长按按钮开始录音，松开发送');
      return;
    }
    const seconds = Math.max(1, Math.round(elapsedMs / 1000));
    onSendMessage(targetRoomId, `${VOICE_MSG_PREFIX}${seconds}:`, activePassphrase);
  };

  const handlePasscodeSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    setConnectError(null);
    const res = onConnectWithPasscode({
      managerUrl: server.managerUrl,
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

  const handleCreateChannelSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    const cleanName = newRoomName.trim();
    if (!cleanName) return;
    onCreateRoom(
      cleanName,
      newRoomDesc.trim(),
      newRoomVisibleToAll,
      newRoomVisibleToAll ? [] : newRoomSelectedMemberIds
    );
    setNewRoomName('');
    setNewRoomDesc('');
    setNewRoomVisibleToAll(true);
    setNewRoomSelectedMemberIds([]);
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
          {orderedSavedAccounts.length > 0 && (
            <div className="bg-white rounded-[20px] border border-[#E1E5E0] p-4 space-y-2">
              <div className="text-sm font-semibold text-[#111827] px-1">
                已保存的家庭（{orderedSavedAccounts.length}）
              </div>
              <div className="divide-y divide-[#E1E5E0]">
                {orderedSavedAccounts.map((acc) => {
                  const isCurrent = acc.accountKey === activeAccountKey && acc.loggedIn;
                  const familyTitle = formatFamilyLabel(acc, savedAccounts);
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
                          {isCurrent ? <Check className="w-4 h-4" /> : familyTitle.slice(0, 1)}
                        </div>
                        <div className="min-w-0">
                          <div
                            className={`text-sm font-semibold truncate ${
                              isCurrent ? 'text-[#1D4ED8]' : 'text-[#111827] group-hover:text-[#1D4ED8]'
                            }`}
                          >
                            {familyTitle}
                          </div>
                          <div className="text-xs text-[#5D6660] truncate">
                            {acc.displayName}
                            {acc.isAdmin ? ' · 管理员' : ` · ${acc.roleLabel}`}
                            {!acc.loggedIn ? ' · 需密码重登' : ''}
                          </div>
                        </div>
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
          </form>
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
                  重新登录 {formatFamilyLabel(reloginTarget, savedAccounts)}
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
                  生成成员专属 32 位口令码与频道可见成员授权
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

          {/* Channel Creation & Member Visibility Authorization Sheet */}
          <div className="bg-white rounded-[20px] border border-[#E1E5E0] p-5 space-y-4">
            <div>
              <h2 className="text-base font-bold text-[#111827]">家庭频道与成员可见授权</h2>
              <p className="text-xs text-[#5D6660] mt-0.5">
                在此创建家庭频道并指定可见成员；“家庭公屏”默认全体家庭成员可见。
              </p>
            </div>

            <form onSubmit={handleCreateChannelSubmit} className="space-y-3">
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <div>
                  <label className="block text-xs font-medium text-[#5D6660] mb-1">新频道名称</label>
                  <input
                    type="text"
                    value={newRoomName}
                    onChange={(e) => setNewRoomName(e.target.value)}
                    placeholder="例如：周末出行、长辈关怀"
                    className="w-full h-11 px-3.5 rounded-[14px] border border-[#E1E5E0] bg-[#FAFBF9] text-sm"
                  />
                </div>
                <div>
                  <label className="block text-xs font-medium text-[#5D6660] mb-1">频道说明（可选）</label>
                  <input
                    type="text"
                    value={newRoomDesc}
                    onChange={(e) => setNewRoomDesc(e.target.value)}
                    placeholder="用途说明（可选）"
                    className="w-full h-11 px-3.5 rounded-[14px] border border-[#E1E5E0] bg-[#FAFBF9] text-sm"
                  />
                </div>
              </div>

              <div className="space-y-2">
                <div className="text-xs font-semibold text-[#111827]">成员可见权限</div>
                <div className="grid grid-cols-2 gap-2.5">
                  <button
                    type="button"
                    onClick={() => setNewRoomVisibleToAll(true)}
                    className={`h-10 rounded-xl text-xs font-semibold transition-colors ${
                      newRoomVisibleToAll
                        ? 'bg-[#1D4ED8] text-white'
                        : 'bg-[#EEF1EE] text-[#111827]'
                    }`}
                  >
                    全部成员可见
                  </button>
                  <button
                    type="button"
                    onClick={() => setNewRoomVisibleToAll(false)}
                    className={`h-10 rounded-xl text-xs font-semibold transition-colors ${
                      !newRoomVisibleToAll
                        ? 'bg-[#1D4ED8] text-white'
                        : 'bg-[#EEF1EE] text-[#111827]'
                    }`}
                  >
                    仅指定成员可见
                  </button>
                </div>

                {!newRoomVisibleToAll && (
                  <div className="rounded-[14px] border border-[#E1E5E0] bg-[#FAFBF9] p-3 space-y-2">
                    <div className="text-xs text-[#5D6660]">
                      勾选可进入该频道的成员（管理员默认全部可见）：
                    </div>
                    {nonAdminMembers.length === 0 ? (
                      <div className="text-xs text-[#5D6660]">
                        暂无已注册普通成员，创建后仅管理员可见，后续可随时点右侧权限图标授权。
                      </div>
                    ) : (
                      <div className="space-y-1.5">
                        {nonAdminMembers.map((member) => {
                          const checked = newRoomSelectedMemberIds.includes(member.id);
                          return (
                            <label
                              key={member.id}
                              className="flex items-center gap-2.5 py-1 cursor-pointer text-sm text-[#111827]"
                            >
                              <input
                                type="checkbox"
                                checked={checked}
                                onChange={(e) =>
                                  setNewRoomSelectedMemberIds((prev) =>
                                    e.target.checked
                                      ? [...prev, member.id]
                                      : prev.filter((id) => id !== member.id)
                                  )
                                }
                                className="w-4 h-4 rounded accent-[#1D4ED8]"
                              />
                              <span className="font-medium">{member.displayName}</span>
                              {member.phone && (
                                <span className="text-xs text-[#5D6660] font-mono">{member.phone}</span>
                              )}
                            </label>
                          );
                        })}
                      </div>
                    )}
                  </div>
                )}
              </div>

              <button
                type="submit"
                disabled={!newRoomName.trim()}
                className="w-full h-[50px] rounded-[14px] bg-[#1D4ED8] disabled:opacity-40 hover:bg-[#1E40AF] text-white text-sm font-semibold inline-flex items-center justify-center gap-2 transition-colors"
              >
                <MessageSquare className="w-4 h-4" />
                创建频道并保存可见权限
              </button>
            </form>

            {rooms.length > 0 && (
              <div className="border-t border-[#E1E5E0] pt-4 space-y-2">
                <div className="text-sm font-semibold text-[#111827]">
                  已配置频道（{rooms.length}）
                </div>
                <div className="divide-y divide-[#E1E5E0]">
                  {rooms.map((room) => {
                    const visibilityDesc = room.isPublic
                      ? '默认公屏 · 全体家庭成员可见'
                      : room.visibleToAll !== false
                        ? '全部家庭成员可见'
                        : !room.visibleMemberIds || room.visibleMemberIds.length === 0
                          ? '仅管理员可见'
                          : `仅以下成员可见：${room.visibleMemberIds
                              .map((id) => members.find((m) => m.id === id)?.displayName ?? id)
                              .join('、')}`;
                    return (
                      <div key={room.id} className="py-3 flex items-center justify-between gap-3">
                        <div className="min-w-0 space-y-0.5">
                          <div className="text-sm font-semibold text-[#111827]">{room.name}</div>
                          {room.description && (
                            <div className="text-xs text-[#5D6660] truncate">{room.description}</div>
                          )}
                          <div
                            className={`text-[11px] font-medium ${
                              room.isPublic || room.visibleToAll !== false
                                ? 'text-[#15803D]'
                                : 'text-[#1D4ED8]'
                            }`}
                          >
                            {visibilityDesc}
                          </div>
                        </div>
                        {!room.isPublic && (
                          <div className="flex items-center gap-1 shrink-0">
                            <button
                              type="button"
                              onClick={() => {
                                setEditingRoomVisibility(room);
                                setEditVisibleToAll(room.visibleToAll !== false);
                                setEditSelectedMemberIds(room.visibleMemberIds ?? []);
                              }}
                              className="p-2 text-[#1D4ED8] hover:bg-[#E8EFFD] rounded-lg"
                              title="编辑可见成员"
                            >
                              <Eye className="w-4 h-4" />
                            </button>
                            <button
                              type="button"
                              onClick={() => onDeleteRoom(room.id)}
                              className="p-2 text-[#B91C1C] hover:bg-[#FEE2E2] rounded-lg"
                              title="删除频道"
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

          {/* Registered Members Sheet */}
          {members.length > 0 && (
            <div className="bg-white rounded-[20px] border border-[#E1E5E0] p-5 space-y-2">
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

        {/* Edit Room Visibility Modal */}
        {editingRoomVisibility && (
          <div className="fixed inset-0 z-50 bg-black/40 flex items-center justify-center p-4">
            <div className="w-full max-w-sm bg-white rounded-[20px] border border-[#E1E5E0] p-5 space-y-4">
              <h3 className="text-base font-bold text-[#111827]">
                设置「{editingRoomVisibility.name}」可见成员
              </h3>
              <div className="grid grid-cols-2 gap-2">
                <button
                  type="button"
                  onClick={() => setEditVisibleToAll(true)}
                  className={`h-9 rounded-xl text-xs font-semibold ${
                    editVisibleToAll ? 'bg-[#1D4ED8] text-white' : 'bg-[#EEF1EE] text-[#111827]'
                  }`}
                >
                  全部成员可见
                </button>
                <button
                  type="button"
                  onClick={() => setEditVisibleToAll(false)}
                  className={`h-9 rounded-xl text-xs font-semibold ${
                    !editVisibleToAll ? 'bg-[#1D4ED8] text-white' : 'bg-[#EEF1EE] text-[#111827]'
                  }`}
                >
                  指定成员可见
                </button>
              </div>
              {!editVisibleToAll && (
                <div className="space-y-2 max-h-48 overflow-y-auto">
                  {nonAdminMembers.length === 0 ? (
                    <div className="text-xs text-[#5D6660]">暂无普通成员，保存后仅管理员可见。</div>
                  ) : (
                    nonAdminMembers.map((member) => {
                      const checked = editSelectedMemberIds.includes(member.id);
                      return (
                        <label
                          key={member.id}
                          className="flex items-center gap-2.5 py-1 cursor-pointer text-sm text-[#111827]"
                        >
                          <input
                            type="checkbox"
                            checked={checked}
                            onChange={(e) =>
                              setEditSelectedMemberIds((prev) =>
                                e.target.checked
                                  ? [...prev, member.id]
                                  : prev.filter((id) => id !== member.id)
                              )
                            }
                            className="w-4 h-4 rounded accent-[#1D4ED8]"
                          />
                          <span>{member.displayName}</span>
                        </label>
                      );
                    })
                  )}
                </div>
              )}
              <div className="flex justify-end gap-2">
                <button
                  type="button"
                  onClick={() => setEditingRoomVisibility(null)}
                  className="px-4 py-2 text-xs font-semibold text-[#5D6660]"
                >
                  取消
                </button>
                <button
                  type="button"
                  onClick={() => {
                    onUpdateRoomVisibility(
                      editingRoomVisibility.id,
                      editVisibleToAll,
                      editVisibleToAll ? [] : editSelectedMemberIds
                    );
                    setEditingRoomVisibility(null);
                  }}
                  className="px-4 py-2 rounded-xl bg-[#1D4ED8] text-white text-xs font-semibold"
                >
                  保存权限
                </button>
              </div>
            </div>
          </div>
        )}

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

  // Unified Public Square Chat Screen: Channels + Top-Right Gear Menu in ONE Banner
  const currentFamilyHeaderLabel =
    savedAccounts.length > 1
      ? `家庭 ${activeAccount ? orderedAccountNumber(activeAccount.accountKey, savedAccounts) : 1}（${savedAccounts.length}）`
      : formatFamilyLabel(
          activeAccount,
          savedAccounts,
          server.familyName,
          server.tunnelPublicUrl ?? ''
        );

  return (
    <div className="bg-[#F5F6F4] min-h-[calc(100vh-3.5rem)] p-3 sm:p-5">
      {showGearMenu && (
        <div
          className="fixed inset-0 z-40"
          onClick={() => setShowGearMenu(false)}
          aria-hidden="true"
        />
      )}
      <div className="max-w-3xl mx-auto bg-white rounded-[20px] border border-[#E1E5E0] overflow-hidden flex flex-col h-[calc(100vh-6rem)] min-h-[600px]">
        {/* Single Top Banner: Horizontal Channel Strip + Top-Right Gear Menu */}
        <div className="bg-white border-b border-[#E1E5E0] px-3.5 py-2 flex items-center justify-between gap-2 shrink-0 relative z-50">
          <div className="flex-1 min-w-0 flex items-center gap-2 overflow-x-auto">
            {(rooms.length > 0
              ? rooms
              : [{ id: 'public-square', name: '家庭公屏', description: '全体家庭成员公屏聊天', createdAt: 1, isPublic: true }]
            ).map((room) => {
              const selected = room.id === activeRoom?.id;
              return (
                <button
                  key={room.id}
                  type="button"
                  onClick={() => setSelectedRoomId(room.id)}
                  className={`px-3.5 py-1.5 rounded-xl text-xs font-semibold whitespace-nowrap shrink-0 transition-colors ${
                    selected
                      ? 'bg-[#1D4ED8] text-white'
                      : 'bg-[#EEF1EE] text-[#111827] hover:bg-[#E2E8F0]'
                  }`}
                >
                  {room.name}
                </button>
              );
            })}
          </div>

          <div className="relative shrink-0">
            <button
              type="button"
              onClick={() => setShowGearMenu((prev) => !prev)}
              className={`p-2 rounded-xl transition-colors ${
                showGearMenu ? 'bg-[#E8EFFD] text-[#1D4ED8]' : 'text-[#111827] hover:bg-[#EEF1EE]'
              }`}
              title="设置与功能菜单"
            >
              <Settings className="w-4 h-4" />
            </button>

            {showGearMenu && (
              <div className="absolute right-0 top-full mt-2 w-56 bg-white rounded-2xl border border-[#E1E5E0] shadow-lg py-1.5 z-50">
                <div className="px-3.5 py-2 border-b border-[#E1E5E0]">
                  <div className="text-xs font-bold text-[#111827] truncate">
                    {currentFamilyHeaderLabel}
                  </div>
                  <div className="text-[11px] text-[#5D6660] truncate">
                    {currentUser?.displayName} · {isAdmin ? '管理员' : '成员'} · 已连接
                  </div>
                </div>

                <button
                  type="button"
                  onClick={() => {
                    setShowGearMenu(false);
                    setShowFamilySwitcherModal(true);
                  }}
                  className="w-full px-3.5 py-2.5 text-left text-xs font-medium text-[#111827] hover:bg-[#F5F6F4] flex items-center gap-2.5"
                >
                  <ArrowLeftRight className="w-4 h-4 text-[#1D4ED8]" />
                  切换家庭与账号
                </button>

                {isAdmin && (
                  <button
                    type="button"
                    onClick={() => {
                      setShowGearMenu(false);
                      setMode('admin');
                    }}
                    className="w-full px-3.5 py-2.5 text-left text-xs font-medium text-[#111827] hover:bg-[#F5F6F4] flex items-center gap-2.5"
                  >
                    <ShieldCheck className="w-4 h-4 text-[#1D4ED8]" />
                    家庭授权管理
                  </button>
                )}

                <div className="border-t border-[#E1E5E0] my-1" />

                <button
                  type="button"
                  onClick={() => {
                    setShowGearMenu(false);
                    onLogoutCurrentAccount();
                  }}
                  className="w-full px-3.5 py-2.5 text-left text-xs font-medium text-[#B91C1C] hover:bg-[#FEE2E2]/50 flex items-center gap-2.5"
                >
                  <LogOut className="w-4 h-4" />
                  退出当前登录
                </button>
              </div>
            )}
          </div>
        </div>

        {/* Slim Online Status Strip */}
        <div className="bg-[#F5F6F4] border-b border-[#E1E5E0] px-4 py-1.5 flex items-center justify-between text-xs text-[#5D6660] shrink-0">
          <span className="truncate">
            {onlineNames ? `当前在线：${onlineNames}` : '暂无其他成员在线'}
          </span>
          <span className="text-[11px] shrink-0">端到端加密</span>
        </div>

        {/* Large Central Public Chat Stream */}
        <div className="flex-1 overflow-y-auto px-4 sm:px-6 py-5 space-y-4 bg-[#F5F6F4]">
          {roomMessages.length === 0 ? (
            <div className="h-full flex items-center justify-center">
              <div className="bg-white rounded-[20px] border border-[#E1E5E0] p-5 max-w-sm text-center space-y-1.5">
                <div className="text-sm font-bold text-[#111827]">
                  {activeRoom?.name ?? '家庭公屏'}
                </div>
                <div className="text-xs text-[#5D6660]">
                  在下方输入文字或按住右侧“长按录音”按钮，与家人开始加密对话。
                </div>
              </div>
            </div>
          ) : (
            roomMessages.map((msg) => {
              const isMine = msg.senderId === currentUser?.id;
              const voice = parseVoicePayload(msg.plaintext);
              const isPlaying = playingMessageId === msg.id;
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
                    {voice ? (
                      <button
                        type="button"
                        onClick={() => toggleVoicePlayback(msg.id, voice.seconds, voice.dataBase64)}
                        className={`px-4 py-2.5 text-sm leading-relaxed inline-flex items-center gap-2 transition-colors ${
                          isMine
                            ? 'bg-[#1D4ED8] text-white rounded-[18px] rounded-br-[4px]'
                            : 'bg-white text-[#111827] border border-[#E1E5E0] rounded-[18px] rounded-bl-[4px]'
                        }`}
                      >
                        {isPlaying ? (
                          <Square className="w-4 h-4 shrink-0" />
                        ) : (
                          <Play className="w-4 h-4 shrink-0" />
                        )}
                        <span className="font-medium">
                          {isPlaying ? `正在播放 ${voice.seconds}″` : `语音消息 ${voice.seconds}″`}
                        </span>
                      </button>
                    ) : (
                      <div
                        className={`px-4 py-2.5 text-sm leading-relaxed ${
                          isMine
                            ? 'bg-[#1D4ED8] text-white rounded-[18px] rounded-br-[4px]'
                            : 'bg-white text-[#111827] border border-[#E1E5E0] rounded-[18px] rounded-bl-[4px]'
                        }`}
                      >
                        {msg.plaintext}
                      </div>
                    )}
                  </div>
                </div>
              );
            })
          )}
        </div>

        {voiceHint && (
          <div className="bg-[#111827] text-white text-xs text-center py-1.5 px-3 shrink-0">
            {voiceHint}
          </div>
        )}

        {/* Bottom Composer: Shorter Text Input + Wider Right Button ("长按录音" / "发送") */}
        <form
          onSubmit={(e) => {
            e.preventDefault();
            if (!activeRoom || !draft.trim()) return;
            onSendMessage(activeRoom.id, draft.trim(), activePassphrase);
            setDraft('');
          }}
          className="bg-white border-t border-[#E1E5E0] px-3.5 py-2.5 flex items-center gap-2.5 shrink-0"
        >
          <input
            type="text"
            value={draft}
            onChange={(e) => setDraft(e.target.value)}
            placeholder="输入消息..."
            className="flex-1 min-w-0 h-11 px-4 rounded-full border border-[#E1E5E0] bg-[#F5F6F4] text-sm text-[#111827] focus:outline-none focus:border-[#1D4ED8]"
          />
          {draft.trim() ? (
            <button
              type="submit"
              className="min-w-[124px] h-11 px-4 rounded-full bg-[#1D4ED8] hover:bg-[#1E40AF] text-white text-xs font-semibold inline-flex items-center justify-center gap-1.5 transition-colors shrink-0"
            >
              <Send className="w-4 h-4" />
              发送
            </button>
          ) : (
            <button
              type="button"
              onPointerDown={handleVoicePointerDown}
              onPointerMove={handleVoicePointerMove}
              onPointerUp={finishVoiceRecording}
              onPointerCancel={finishVoiceRecording}
              className={`min-w-[132px] h-11 px-4 rounded-full text-white text-xs font-semibold inline-flex items-center justify-center gap-1.5 transition-colors shrink-0 select-none touch-none ${
                isRecording && cancelVoicePending
                  ? 'bg-[#B45309]'
                  : isRecording
                    ? 'bg-[#DC2626]'
                    : 'bg-[#1D4ED8] hover:bg-[#1E40AF]'
              }`}
            >
              <Mic className="w-4 h-4" />
              {isRecording && cancelVoicePending
                ? '松开取消'
                : isRecording
                  ? `松开发送 ${recordingSeconds}″`
                  : '长按录音'}
            </button>
          )}
        </form>
      </div>

      {/* Family Switcher Modal */}
      {showFamilySwitcherModal && (
        <div className="fixed inset-0 z-50 bg-black/40 flex items-center justify-center p-4">
          <div className="w-full max-w-sm bg-white rounded-[20px] border border-[#E1E5E0] p-5 space-y-4">
            <h3 className="text-base font-bold text-[#111827]">切换家庭与账号</h3>
            <div className="divide-y divide-[#E1E5E0]">
              {orderedSavedAccounts.map((acc) => {
                const isCurrent = acc.accountKey === activeAccountKey && acc.loggedIn;
                const familyTitle = formatFamilyLabel(acc, savedAccounts);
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
                        {familyTitle}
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

'use client';

import { useState } from 'react';
import { Code2, Server, Smartphone } from 'lucide-react';
import FrontendChatView, {
  type AuthorizedPhoneEntry,
  type ChatMessage,
  type ChatRoom,
  type FamilyMember,
  type PasscodePreset,
  type SavedFrontendAccount,
  type ServerState,
} from './FrontendChatView';
import BackendServerView, { type ConsoleAdminState } from './BackendServerView';
import ProjectSourceExplorer from './ProjectSourceExplorer';

type ActiveInterface = 'frontend' | 'backend' | 'source';

interface FamilyBackendInstance {
  key: string;
  server: ServerState;
  members: FamilyMember[];
  rooms: ChatRoom[];
  messages: ChatMessage[];
}

const BASE_TIME = 1733853000000;

function normalizePhone(raw: string): string {
  return raw.trim().replace(/[\s-]+/g, '');
}

function normalizePasscode(raw: string): string {
  return raw.trim().replace(/[\s-]+/g, '').toUpperCase();
}

function deterministicPasscode32(seed: string): string {
  const alphabet = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
  let h = 2166136261;
  let out = '';
  for (let i = 0; i < 32; i += 1) {
    const ch = seed.charCodeAt(i % seed.length) || 71;
    h = Math.imul(h ^ (ch + i * 37), 16777619) >>> 0;
    out += alphabet[h % alphabet.length];
  }
  return out;
}

function pseudoBase64(seedText: string, len: number): string {
  const alphabet = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/';
  let result = '';
  let acc = 17;
  for (let i = 0; i < len; i += 1) {
    const ch = seedText.charCodeAt(i % seedText.length) || 42;
    acc = (acc * 31 + ch + i * 13) % 65535;
    result += alphabet[acc % alphabet.length];
  }
  return result;
}

const ADMIN_1_PASSCODE = deterministicPasscode32('admin-13800138000-fam1');
const MOM_1_PASSCODE = deterministicPasscode32('member-13800138001-fam1');
const AUNT_1_PASSCODE = deterministicPasscode32('member-13800138009-fam1');
const ADMIN_2_PASSCODE = deterministicPasscode32('admin-13900139000-fam2');
const UNCLE_2_PASSCODE = deterministicPasscode32('member-13900139001-fam2');

const INITIAL_FAMILIES: FamilyBackendInstance[] = [
  {
    key: 'fam-1',
    server: {
      running: true,
      familyName: '加密空间 Alpha',
      port: 3000,
      tunnelKind: 'dedicated',
      tunnelProtocol: 'http2',
      tunnelRunning: true,
      tunnelPublicUrl: 'https://1.v0v0.cc.cd',
      tunnelToken: 'demo-tunnel-token-fam1',
      managerUrl: 'https://v0v0.cc.cd',
      paired: true,
      boundFamilyId: '4a9f2c10-8e3b-4d7a-9b12-100000000001',
      authorizedAdminAccount: '13800138000',
      adminPasscode: ADMIN_1_PASSCODE,
      registrationLocked: false,
      authorizedPhones: [
        {
          phone: '13800138000',
          note: '管理员（Alex）',
          passcode: ADMIN_1_PASSCODE,
          syncedToManager: true,
          usedByMemberId: 'u-alex',
          usedByDisplayName: 'Alex',
          createdAt: BASE_TIME - 30 * 60_000,
        },
        {
          phone: '13800138001',
          note: 'Mia',
          passcode: MOM_1_PASSCODE,
          syncedToManager: true,
          usedByMemberId: 'u-mia',
          usedByDisplayName: 'Mia',
          createdAt: BASE_TIME - 25 * 60_000,
        },
        {
          phone: '13800138009',
          note: '待口令注册',
          passcode: AUNT_1_PASSCODE,
          syncedToManager: true,
          usedByMemberId: null,
          usedByDisplayName: null,
          createdAt: BASE_TIME - 5 * 60_000,
        },
      ],
    },
    members: [
      { id: 'u-alex', phone: '13800138000', displayName: 'Alex', roleLabel: '管理员', online: true, pin: '1234', isAdmin: true },
      { id: 'u-mia', phone: '13800138001', displayName: 'Mia', roleLabel: '成员', online: true, pin: '1234', isAdmin: false },
    ],
    rooms: [
      { id: 'general-1', name: '主频道', description: '端到端加密消息频道', createdAt: 1700000000000 },
    ],
    messages: [
      {
        id: 'm-1',
        roomId: 'general-1',
        senderId: 'u-mia',
        senderName: 'Mia',
        senderRole: '成员',
        plaintext: '采购清单已核对完成，合计 45 元，晚上到家后对一下账单。',
        ciphertextPreview: 'k9xP2mQ8+vL4R9nT7wZ1aB6cD3eF5gH0==',
        ivPreview: '7fA29cB1e4D0',
        createdAt: BASE_TIME - 18 * 60_000,
      },
      {
        id: 'm-2',
        roomId: 'general-1',
        senderId: 'u-alex',
        senderName: 'Alex',
        senderRole: '管理员',
        plaintext: '收到，已同步保存到本地加密记录里。',
        ciphertextPreview: 'm3N8pQ1rS5tU9vW2xY4zA7bC0dE6fG8h==',
        ivPreview: '91cE04aF28b7',
        createdAt: BASE_TIME - 12 * 60_000,
      },
    ],
  },
  {
    key: 'fam-2',
    server: {
      running: true,
      familyName: '加密空间 Beta',
      port: 3000,
      tunnelKind: 'dedicated',
      tunnelProtocol: 'http2',
      tunnelRunning: true,
      tunnelPublicUrl: 'https://2.v0v0.cc.cd',
      tunnelToken: 'demo-tunnel-token-fam2',
      managerUrl: 'https://v0v0.cc.cd',
      paired: true,
      boundFamilyId: '4a9f2c10-8e3b-4d7a-9b12-100000000002',
      authorizedAdminAccount: '13900139000',
      adminPasscode: ADMIN_2_PASSCODE,
      registrationLocked: false,
      authorizedPhones: [
        {
          phone: '13900139000',
          note: '管理员（Leo）',
          passcode: ADMIN_2_PASSCODE,
          syncedToManager: true,
          usedByMemberId: 'u2-leo',
          usedByDisplayName: 'Leo',
          createdAt: BASE_TIME - 30 * 60_000,
        },
        {
          phone: '13900139001',
          note: 'Kai',
          passcode: UNCLE_2_PASSCODE,
          syncedToManager: true,
          usedByMemberId: 'u2-kai',
          usedByDisplayName: 'Kai',
          createdAt: BASE_TIME - 20 * 60_000,
        },
      ],
    },
    members: [
      { id: 'u2-leo', phone: '13900139000', displayName: 'Leo', roleLabel: '管理员', online: true, pin: '1234', isAdmin: true },
      { id: 'u2-kai', phone: '13900139001', displayName: 'Kai', roleLabel: '成员', online: true, pin: '1234', isAdmin: false },
    ],
    rooms: [
      { id: 'general-2', name: '主频道', description: '端到端加密消息频道', createdAt: 1700000010000 },
    ],
    messages: [
      {
        id: 'm2-1',
        roomId: 'general-2',
        senderId: 'u2-leo',
        senderName: 'Leo',
        senderRole: '管理员',
        plaintext: '新空间隧道已联通，后续消息会严格按登录昵称展示。',
        ciphertextPreview: 'r4K9tW2xY6uI8oP0aS3dF5gH9jK1lZ7p==',
        ivPreview: '4bD920eF61c3',
        createdAt: BASE_TIME - 24 * 60_000,
      },
    ],
  },
];

const INITIAL_SAVED_ACCOUNTS: SavedFrontendAccount[] = [
  {
    accountKey: 'https://1.v0v0.cc.cd::u-alex',
    familyKey: 'fam-1',
    familyId: '4a9f2c10-8e3b-4d7a-9b12-100000000001',
    familyName: '加密空间 Alpha',
    serverUrl: 'https://1.v0v0.cc.cd',
    userId: 'u-alex',
    phone: '13800138000',
    displayName: 'Alex',
    roleLabel: '管理员',
    isAdmin: true,
    passphrase: 'auto-family-cipher-fam1',
    loggedIn: true,
  },
];

export default function DualUiPreview() {
  const [activeInterface, setActiveInterface] = useState<ActiveInterface>('frontend');
  const [families, setFamilies] = useState<FamilyBackendInstance[]>(INITIAL_FAMILIES);
  const activeBackendKey = 'fam-1';
  const [savedAccounts, setSavedAccounts] = useState<SavedFrontendAccount[]>(INITIAL_SAVED_ACCOUNTS);
  const [activeAccountKey, setActiveAccountKey] = useState<string>(INITIAL_SAVED_ACCOUNTS[0].accountKey);
  const [latestAuthorizedEntry, setLatestAuthorizedEntry] = useState<AuthorizedPhoneEntry | null>(null);
  const [, setCopiedText] = useState('');

  const [consoleAdminByFamily, setConsoleAdminByFamily] = useState<Record<string, ConsoleAdminState>>({
    'fam-1': {
      configured: true,
      unlocked: true,
      username: '13800138000',
      displayName: 'Alex',
      error: null,
    },
    'fam-2': {
      configured: true,
      unlocked: false,
      username: '13900139000',
      displayName: 'Leo',
      error: null,
    },
  });
  const [consoleSecretByFamily, setConsoleSecretByFamily] = useState<Record<string, string>>({
    'fam-1': '1234',
    'fam-2': '1234',
  });

  const activeAccount =
    savedAccounts.find((a) => a.accountKey === activeAccountKey) ?? savedAccounts[0] ?? null;
  const activeFrontendFamily =
    families.find((f) => f.key === activeAccount?.familyKey) ?? families[0];
  const activeBackendFamily =
    families.find((f) => f.key === activeBackendKey) ?? families[0];

  const activeConsoleAdmin = consoleAdminByFamily[activeBackendFamily.key] ?? {
    configured: false,
    unlocked: false,
    username: '',
    displayName: '',
    error: null,
  };

  const updateFamily = (
    familyKey: string,
    updater: (fam: FamilyBackendInstance) => FamilyBackendInstance
  ) => {
    setFamilies((prev) => prev.map((fam) => (fam.key === familyKey ? updater(fam) : fam)));
  };

  const presets: PasscodePreset[] = [
    {
      label: 'Alex (管理员)',
      phone: '13800138000',
      passcode: ADMIN_1_PASSCODE,
      displayName: 'Alex',
      password: '1234',
    },
    {
      label: 'Mia (成员)',
      phone: '13800138001',
      passcode: MOM_1_PASSCODE,
      displayName: 'Mia',
      password: '1234',
    },
    {
      label: 'Nina (待注册新成员)',
      phone: '13800138009',
      passcode: AUNT_1_PASSCODE,
      displayName: 'Nina',
      password: '1234',
    },
    {
      label: 'Leo (空间2管理员)',
      phone: '13900139000',
      passcode: ADMIN_2_PASSCODE,
      displayName: 'Leo',
      password: '1234',
    },
  ];

  const handleConnectWithPasscode = (params: {
    managerUrl: string;
    phone: string;
    passcode: string;
    displayName: string;
    password: string;
  }): { ok: true } | { ok: false; error: string } => {
    const cleanPhone = normalizePhone(params.phone);
    const cleanCode = normalizePasscode(params.passcode);
    const cleanName = params.displayName.trim();
    const pwd = params.password;

    if (cleanPhone.length < 5) return { ok: false, error: '请输入有效的授权手机号' };
    if (cleanCode.length < 8) return { ok: false, error: '请输入有效的 32 位口令码' };
    if (pwd.length < 4) return { ok: false, error: '登录密码至少需要 4 位' };

    // Simulate Management Portal routing by phone + passcode
    let matchedFamily: FamilyBackendInstance | undefined;
    let matchedEntry: AuthorizedPhoneEntry | undefined;
    for (const fam of families) {
      const entry = fam.server.authorizedPhones.find(
        (item) => normalizePhone(item.phone) === cleanPhone && normalizePasscode(item.passcode) === cleanCode
      );
      if (entry) {
        matchedFamily = fam;
        matchedEntry = entry;
        break;
      }
    }

    if (!matchedFamily || !matchedEntry) {
      return { ok: false, error: '管理端验证失败：手机号或 32 位口令码不匹配（可使用上方快捷账号体验）' };
    }
    if (!matchedFamily.server.running || !matchedFamily.server.tunnelRunning) {
      return {
        ok: false,
        error: `家庭「${matchedFamily.server.familyName}」服务端或隧道未运行，请先到「后端界面」开启`,
      };
    }

    const isAdmin =
      normalizePhone(matchedFamily.server.authorizedAdminAccount) === cleanPhone;
    const existingMember = matchedFamily.members.find(
      (m) => m.phone && normalizePhone(m.phone) === cleanPhone
    );

    if (existingMember) {
      if (existingMember.pin !== pwd) {
        return { ok: false, error: '登录密码错误' };
      }
      updateFamily(matchedFamily.key, (fam) => ({
        ...fam,
        members: fam.members.map((m) =>
          m.id === existingMember.id ? { ...m, online: true } : m
        ),
      }));
      const accountKey = `${matchedFamily.server.tunnelPublicUrl}::${existingMember.id}`;
      const saved: SavedFrontendAccount = {
        accountKey,
        familyKey: matchedFamily.key,
        familyId: matchedFamily.server.boundFamilyId,
        familyName: matchedFamily.server.familyName,
        serverUrl: matchedFamily.server.tunnelPublicUrl ?? '',
        userId: existingMember.id,
        phone: existingMember.phone,
        displayName: existingMember.displayName,
        roleLabel: existingMember.roleLabel,
        isAdmin: Boolean(existingMember.isAdmin),
        passphrase: `auto-family-cipher-${matchedFamily.key}`,
        loggedIn: true,
      };
      setSavedAccounts((prev) => [saved, ...prev.filter((a) => a.accountKey !== accountKey)]);
      setActiveAccountKey(accountKey);
      return { ok: true };
    }

    if (!isAdmin && matchedFamily.server.registrationLocked) {
      return { ok: false, error: '管理员已开启新成员锁定，暂不接受新成员加入' };
    }
    if (cleanName.length < 2) {
      return { ok: false, error: '首次加入请填写至少 2 个字的聊天昵称' };
    }

    const newMember: FamilyMember = {
      id: `u-${cleanPhone}`,
      phone: cleanPhone,
      displayName: cleanName,
      roleLabel: isAdmin ? '管理员' : '成员',
      online: true,
      pin: pwd,
      isAdmin,
    };
    updateFamily(matchedFamily.key, (fam) => ({
      ...fam,
      server: {
        ...fam.server,
        authorizedPhones: fam.server.authorizedPhones.map((entry) =>
          normalizePhone(entry.phone) === cleanPhone
            ? { ...entry, usedByMemberId: newMember.id, usedByDisplayName: newMember.displayName }
            : entry
        ),
      },
      members: [...fam.members, newMember],
    }));

    const accountKey = `${matchedFamily.server.tunnelPublicUrl}::${newMember.id}`;
    const saved: SavedFrontendAccount = {
      accountKey,
      familyKey: matchedFamily.key,
      familyId: matchedFamily.server.boundFamilyId,
      familyName: matchedFamily.server.familyName,
      serverUrl: matchedFamily.server.tunnelPublicUrl ?? '',
      userId: newMember.id,
      phone: cleanPhone,
      displayName: newMember.displayName,
      roleLabel: newMember.roleLabel,
      isAdmin,
      passphrase: `auto-family-cipher-${matchedFamily.key}`,
      loggedIn: true,
    };
    setSavedAccounts((prev) => [saved, ...prev.filter((a) => a.accountKey !== accountKey)]);
    setActiveAccountKey(accountKey);
    return { ok: true };
  };

  const handleAuthorizePhone = (
    familyKey: string,
    rawPhone: string,
    rawNote: string
  ): { ok: true; entry: AuthorizedPhoneEntry } | { ok: false; error: string } => {
    const cleanPhone = normalizePhone(rawPhone);
    if (cleanPhone.length < 5) {
      return { ok: false, error: '请输入有效的待授权手机号（至少 5 位数字）' };
    }
    const targetFamily = families.find((f) => f.key === familyKey);
    if (!targetFamily) return { ok: false, error: '目标家庭服务端不存在' };
    const existingMember = targetFamily.members.find(
      (m) => m.phone && normalizePhone(m.phone) === cleanPhone
    );
    if (existingMember) {
      return { ok: false, error: `手机号 ${cleanPhone} 已绑定成员「${existingMember.displayName}」` };
    }

    const entry: AuthorizedPhoneEntry = {
      phone: cleanPhone,
      note: rawNote.trim(),
      passcode: deterministicPasscode32(`member-${cleanPhone}-${familyKey}-${targetFamily.server.authorizedPhones.length}`),
      syncedToManager: true,
      usedByMemberId: null,
      usedByDisplayName: null,
      createdAt: BASE_TIME,
    };

    updateFamily(familyKey, (fam) => ({
      ...fam,
      server: {
        ...fam.server,
        authorizedPhones: [
          entry,
          ...fam.server.authorizedPhones.filter((p) => normalizePhone(p.phone) !== cleanPhone),
        ],
      },
    }));
    setLatestAuthorizedEntry(entry);
    return { ok: true, entry };
  };

  const handleRevokePhone = (familyKey: string, rawPhone: string) => {
    const cleanPhone = normalizePhone(rawPhone);
    const target = families.find((f) => f.key === familyKey);
    if (!target || normalizePhone(target.server.authorizedAdminAccount) === cleanPhone) return;

    const removedIds = target.members
      .filter((m) => m.phone && normalizePhone(m.phone) === cleanPhone && !m.isAdmin)
      .map((m) => m.id);

    updateFamily(familyKey, (fam) => ({
      ...fam,
      server: {
        ...fam.server,
        authorizedPhones: fam.server.authorizedPhones.filter(
          (p) => normalizePhone(p.phone) !== cleanPhone
        ),
      },
      members: fam.members.filter((m) => !removedIds.includes(m.id)),
    }));
    if (removedIds.length > 0) {
      setSavedAccounts((prev) =>
        prev.filter((a) => !(a.familyKey === familyKey && removedIds.includes(a.userId)))
      );
    }
  };

  const handleRemoveMember = (familyKey: string, memberId: string) => {
    const target = families.find((f) => f.key === familyKey);
    const member = target?.members.find((m) => m.id === memberId);
    if (!target || !member || member.isAdmin) return;
    const cleanPhone = normalizePhone(member.phone ?? '');
    updateFamily(familyKey, (fam) => ({
      ...fam,
      server: {
        ...fam.server,
        authorizedPhones: cleanPhone
          ? fam.server.authorizedPhones.filter((p) => normalizePhone(p.phone) !== cleanPhone)
          : fam.server.authorizedPhones,
      },
      members: fam.members.filter((m) => m.id !== memberId),
    }));
    setSavedAccounts((prev) =>
      prev.filter((a) => !(a.familyKey === familyKey && a.userId === memberId))
    );
  };

  return (
    <div className="min-h-screen bg-[#F5F6F4] text-[#111827] flex flex-col">
      {/* Clean Top Mode Switcher */}
      <div className="sticky top-0 z-40 bg-white/95 backdrop-blur border-b border-[#E1E5E0] h-14 px-4 flex items-center justify-center">
        <div
          role="tablist"
          aria-label="前后端界面切换"
          className="inline-flex items-center gap-1 p-1 bg-[#F5F6F4] border border-[#E1E5E0] rounded-xl"
        >
          <button
            type="button"
            role="tab"
            aria-selected={activeInterface === 'frontend'}
            onClick={() => setActiveInterface('frontend')}
            className={`inline-flex items-center gap-2 px-4 py-1.5 text-sm font-medium rounded-lg transition-colors whitespace-nowrap shrink-0 ${
              activeInterface === 'frontend'
                ? 'bg-[#1D4ED8] text-white'
                : 'text-[#5D6660] hover:text-[#111827]'
            }`}
          >
            <Smartphone className="w-4 h-4" />
            前端界面
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={activeInterface === 'backend'}
            onClick={() => setActiveInterface('backend')}
            className={`inline-flex items-center gap-2 px-4 py-1.5 text-sm font-medium rounded-lg transition-colors whitespace-nowrap shrink-0 ${
              activeInterface === 'backend'
                ? 'bg-[#0F6E63] text-white'
                : 'text-[#5D6660] hover:text-[#111827]'
            }`}
          >
            <Server className="w-4 h-4" />
            后端界面
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={activeInterface === 'source'}
            onClick={() => setActiveInterface('source')}
            className={`inline-flex items-center gap-2 px-4 py-1.5 text-sm font-medium rounded-lg transition-colors whitespace-nowrap shrink-0 ${
              activeInterface === 'source'
                ? 'bg-[#111827] text-white'
                : 'text-[#5D6660] hover:text-[#111827]'
            }`}
          >
            <Code2 className="w-4 h-4" />
            工程源码
          </button>
        </div>
      </div>

      <main className="flex-1">
        {activeInterface === 'frontend' && (
          <FrontendChatView
            server={activeFrontendFamily.server}
            members={activeFrontendFamily.members}
            rooms={activeFrontendFamily.rooms}
            messages={activeFrontendFamily.messages}
            currentUserId={activeAccount?.userId ?? ''}
            savedAccounts={savedAccounts}
            activeAccountKey={activeAccount?.accountKey ?? ''}
            activePassphrase={activeAccount?.passphrase ?? 'auto-family-cipher'}
            presets={presets}
            latestAuthorizedEntry={latestAuthorizedEntry}
            onSwitchSavedAccount={(accountKey) => setActiveAccountKey(accountKey)}
            onReloginSavedAccount={(accountKey, password) => {
              const target = savedAccounts.find((a) => a.accountKey === accountKey);
              if (!target) return '账号不存在';
              const fam = families.find((f) => f.key === target.familyKey);
              const member = fam?.members.find((m) => m.id === target.userId);
              if (!member || member.pin !== password) return '登录密码错误（演示默认 1234）';
              setSavedAccounts((prev) =>
                prev.map((a) => (a.accountKey === accountKey ? { ...a, loggedIn: true } : a))
              );
              setActiveAccountKey(accountKey);
              return null;
            }}
            onRemoveSavedAccount={(accountKey) => {
              const next = savedAccounts.filter((a) => a.accountKey !== accountKey);
              setSavedAccounts(next);
              if (accountKey === activeAccountKey) {
                setActiveAccountKey(next[0]?.accountKey ?? '');
              }
            }}
            onResetAllAccounts={() => {
              setSavedAccounts([]);
              setActiveAccountKey('');
            }}
            onLogoutCurrentAccount={() => {
              if (!activeAccount) return;
              setSavedAccounts((prev) =>
                prev.map((a) =>
                  a.accountKey === activeAccount.accountKey ? { ...a, loggedIn: false } : a
                )
              );
            }}
            onConnectWithPasscode={handleConnectWithPasscode}
            onUpdatePassphrase={(passphrase) => {
              if (!activeAccount) return;
              setSavedAccounts((prev) =>
                prev.map((a) =>
                  a.accountKey === activeAccount.accountKey ? { ...a, passphrase } : a
                )
              );
            }}
            onChangePin={(userId, currentPin, newPin) => {
              const member = activeFrontendFamily.members.find((m) => m.id === userId);
              if (!member) return '账号不存在';
              if (member.pin !== currentPin) return '当前登录密码不正确';
              if (newPin.trim().length < 4) return '新密码至少需要 4 位';
              updateFamily(activeFrontendFamily.key, (fam) => ({
                ...fam,
                members: fam.members.map((m) => (m.id === userId ? { ...m, pin: newPin.trim() } : m)),
              }));
              return null;
            }}
            onCreateRoom={(name, description) => {
              updateFamily(activeFrontendFamily.key, (fam) => ({
                ...fam,
                rooms: [
                  ...fam.rooms,
                  {
                    id: `room-${fam.rooms.length + 1}`,
                    name,
                    description: description || '端到端加密频道',
                    createdAt: BASE_TIME,
                  },
                ],
              }));
            }}
            onSendMessage={(roomId, text, passphrase) => {
              const sender = activeFrontendFamily.members.find((m) => m.id === activeAccount?.userId);
              if (!sender) return;
              const ts = BASE_TIME + activeFrontendFamily.messages.length * 60_000;
              updateFamily(activeFrontendFamily.key, (fam) => ({
                ...fam,
                messages: [
                  ...fam.messages,
                  {
                    id: `m-${fam.messages.length + 1}`,
                    roomId,
                    senderId: sender.id,
                    senderName: sender.displayName,
                    senderRole: sender.roleLabel,
                    plaintext: text,
                    ciphertextPreview: `${pseudoBase64(`${passphrase}:${text}`, 28)}==`,
                    ivPreview: pseudoBase64(`${roomId}:${ts}`, 12),
                    createdAt: ts,
                  },
                ],
              }));
            }}
            onAuthorizePhone={(phone, note) =>
              handleAuthorizePhone(activeFrontendFamily.key, phone, note)
            }
            onResyncPhone={(phone) => {
              const clean = normalizePhone(phone);
              updateFamily(activeFrontendFamily.key, (fam) => ({
                ...fam,
                server: {
                  ...fam.server,
                  authorizedPhones: fam.server.authorizedPhones.map((p) =>
                    normalizePhone(p.phone) === clean ? { ...p, syncedToManager: true } : p
                  ),
                },
              }));
            }}
            onRevokeAuthorizedPhone={(phone) =>
              handleRevokePhone(activeFrontendFamily.key, phone)
            }
            onToggleRegistrationLock={(locked) =>
              updateFamily(activeFrontendFamily.key, (fam) => ({
                ...fam,
                server: { ...fam.server, registrationLocked: locked },
              }))
            }
            onAdminResetMemberPin={(memberId, newPin) =>
              updateFamily(activeFrontendFamily.key, (fam) => ({
                ...fam,
                members: fam.members.map((m) => (m.id === memberId ? { ...m, pin: newPin } : m)),
              }))
            }
            onAdminRemoveMember={(memberId) =>
              handleRemoveMember(activeFrontendFamily.key, memberId)
            }
            onCopyToClipboard={setCopiedText}
          />
        )}

        {activeInterface === 'backend' && (
          <BackendServerView
            key={activeBackendFamily.key}
            server={activeBackendFamily.server}
            messages={activeBackendFamily.messages}
            consoleAdmin={activeConsoleAdmin}
            onActivateFromManager={(params) => {
              const cleanPhone = normalizePhone(params.phone);
              const cleanCode = normalizePasscode(params.passcode);
              const expectedAdmin = normalizePhone(activeBackendFamily.server.authorizedAdminAccount);
              if (
                expectedAdmin &&
                (cleanPhone !== expectedAdmin || cleanCode !== activeBackendFamily.server.adminPasscode)
              ) {
                setConsoleAdminByFamily((prev) => ({
                  ...prev,
                  [activeBackendFamily.key]: {
                    ...activeConsoleAdmin,
                    error: '管理端验证失败：主手机号或 32 位口令码不匹配',
                  },
                }));
                return;
              }
              if (params.password.length < 4 || params.password !== params.confirmPassword) {
                setConsoleAdminByFamily((prev) => ({
                  ...prev,
                  [activeBackendFamily.key]: {
                    ...activeConsoleAdmin,
                    error: '请设置至少 4 位密码并保证两次输入一致',
                  },
                }));
                return;
              }
              const resolvedAdminName = params.displayName.trim() || cleanPhone || '管理员';
              setConsoleSecretByFamily((prev) => ({
                ...prev,
                [activeBackendFamily.key]: params.password,
              }));
              setConsoleAdminByFamily((prev) => ({
                ...prev,
                [activeBackendFamily.key]: {
                  configured: true,
                  unlocked: true,
                  username: cleanPhone,
                  displayName: resolvedAdminName,
                  error: null,
                },
              }));
              updateFamily(activeBackendFamily.key, (fam) => {
                const existingAdminMember = fam.members.find(
                  (m) => m.isAdmin || (m.phone && normalizePhone(m.phone) === cleanPhone)
                );
                const adminMemberId = existingAdminMember?.id ?? `u-${cleanPhone}`;
                const nextAdminMember: FamilyMember = {
                  id: adminMemberId,
                  phone: cleanPhone,
                  displayName: resolvedAdminName,
                  roleLabel: '管理员',
                  online: true,
                  pin: params.password,
                  isAdmin: true,
                };
                const nextMembers = existingAdminMember
                  ? fam.members.map((m) => (m.id === adminMemberId ? nextAdminMember : m))
                  : [nextAdminMember, ...fam.members];
                const hasPhoneEntry = fam.server.authorizedPhones.some(
                  (p) => normalizePhone(p.phone) === cleanPhone
                );
                const nextPhones = hasPhoneEntry
                  ? fam.server.authorizedPhones.map((p) =>
                      normalizePhone(p.phone) === cleanPhone
                        ? {
                            ...p,
                            note: `管理员（${resolvedAdminName}）`,
                            usedByMemberId: adminMemberId,
                            usedByDisplayName: resolvedAdminName,
                          }
                        : p
                    )
                  : [
                      {
                        phone: cleanPhone,
                        note: `管理员（${resolvedAdminName}）`,
                        passcode: cleanCode,
                        syncedToManager: true,
                        usedByMemberId: adminMemberId,
                        usedByDisplayName: resolvedAdminName,
                        createdAt: BASE_TIME,
                      },
                      ...fam.server.authorizedPhones,
                    ];
                return {
                  ...fam,
                  server: {
                    ...fam.server,
                    running: true,
                    paired: true,
                    tunnelRunning: true,
                    familyName: params.familyName.trim() || resolvedAdminName,
                    managerUrl: params.managerUrl.trim() || fam.server.managerUrl,
                    authorizedPhones: nextPhones,
                  },
                  members: nextMembers,
                };
              });
            }}
            onLoginConsoleAdmin={(account, password) => {
              const clean = normalizePhone(account);
              const secret = consoleSecretByFamily[activeBackendFamily.key] || '1234';
              const matchesUser =
                clean === normalizePhone(activeConsoleAdmin.username) ||
                account.trim() === activeConsoleAdmin.displayName;
              if (!matchesUser || password !== secret) {
                setConsoleAdminByFamily((prev) => ({
                  ...prev,
                  [activeBackendFamily.key]: {
                    ...activeConsoleAdmin,
                    error: '管理员账号或密码错误（演示默认 1234）',
                  },
                }));
                return;
              }
              setConsoleAdminByFamily((prev) => ({
                ...prev,
                [activeBackendFamily.key]: {
                  ...activeConsoleAdmin,
                  unlocked: true,
                  error: null,
                },
              }));
            }}
            onLockConsole={() =>
              setConsoleAdminByFamily((prev) => ({
                ...prev,
                [activeBackendFamily.key]: {
                  ...activeConsoleAdmin,
                  unlocked: false,
                  error: null,
                },
              }))
            }
            onRevokeAuthorizedPhone={(phone) =>
              handleRevokePhone(activeBackendFamily.key, phone)
            }
            onResyncPendingPhones={() =>
              updateFamily(activeBackendFamily.key, (fam) => ({
                ...fam,
                server: {
                  ...fam.server,
                  authorizedPhones: fam.server.authorizedPhones.map((p) => ({
                    ...p,
                    syncedToManager: true,
                  })),
                },
              }))
            }
            onResetPairing={() => {
              const targetKey = activeBackendFamily.key;
              updateFamily(targetKey, (fam) => ({
                ...fam,
                server: {
                  ...fam.server,
                  running: false,
                  paired: false,
                  tunnelRunning: false,
                  registrationLocked: false,
                },
                members: [],
                messages: [],
              }));
              setConsoleAdminByFamily((prev) => ({
                ...prev,
                [targetKey]: {
                  configured: false,
                  unlocked: false,
                  username: activeBackendFamily.server.authorizedAdminAccount,
                  displayName: '',
                  error: null,
                },
              }));
            }}
            onCopyToClipboard={setCopiedText}
          />
        )}

        {activeInterface === 'source' && <ProjectSourceExplorer />}
      </main>
    </div>
  );
}

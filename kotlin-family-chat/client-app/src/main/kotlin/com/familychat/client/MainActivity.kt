package com.familychat.client

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockReset
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.familychat.client.data.SavedFamilyAccount
import com.familychat.client.ui.ChatUiState
import com.familychat.client.ui.ChatViewModel
import com.familychat.client.ui.ClientRoute
import com.familychat.client.ui.DecryptedMessage
import com.familychat.shared.HearthProtocol
import com.familychat.shared.MemberDto
import com.familychat.shared.RoomDto
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val HearthCanvas = Color(0xFFF5F6F4)
private val HearthSurface = Color(0xFFFFFFFF)
private val HearthInset = Color(0xFFEEF1EE)
private val HearthBorder = Color(0xFFE1E5E0)
private val HearthInk = Color(0xFF111827)
private val HearthMuted = Color(0xFF5D6660)
private val HearthAccent = Color(0xFF1D4ED8)
private val HearthAccentSoft = Color(0xFFE8EFFD)
private val HearthDarkHero = Color(0xFF111827)

private val ClientColorScheme = lightColorScheme(
    primary = HearthAccent,
    onPrimary = Color.White,
    primaryContainer = HearthAccentSoft,
    onPrimaryContainer = Color(0xFF1E3A8A),
    background = HearthCanvas,
    surface = HearthSurface,
    surfaceVariant = HearthInset,
    onSurface = HearthInk,
    onSurfaceVariant = HearthMuted,
    outline = HearthBorder,
    error = Color(0xFFB91C1C),
    errorContainer = Color(0xFFFEE2E2)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = ClientColorScheme) {
                val vm: ChatViewModel = viewModel()
                val state by vm.uiState.collectAsState()
                HearthClientApp(state = state, viewModel = vm)
            }
        }
    }
}

@Composable
private fun HearthSheet(
    modifier: Modifier = Modifier,
    color: Color = HearthSurface,
    borderColor: Color = HearthBorder,
    contentPadding: PaddingValues = PaddingValues(20.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = color,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content
        )
    }
}

@Composable
private fun HearthField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String = "",
    keyboardType: KeyboardType = KeyboardType.Text,
    isPassword: Boolean = false,
    monospace: Boolean = false,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = if (placeholder.isNotBlank()) {
            { Text(placeholder, color = HearthMuted.copy(alpha = 0.65f)) }
        } else null,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
        textStyle = if (monospace) {
            MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
        } else {
            MaterialTheme.typography.bodyMedium
        },
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = HearthAccent,
            unfocusedBorderColor = HearthBorder,
            focusedContainerColor = Color(0xFFFAFBF9),
            unfocusedContainerColor = Color(0xFFFAFBF9)
        ),
        singleLine = true,
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
private fun HearthClientApp(state: ChatUiState, viewModel: ChatViewModel) {
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.error) {
        val err = state.error ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(err)
        viewModel.clearError()
    }

    LaunchedEffect(state.notice) {
        val notice = state.notice ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(notice)
        viewModel.clearNotice()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
            when (state.route) {
                ClientRoute.CONNECT -> ConnectScreen(
                    state = state,
                    onConnectWithPasscode = viewModel::connectAndAuthWithPasscode,
                    onReloginSavedAccount = viewModel::reloginSavedAccount,
                    onTestManagerHealth = viewModel::checkManagerHealth,
                    onSwitchAccount = viewModel::switchAccount,
                    onRemoveAccount = viewModel::removeSavedAccount,
                    onCancelAddAccount = viewModel::cancelAddAccount,
                    onResetSavedConfig = viewModel::resetConnection
                )

                ClientRoute.ROOMS -> RoomsScreen(
                    state = state,
                    onOpenRoom = viewModel::openRoom,
                    onCreateRoom = viewModel::createRoom,
                    onChangePin = viewModel::changePin,
                    onUpdatePassphrase = viewModel::updateFamilyPassphrase,
                    onOpenAdminConsole = viewModel::openAdminConsole,
                    onSwitchAccount = viewModel::switchAccount,
                    onReloginSavedAccount = viewModel::reloginSavedAccount,
                    onStartAddAccount = viewModel::startAddAccount,
                    onRemoveAccount = viewModel::removeSavedAccount,
                    onLogout = viewModel::logout
                )

                ClientRoute.ADMIN_CONSOLE -> AdminConsoleScreen(
                    state = state,
                    onBack = viewModel::closeAdminConsole,
                    onRefresh = viewModel::refreshAdminConsole,
                    onAuthorizePhone = viewModel::authorizePhone,
                    onResyncPhone = viewModel::resyncAuthorizedPhone,
                    onRevokeAuthorizedPhone = viewModel::revokeAuthorizedPhone,
                    onToggleLock = viewModel::toggleRegistrationLock,
                    onResetMemberPin = viewModel::adminResetPin,
                    onRemoveMember = viewModel::adminRemoveMember
                )

                ClientRoute.CHAT -> ChatScreen(
                    state = state,
                    onBack = viewModel::backToRooms,
                    onUpdatePassphrase = viewModel::updateFamilyPassphrase,
                    onSend = viewModel::sendMessage
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConnectScreen(
    state: ChatUiState,
    onConnectWithPasscode: (String, String, String, String, String) -> Unit,
    onReloginSavedAccount: (SavedFamilyAccount, String) -> Unit,
    onTestManagerHealth: (String) -> Unit,
    onSwitchAccount: (String) -> Unit,
    onRemoveAccount: (String) -> Unit,
    onCancelAddAccount: () -> Unit,
    onResetSavedConfig: () -> Unit
) {
    var managerUrl by remember(state.managerUrl) {
        mutableStateOf(state.managerUrl.ifBlank { HearthProtocol.DEFAULT_MANAGER_URL })
    }
    var phone by remember(state.addingAccount) { mutableStateOf("") }
    var passcode by remember(state.addingAccount) { mutableStateOf("") }
    var displayName by remember(state.addingAccount) { mutableStateOf("") }
    var password by remember(state.addingAccount) { mutableStateOf("") }
    var showAdvanced by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }
    var showResetAllConfirm by remember { mutableStateOf(false) }
    var reloginTarget by remember { mutableStateOf<SavedFamilyAccount?>(null) }
    var reloginPassword by remember { mutableStateOf("") }

    Scaffold(
        containerColor = HearthCanvas,
        topBar = {
            if (state.addingAccount && state.currentUser != null && state.token.isNotBlank()) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = HearthCanvas),
                    navigationIcon = {
                        IconButton(onClick = onCancelAddAccount) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回当前家庭")
                        }
                    },
                    title = { Text("接入新家庭", fontWeight = FontWeight.SemiBold) }
                )
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(HearthDarkHero),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Text(
                            text = "HearthChat",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = HearthInk
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (state.addingAccount) "接入新的家庭聊天室" else "家庭私密加密空间",
                        fontSize = 26.sp,
                        lineHeight = 32.sp,
                        fontWeight = FontWeight.Bold,
                        color = HearthInk
                    )
                    Text(
                        text = "使用授权手机号与 32 位口令码，自动接通专属家庭加密域名。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = HearthMuted
                    )
                }
            }

            if (state.savedAccounts.isNotEmpty()) {
                item {
                    HearthSheet(contentPadding = PaddingValues(16.dp)) {
                        Text(
                            text = "已保存的家庭（${state.savedAccounts.size}）",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = HearthInk
                        )
                        Column {
                            state.savedAccounts.forEachIndexed { idx, account ->
                                SavedAccountRow(
                                    account = account,
                                    isCurrent = account.accountKey == state.activeAccountKey && account.token.isNotBlank(),
                                    enabled = !state.loading,
                                    onSelect = {
                                        if (account.token.isNotBlank()) {
                                            onSwitchAccount(account.accountKey)
                                        } else if (account.serverUrl.isNotBlank() &&
                                            (account.phone.isNotBlank() || account.displayName.isNotBlank())
                                        ) {
                                            reloginPassword = ""
                                            reloginTarget = account
                                        }
                                    },
                                    onRemove = { onRemoveAccount(account.accountKey) }
                                )
                                if (idx < state.savedAccounts.lastIndex) {
                                    HorizontalDivider(color = HearthBorder)
                                }
                            }
                        }
                    }
                }
            }

            item {
                HearthSheet {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "口令码登录或注册",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = HearthInk
                        )
                        Text(
                            text = "管理员和成员均使用各自独立的 32 位口令码接入",
                            style = MaterialTheme.typography.bodySmall,
                            color = HearthMuted
                        )
                    }

                    HearthField(
                        value = phone,
                        onValueChange = {
                            phone = it
                            localError = null
                        },
                        label = "授权手机号",
                        placeholder = "例如 13800138000",
                        keyboardType = KeyboardType.Phone
                    )

                    HearthField(
                        value = passcode,
                        onValueChange = {
                            passcode = it
                            localError = null
                        },
                        label = "32 位口令码",
                        placeholder = "粘贴管理端或管理员发放的 32 位口令",
                        monospace = true
                    )

                    HearthField(
                        value = displayName,
                        onValueChange = {
                            displayName = it
                            localError = null
                        },
                        label = "聊天昵称（首次加入必填，已注册可留空）",
                        placeholder = "请设置您的聊天昵称"
                    )

                    HearthField(
                        value = password,
                        onValueChange = {
                            password = it
                            localError = null
                        },
                        label = "登录密码（至少 4 位）",
                        isPassword = true
                    )

                    localError?.let { msg ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    Button(
                        onClick = {
                            val cleanPhone = HearthProtocol.normalizePhone(phone)
                            val cleanPasscode = HearthProtocol.normalizePasscode(passcode)
                            when {
                                cleanPhone.length < 5 ->
                                    localError = "请输入有效的授权手机号（至少 5 位）"
                                cleanPasscode.length < 8 ->
                                    localError = "请粘贴有效的 32 位口令码"
                                password.length < 4 ->
                                    localError = "登录密码至少 4 位"
                                else -> {
                                    localError = null
                                    onConnectWithPasscode(
                                        managerUrl,
                                        cleanPhone,
                                        cleanPasscode,
                                        displayName,
                                        password
                                    )
                                }
                            }
                        },
                        enabled = !state.loading,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                    ) {
                        if (state.loading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("正在验证并切换家庭域名...", fontWeight = FontWeight.SemiBold)
                        } else {
                            Text("验证口令码并进入家庭", fontWeight = FontWeight.SemiBold)
                        }
                    }

                    HorizontalDivider(color = HearthBorder)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showAdvanced = !showAdvanced }
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "管理端地址与连通测试",
                            style = MaterialTheme.typography.bodySmall,
                            color = HearthMuted
                        )
                        Icon(
                            imageVector = if (showAdvanced) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null,
                            tint = HearthMuted
                        )
                    }

                    AnimatedVisibility(visible = showAdvanced) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            HearthField(
                                value = managerUrl,
                                onValueChange = { managerUrl = it },
                                label = "管理端地址",
                                monospace = true
                            )
                            OutlinedButton(
                                onClick = { onTestManagerHealth(managerUrl) },
                                enabled = !state.loading,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                            ) {
                                Text("检测管理端状态")
                            }
                        }
                    }
                }
            }

            if (state.serverUrl.isNotBlank() || state.savedAccounts.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        TextButton(
                            onClick = { showResetAllConfirm = true },
                            enabled = !state.loading
                        ) {
                            Text(
                                "清除本机保存的全部家庭账号",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }
    }

    reloginTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { reloginTarget = null },
            title = {
                Text(
                    text = "重新登录 ${target.familyName.ifBlank { target.serverUrl }}",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "账号：${target.displayName.ifBlank { target.phone }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = HearthMuted
                    )
                    HearthField(
                        value = reloginPassword,
                        onValueChange = { reloginPassword = it },
                        label = "输入登录密码",
                        isPassword = true
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val pwd = reloginPassword
                        val acc = target
                        reloginTarget = null
                        onReloginSavedAccount(acc, pwd)
                    },
                    enabled = !state.loading && reloginPassword.length >= 4
                ) { Text("登录") }
            },
            dismissButton = {
                TextButton(onClick = { reloginTarget = null }) { Text("取消") }
            }
        )
    }

    if (showResetAllConfirm) {
        AlertDialog(
            onDismissRequest = { showResetAllConfirm = false },
            title = { Text("清除全部已保存家庭？") },
            text = {
                Text(
                    text = "此操作会清除本机保存的全部 ${state.savedAccounts.size} 个家庭账号、连接域名与本地会话密钥，确定继续吗？",
                    style = MaterialTheme.typography.bodySmall,
                    color = HearthMuted
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetAllConfirm = false
                        onResetSavedConfig()
                    }
                ) { Text("确认清除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showResetAllConfirm = false }) { Text("取消") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RoomsScreen(
    state: ChatUiState,
    onOpenRoom: (RoomDto) -> Unit,
    onCreateRoom: (String, String) -> Unit,
    onChangePin: (String, String) -> Unit,
    onUpdatePassphrase: (String) -> Unit,
    onOpenAdminConsole: () -> Unit,
    onSwitchAccount: (String) -> Unit,
    onReloginSavedAccount: (SavedFamilyAccount, String) -> Unit,
    onStartAddAccount: () -> Unit,
    onRemoveAccount: (String) -> Unit,
    onLogout: () -> Unit
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var showSecurityDialog by remember { mutableStateOf(false) }
    var showAccountSwitcherDialog by remember { mutableStateOf(false) }
    var reloginTarget by remember { mutableStateOf<SavedFamilyAccount?>(null) }
    var reloginPassword by remember { mutableStateOf("") }
    val isAdmin = state.currentUser?.isAdmin == true

    Scaffold(
        containerColor = HearthCanvas,
        topBar = {
            Surface(color = HearthSurface, shadowElevation = 0.dp) {
                Column {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = HearthSurface),
                        title = {
                            Column(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { showAccountSwitcherDialog = true }
                                    .padding(vertical = 2.dp, horizontal = 4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = state.serverInfo?.familyName ?: "家庭频道",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Icon(
                                        imageVector = Icons.Default.SwapHoriz,
                                        contentDescription = "切换家庭",
                                        tint = HearthMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                val roleText = if (isAdmin) "管理员" else "成员"
                                val connText = if (state.wsConnected) "已连接" else "重连中"
                                Text(
                                    text = "${state.currentUser?.displayName ?: ""} · $roleText · $connText",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (state.wsConnected) HearthMuted else Color(0xFFB45309),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        },
                        actions = {
                            if (isAdmin) {
                                FilledTonalButton(
                                    onClick = onOpenAdminConsole,
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.padding(end = 4.dp)
                                ) {
                                    Icon(
                                        Icons.Default.AdminPanelSettings,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("授权", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                            IconButton(onClick = { showSecurityDialog = true }) {
                                Icon(Icons.Default.Key, contentDescription = "修改密码与安全设置")
                            }
                            IconButton(onClick = onLogout) {
                                Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = "退出当前登录")
                            }
                        }
                    )
                    HorizontalDivider(color = HearthBorder)
                }
            }
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showCreateDialog = true },
                shape = RoundedCornerShape(16.dp),
                containerColor = HearthAccent,
                contentColor = Color.White
            ) {
                Icon(Icons.Default.Add, contentDescription = "新建家庭频道")
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                val onlineNames = state.members.filter { it.online }.joinToString("、") { it.displayName }
                Text(
                    text = if (onlineNames.isNotBlank()) "当前在线：$onlineNames" else "暂无其他成员在线",
                    style = MaterialTheme.typography.bodySmall,
                    color = HearthMuted
                )
            }

            if (state.rooms.isEmpty()) {
                item {
                    HearthSheet {
                        Text("还没有聊天频道", fontWeight = FontWeight.SemiBold, color = HearthInk)
                        Text(
                            text = "点击右下角 + 创建一个家庭频道开始加密对话。",
                            style = MaterialTheme.typography.bodySmall,
                            color = HearthMuted
                        )
                    }
                }
            }

            items(state.rooms, key = { it.id }) { room ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = HearthSurface,
                    border = BorderStroke(1.dp, HearthBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenRoom(room) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 15.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(HearthAccentSoft),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = room.name.take(1),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = HearthAccent
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = room.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = HearthInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                room.lastMessageAt?.let { ts ->
                                    val timeStr = remember(ts) {
                                        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ts))
                                    }
                                    Text(
                                        text = timeStr,
                                        fontFamily = FontFamily.Monospace,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = HearthMuted
                                    )
                                }
                            }
                            Text(
                                text = room.description.ifBlank { "端到端加密家庭频道" },
                                style = MaterialTheme.typography.bodySmall,
                                color = HearthMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = HearthMuted.copy(alpha = 0.6f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }

    if (showSecurityDialog) {
        var securityTab by remember { mutableIntStateOf(0) }
        var currentPin by remember { mutableStateOf("") }
        var newPin by remember { mutableStateOf("") }
        var newPassphrase by remember(state.familyPassphrase) { mutableStateOf(state.familyPassphrase) }
        AlertDialog(
            onDismissRequest = { showSecurityDialog = false },
            title = { Text("账号安全设置", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = securityTab == 0,
                            onClick = { securityTab = 0 },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                        ) { Text("修改登录密码") }
                        SegmentedButton(
                            selected = securityTab == 1,
                            onClick = { securityTab = 1 },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                        ) { Text("端到端密钥") }
                    }
                    if (securityTab == 0) {
                        HearthField(
                            value = currentPin,
                            onValueChange = { currentPin = it },
                            label = "当前登录密码",
                            isPassword = true
                        )
                        HearthField(
                            value = newPin,
                            onValueChange = { newPin = it },
                            label = "新登录密码（至少 4 位）",
                            isPassword = true
                        )
                    } else {
                        Text(
                            text = "登录时已自动从家庭后端同步密钥；仅当提示解密异常时需手动核对。",
                            style = MaterialTheme.typography.bodySmall,
                            color = HearthMuted
                        )
                        HearthField(
                            value = newPassphrase,
                            onValueChange = { newPassphrase = it },
                            label = "端到端加密密钥（至少 4 位）",
                            isPassword = true
                        )
                    }
                }
            },
            confirmButton = {
                if (securityTab == 0) {
                    TextButton(
                        onClick = {
                            if (currentPin.isNotBlank() && newPin.length >= 4) {
                                onChangePin(currentPin, newPin)
                                showSecurityDialog = false
                            }
                        },
                        enabled = currentPin.isNotBlank() && newPin.length >= 4
                    ) { Text("确认修改") }
                } else {
                    TextButton(
                        onClick = {
                            if (newPassphrase.trim().length >= 4) {
                                onUpdatePassphrase(newPassphrase)
                                showSecurityDialog = false
                            }
                        },
                        enabled = newPassphrase.trim().length >= 4
                    ) { Text("更新密钥") }
                }
            },
            dismissButton = {
                TextButton(onClick = { showSecurityDialog = false }) { Text("取消") }
            }
        )
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("新建家庭私密频道", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HearthField(value = name, onValueChange = { name = it }, label = "频道名称", placeholder = "如：家庭相册通知")
                    HearthField(value = desc, onValueChange = { desc = it }, label = "用途说明 (可选)")
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (name.isNotBlank()) {
                            onCreateRoom(name, desc)
                            showCreateDialog = false
                        }
                    },
                    enabled = name.isNotBlank()
                ) { Text("创建") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("取消") }
            }
        )
    }

    if (showAccountSwitcherDialog) {
        AlertDialog(
            onDismissRequest = { showAccountSwitcherDialog = false },
            title = { Text("切换家庭与账号", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.savedAccounts.isEmpty()) {
                        Text(
                            text = "暂无其他已保存的家庭账号",
                            style = MaterialTheme.typography.bodySmall,
                            color = HearthMuted
                        )
                    } else {
                        state.savedAccounts.forEachIndexed { idx, account ->
                            SavedAccountRow(
                                account = account,
                                isCurrent = account.accountKey == state.activeAccountKey,
                                enabled = !state.loading,
                                onSelect = {
                                    showAccountSwitcherDialog = false
                                    if (account.token.isNotBlank()) {
                                        onSwitchAccount(account.accountKey)
                                    } else if (account.serverUrl.isNotBlank()) {
                                        reloginPassword = ""
                                        reloginTarget = account
                                    }
                                },
                                onRemove = { onRemoveAccount(account.accountKey) }
                            )
                            if (idx < state.savedAccounts.lastIndex) {
                                HorizontalDivider(color = HearthBorder)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showAccountSwitcherDialog = false
                        onStartAddAccount()
                    }
                ) {
                    Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("加入新家庭")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAccountSwitcherDialog = false }) { Text("关闭") }
            }
        )
    }

    reloginTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { reloginTarget = null },
            title = { Text("重新登录 ${target.familyName.ifBlank { target.serverUrl }}", fontWeight = FontWeight.Bold) },
            text = {
                HearthField(
                    value = reloginPassword,
                    onValueChange = { reloginPassword = it },
                    label = "登录密码",
                    isPassword = true
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val pwd = reloginPassword
                        val acc = target
                        reloginTarget = null
                        onReloginSavedAccount(acc, pwd)
                    },
                    enabled = !state.loading && reloginPassword.length >= 4
                ) { Text("登录") }
            },
            dismissButton = {
                TextButton(onClick = { reloginTarget = null }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun SavedAccountRow(
    account: SavedFamilyAccount,
    isCurrent: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit,
    onRemove: () -> Unit
) {
    val familyTitle = account.familyName.ifBlank {
        account.expectedFamilyId.ifBlank { account.serverUrl }
    }
    val memberLabel = buildString {
        append(account.displayName.ifBlank { account.phone.ifBlank { "待登录" } })
        if (account.isAdmin) append(" · 管理员") else if (account.roleLabel.isNotBlank()) append(" · ${account.roleLabel}")
        if (account.token.isBlank()) append(" · 需密码重登")
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onSelect)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (isCurrent) HearthAccent else HearthInset),
            contentAlignment = Alignment.Center
        ) {
            if (isCurrent) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "当前",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            } else {
                Text(
                    text = familyTitle.take(1),
                    fontWeight = FontWeight.Bold,
                    color = HearthInk
                )
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = familyTitle,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isCurrent) HearthAccent else HearthInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = memberLabel,
                style = MaterialTheme.typography.bodySmall,
                color = HearthMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onRemove, enabled = enabled) {
            Icon(
                imageVector = Icons.Default.Delete,
                contentDescription = "移除账号",
                tint = HearthMuted.copy(alpha = 0.7f)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AdminConsoleScreen(
    state: ChatUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onAuthorizePhone: (String, String) -> Unit,
    onResyncPhone: (String) -> Unit,
    onRevokeAuthorizedPhone: (String) -> Unit,
    onToggleLock: (Boolean) -> Unit,
    onResetMemberPin: (String, String) -> Unit,
    onRemoveMember: (String) -> Unit
) {
    val overview = state.adminOverview
    val clipboard = LocalClipboardManager.current
    var authPhoneInput by remember { mutableStateOf("") }
    var authNoteInput by remember { mutableStateOf("") }
    var resettingMember by remember { mutableStateOf<MemberDto?>(null) }
    var deletingMember by remember { mutableStateOf<MemberDto?>(null) }
    var newPinInput by remember { mutableStateOf("") }

    Scaffold(
        containerColor = HearthCanvas,
        topBar = {
            Surface(color = HearthSurface) {
                Column {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = HearthSurface),
                        navigationIcon = {
                            IconButton(onClick = onBack) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回频道")
                            }
                        },
                        title = {
                            Column {
                                Text("家庭授权管理", fontWeight = FontWeight.Bold)
                                Text(
                                    text = "生成成员专属 32 位口令码并同步管理端",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HearthMuted
                                )
                            }
                        },
                        actions = {
                            IconButton(onClick = onRefresh, enabled = !state.loading) {
                                Icon(Icons.Default.Refresh, contentDescription = "刷新成员与白名单")
                            }
                        }
                    )
                    HorizontalDivider(color = HearthBorder)
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            if (overview != null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = HearthDarkHero,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = overview.familyName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = state.serverUrl,
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF93C5FD)
                            )
                            HorizontalDivider(color = Color(0xFF1F2937))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("成员 ${overview.memberCount}", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = Color(0xFFD1D5DB))
                                Text("授权 ${overview.authorizedPhones.size}", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = Color(0xFFD1D5DB))
                                Text("频道 ${overview.roomCount}", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = Color(0xFFD1D5DB))
                                Text("密文 ${overview.messageCount}", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = Color(0xFFD1D5DB))
                            }
                        }
                    }
                }

                item {
                    HearthSheet {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("授权新成员手机号", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                text = "每位成员分配独立 32 位口令码（与管理员口令隔离），保存后自动同步管理端。",
                                style = MaterialTheme.typography.bodySmall,
                                color = HearthMuted
                            )
                        }

                        HearthField(
                            value = authPhoneInput,
                            onValueChange = { authPhoneInput = it },
                            label = "成员手机号",
                            placeholder = "例如 13612345678",
                            keyboardType = KeyboardType.Phone
                        )
                        HearthField(
                            value = authNoteInput,
                            onValueChange = { authNoteInput = it },
                            label = "成员备注（可选）"
                        )

                        Button(
                            onClick = {
                                val clean = HearthProtocol.normalizePhone(authPhoneInput)
                                if (clean.length >= 5) {
                                    onAuthorizePhone(clean, authNoteInput.trim())
                                    authPhoneInput = ""
                                    authNoteInput = ""
                                }
                            },
                            enabled = !state.loading && HearthProtocol.normalizePhone(authPhoneInput).length >= 5,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                        ) {
                            Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("生成 32 位口令码并同步", fontWeight = FontWeight.SemiBold)
                        }

                        state.latestAuthorizedPhone?.let { latest ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color(0xFFECFDF5),
                                border = BorderStroke(1.dp, Color(0xFFA7F3D0)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "新口令 · ${latest.phone}",
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF065F46)
                                        )
                                        Text(
                                            text = if (latest.syncedToManager) "已同步管理端" else "待同步管理端",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (latest.syncedToManager) Color(0xFF15803D) else Color(0xFFB45309)
                                        )
                                    }
                                    Text(
                                        text = latest.passcode,
                                        fontFamily = FontFamily.Monospace,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = HearthInk
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = {
                                                clipboard.setText(
                                                    AnnotatedString("手机号：${latest.phone}\n32位口令码：${latest.passcode}")
                                                )
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("复制账号与口令")
                                        }
                                        if (!latest.syncedToManager) {
                                            OutlinedButton(
                                                onClick = { onResyncPhone(latest.phone) },
                                                enabled = !state.loading,
                                                shape = RoundedCornerShape(12.dp)
                                            ) { Text("重试同步") }
                                        }
                                    }
                                }
                            }
                        }

                        if (overview.authorizedPhones.isNotEmpty()) {
                            HorizontalDivider(color = HearthBorder)
                            Text(
                                text = "授权白名单（${overview.authorizedPhones.size}）",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            val normAdminPhone = HearthProtocol.normalizePhone(
                                state.serverInfo?.authorizedAdminAccount.orEmpty()
                            )
                            Column {
                                overview.authorizedPhones.forEachIndexed { idx, entry ->
                                    val isAdminPhone = normAdminPhone.isNotBlank() &&
                                        HearthProtocol.normalizePhone(entry.phone) == normAdminPhone
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(
                                                    text = if (isAdminPhone) "${entry.phone}（管理员）" else entry.phone,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = HearthInk
                                                )
                                                if (!isAdminPhone) {
                                                    Text(
                                                        text = if (entry.syncedToManager) "已同步" else "未同步",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = if (entry.syncedToManager) Color(0xFF15803D) else Color(0xFFB45309)
                                                    )
                                                }
                                            }
                                            val noteText = if (entry.note.isNotBlank()) "${entry.note} · " else ""
                                            val statusText = if (!entry.usedByDisplayName.isNullOrBlank()) {
                                                "已激活：${entry.usedByDisplayName}"
                                            } else {
                                                "待成员首次注册"
                                            }
                                            Text(
                                                text = "$noteText$statusText",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = HearthMuted
                                            )
                                            if (!isAdminPhone && entry.passcode.isNotBlank()) {
                                                Text(
                                                    text = entry.passcode,
                                                    fontFamily = FontFamily.Monospace,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = HearthMuted,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        if (!isAdminPhone) {
                                            Row {
                                                if (entry.passcode.isNotBlank()) {
                                                    IconButton(
                                                        onClick = {
                                                            clipboard.setText(
                                                                AnnotatedString("手机号：${entry.phone}\n32位口令码：${entry.passcode}")
                                                            )
                                                        }
                                                    ) {
                                                        Icon(Icons.Default.ContentCopy, contentDescription = "复制口令", tint = HearthMuted)
                                                    }
                                                }
                                                if (!entry.syncedToManager) {
                                                    IconButton(
                                                        onClick = { onResyncPhone(entry.phone) },
                                                        enabled = !state.loading
                                                    ) {
                                                        Icon(Icons.Default.Refresh, contentDescription = "重试同步", tint = Color(0xFFB45309))
                                                    }
                                                }
                                                IconButton(
                                                    onClick = { onRevokeAuthorizedPhone(entry.phone) },
                                                    enabled = !state.loading
                                                ) {
                                                    Icon(Icons.Default.Delete, contentDescription = "撤销授权", tint = MaterialTheme.colorScheme.error)
                                                }
                                            }
                                        }
                                    }
                                    if (idx < overview.authorizedPhones.lastIndex) {
                                        HorizontalDivider(color = HearthBorder)
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    HearthSheet {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("锁定新成员加入", fontWeight = FontWeight.SemiBold, color = HearthInk)
                                Text(
                                    text = "全员到齐后开启，锁定期间仅允许已注册成员登录",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HearthMuted
                                )
                            }
                            Switch(
                                checked = overview.registrationLocked,
                                onCheckedChange = onToggleLock,
                                enabled = !state.loading
                            )
                        }

                        if (state.members.isNotEmpty()) {
                            HorizontalDivider(color = HearthBorder)
                            Text(
                                text = "已加入家庭成员（${state.members.size}）",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Column {
                                state.members.forEachIndexed { idx, member ->
                                    val isSelf = member.id == state.currentUser?.id
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = member.displayName + if (member.isAdmin) " · 管理员" else "",
                                                fontWeight = FontWeight.Medium,
                                                color = HearthInk
                                            )
                                            val phonePart = if (member.phone.isNotBlank()) " · ${member.phone}" else ""
                                            Text(
                                                text = "${member.roleLabel}$phonePart · " + if (member.online) "在线" else "离线",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = HearthMuted
                                            )
                                        }
                                        Row {
                                            IconButton(
                                                onClick = {
                                                    resettingMember = member
                                                    newPinInput = ""
                                                }
                                            ) {
                                                Icon(Icons.Default.LockReset, contentDescription = "重置登录密码", tint = HearthMuted)
                                            }
                                            if (!isSelf && !member.isAdmin) {
                                                IconButton(onClick = { deletingMember = member }) {
                                                    Icon(
                                                        Icons.Default.Delete,
                                                        contentDescription = "移除成员",
                                                        tint = MaterialTheme.colorScheme.error
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (idx < state.members.lastIndex) {
                                        HorizontalDivider(color = HearthBorder)
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                item {
                    HearthSheet {
                        Text("正在加载管理控制台数据...", fontWeight = FontWeight.SemiBold, color = HearthInk)
                        Text(
                            text = "若网络波动未加载成功，可点击下方按钮重试。",
                            style = MaterialTheme.typography.bodySmall,
                            color = HearthMuted
                        )
                        Button(
                            onClick = onRefresh,
                            enabled = !state.loading,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(if (state.loading) "加载中..." else "重新加载")
                        }
                    }
                }
            }
        }
    }

    resettingMember?.let { member ->
        AlertDialog(
            onDismissRequest = { resettingMember = null },
            title = { Text("重置「${member.displayName}」的登录密码", fontWeight = FontWeight.Bold) },
            text = {
                HearthField(
                    value = newPinInput,
                    onValueChange = { newPinInput = it },
                    label = "新登录密码（至少 4 位）",
                    isPassword = true
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onResetMemberPin(member.id, newPinInput)
                        resettingMember = null
                        newPinInput = ""
                    },
                    enabled = newPinInput.trim().length >= 4
                ) { Text("确认重置") }
            },
            dismissButton = {
                TextButton(onClick = { resettingMember = null }) { Text("取消") }
            }
        )
    }

    deletingMember?.let { member ->
        AlertDialog(
            onDismissRequest = { deletingMember = null },
            title = { Text("移除家庭成员「${member.displayName}」？", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "移除后该成员将立即下线，同时从后端和管理端撤销其授权口令。",
                    style = MaterialTheme.typography.bodySmall,
                    color = HearthMuted
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRemoveMember(member.id)
                        deletingMember = null
                    }
                ) { Text("确认移除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deletingMember = null }) { Text("取消") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatScreen(
    state: ChatUiState,
    onBack: () -> Unit,
    onUpdatePassphrase: (String) -> Unit,
    onSend: (String) -> Unit
) {
    var draft by remember { mutableStateOf("") }
    var showPassphraseDialog by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val myUserId = state.currentUser?.id
    val hasDecryptError = state.messages.any { it.decryptFailed }

    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    Scaffold(
        containerColor = HearthCanvas,
        topBar = {
            Surface(color = HearthSurface) {
                Column {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = HearthSurface),
                        navigationIcon = {
                            IconButton(onClick = onBack) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                            }
                        },
                        title = {
                            Column {
                                Text(
                                    state.activeRoom?.name ?: "聊天",
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "端到端加密 · ${if (state.wsConnected) "实时在线" else "重连中"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HearthMuted
                                )
                            }
                        },
                        actions = {
                            IconButton(onClick = { showPassphraseDialog = true }) {
                                Icon(Icons.Default.Key, contentDescription = "端到端密钥设置")
                            }
                        }
                    )
                    HorizontalDivider(color = HearthBorder)
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (hasDecryptError) {
                Surface(
                    color = Color(0xFFFFFBEB),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showPassphraseDialog = true }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "部分历史消息无法解密，点击核对本机加密密钥。",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF92400E),
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "核对密钥",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFB45309)
                        )
                    }
                }
                HorizontalDivider(color = Color(0xFFFDE68A))
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(state.messages, key = { it.id }) { msg ->
                    MessageBubble(
                        message = msg,
                        isMine = msg.senderId == myUserId
                    )
                }
            }

            HorizontalDivider(color = HearthBorder)
            Surface(color = HearthSurface) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        placeholder = { Text("输入家庭加密消息...", color = HearthMuted.copy(alpha = 0.7f)) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(22.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = HearthAccent,
                            unfocusedBorderColor = HearthBorder,
                            focusedContainerColor = HearthCanvas,
                            unfocusedContainerColor = HearthCanvas
                        ),
                        maxLines = 4
                    )
                    val canSend = draft.isNotBlank()
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(if (canSend) HearthAccent else HearthInset)
                            .clickable(enabled = canSend) {
                                val textToSend = draft
                                onSend(textToSend)
                                if (state.wsConnected) {
                                    draft = ""
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Send,
                            contentDescription = "发送",
                            tint = if (canSend) Color.White else HearthMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }

    if (showPassphraseDialog) {
        var newPassphrase by remember(state.familyPassphrase) { mutableStateOf(state.familyPassphrase) }
        AlertDialog(
            onDismissRequest = { showPassphraseDialog = false },
            title = { Text("端到端加密密钥", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "登录时系统已自动同步密钥，仅在异常解密失败时才需手动核对更新。",
                        style = MaterialTheme.typography.bodySmall,
                        color = HearthMuted
                    )
                    HearthField(
                        value = newPassphrase,
                        onValueChange = { newPassphrase = it },
                        label = "端到端加密密钥",
                        isPassword = true
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newPassphrase.trim().length >= 4) {
                            onUpdatePassphrase(newPassphrase)
                            showPassphraseDialog = false
                        }
                    },
                    enabled = newPassphrase.trim().length >= 4
                ) { Text("保存并解密") }
            },
            dismissButton = {
                TextButton(onClick = { showPassphraseDialog = false }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun MessageBubble(message: DecryptedMessage, isMine: Boolean) {
    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Bottom
    ) {
        if (!isMine) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(HearthAccentSoft),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = message.senderName.take(1),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = HearthAccent
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
        }

        Column(horizontalAlignment = if (isMine) Alignment.End else Alignment.Start) {
            val timeText = timeFormat.format(Date(message.createdAt))
            val senderLabel = if (message.senderRole == "管理员") {
                "${message.senderName} · 管理员 · $timeText"
            } else {
                "${message.senderName} · $timeText"
            }
            Text(
                text = senderLabel,
                style = MaterialTheme.typography.labelSmall,
                color = HearthMuted
            )
            Spacer(modifier = Modifier.height(4.dp))
            Surface(
                shape = if (isMine) {
                    RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 4.dp)
                } else {
                    RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 4.dp, bottomEnd = 18.dp)
                },
                color = when {
                    message.decryptFailed -> MaterialTheme.colorScheme.errorContainer
                    isMine -> HearthAccent
                    else -> HearthSurface
                },
                border = if (!isMine && !message.decryptFailed) {
                    BorderStroke(1.dp, HearthBorder)
                } else null,
                modifier = Modifier.widthIn(max = 285.dp)
            ) {
                Text(
                    text = message.text,
                    modifier = Modifier.padding(horizontal = 15.dp, vertical = 11.dp),
                    color = if (isMine && !message.decryptFailed) Color.White else HearthInk,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

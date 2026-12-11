package com.familychat.client

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockReset
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.familychat.client.data.SavedFamilyAccount
import com.familychat.client.ui.ChatUiState
import com.familychat.client.ui.ChatViewModel
import com.familychat.client.ui.ClientRoute
import com.familychat.client.ui.DecryptedMessage
import com.familychat.shared.HearthProtocol
import com.familychat.shared.MemberDto
import com.familychat.shared.RoomDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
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

private fun isDomainOrUuidLabel(value: String, serverUrl: String): Boolean {
    val trimmed = value.trim()
    if (trimmed.isBlank()) return true
    val host = serverUrl.trim()
        .removePrefix("https://")
        .removePrefix("http://")
        .substringBefore("/")
        .substringBefore(":")
    if (host.isNotBlank() && trimmed.equals(host, ignoreCase = true)) return true
    if (trimmed.contains("://") || trimmed.contains(".")) return true
    val uuidRegex = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
    return uuidRegex.matches(trimmed)
}

private fun orderedAccountNumber(
    accountKey: String,
    savedAccounts: List<SavedFamilyAccount>
): Int {
    val ordered = savedAccounts.sortedBy { it.accountKey }
    val idx = ordered.indexOfFirst { it.accountKey == accountKey }
    return if (idx >= 0) idx + 1 else 1
}

private fun formatFamilyLabel(
    account: SavedFamilyAccount?,
    savedAccounts: List<SavedFamilyAccount>,
    fallbackName: String = "",
    fallbackServerUrl: String = ""
): String {
    if (savedAccounts.size > 1) {
        val active = account ?: savedAccounts.firstOrNull()
        val num = if (active != null) orderedAccountNumber(active.accountKey, savedAccounts) else 1
        return "家庭 $num"
    }
    val rawName = (account?.familyName ?: fallbackName).trim()
    val url = account?.serverUrl ?: fallbackServerUrl
    return if (!isDomainOrUuidLabel(rawName, url)) rawName else "我的家庭"
}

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

    val scope = rememberCoroutineScope()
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
                    onSwitchAccount = viewModel::switchAccount,
                    onCancelAddAccount = viewModel::cancelAddAccount
                )

                ClientRoute.ROOMS, ClientRoute.CHAT -> RoomsScreen(
                    state = state,
                    onSelectRoom = viewModel::selectRoom,
                    onSend = viewModel::sendMessage,
                    onSendVoice = viewModel::sendVoiceMessage,
                    onSendImage = viewModel::sendImageMessage,
                    onShowHint = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                    onOpenAdminConsole = viewModel::openAdminConsole,
                    onSwitchAccount = viewModel::switchAccount,
                    onReloginSavedAccount = viewModel::reloginSavedAccount,
                    onStartAddAccount = viewModel::startAddAccount,
                    onLogout = viewModel::logout
                )

                ClientRoute.ADMIN_CONSOLE -> AdminConsoleScreen(
                    state = state,
                    onBack = viewModel::closeAdminConsole,
                    onRefresh = viewModel::refreshAdminConsole,
                    onAuthorizePhone = viewModel::authorizePhone,
                    onResyncPhone = viewModel::resyncAuthorizedPhone,
                    onRevokeAuthorizedPhone = viewModel::revokeAuthorizedPhone,
                    onUpdateRoomConfig = viewModel::updateRoomConfig,
                    onResetMemberPin = viewModel::adminResetPin,
                    onRemoveMember = viewModel::adminRemoveMember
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
    onSwitchAccount: (String) -> Unit,
    onCancelAddAccount: () -> Unit
) {
    val managerUrl = state.managerUrl.ifBlank { HearthProtocol.DEFAULT_MANAGER_URL }
    var phone by remember(state.addingAccount) { mutableStateOf("") }
    var passcode by remember(state.addingAccount) { mutableStateOf("") }
    var displayName by remember(state.addingAccount) { mutableStateOf("") }
    var password by remember(state.addingAccount) { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }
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
                val orderedAccounts = state.savedAccounts.sortedBy { it.accountKey }
                item {
                    HearthSheet(contentPadding = PaddingValues(16.dp)) {
                        Text(
                            text = "已保存的家庭（${orderedAccounts.size}）",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = HearthInk
                        )
                        Column {
                            orderedAccounts.forEachIndexed { idx, account ->
                                SavedAccountRow(
                                    account = account,
                                    familyTitle = formatFamilyLabel(account, state.savedAccounts),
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
                                    }
                                )
                                if (idx < orderedAccounts.lastIndex) {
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
                }
            }
        }
    }

    reloginTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { reloginTarget = null },
            title = {
                Text(
                    text = "重新登录 ${formatFamilyLabel(target, state.savedAccounts)}",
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
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RoomsScreen(
    state: ChatUiState,
    onSelectRoom: (RoomDto) -> Unit,
    onSend: (String) -> Unit,
    onSendVoice: (Int, String) -> Unit,
    onSendImage: (String, String, String) -> Unit,
    onShowHint: (String) -> Unit,
    onOpenAdminConsole: () -> Unit,
    onSwitchAccount: (String) -> Unit,
    onReloginSavedAccount: (SavedFamilyAccount, String) -> Unit,
    onStartAddAccount: () -> Unit,
    onLogout: () -> Unit
) {
    var showSettingsMenu by remember { mutableStateOf(false) }
    var showAccountSwitcherDialog by remember { mutableStateOf(false) }
    var reloginTarget by remember { mutableStateOf<SavedFamilyAccount?>(null) }
    var reloginPassword by remember { mutableStateOf("") }
    var draft by remember { mutableStateOf("") }
    var pendingImageBase64 by remember { mutableStateOf<String?>(null) }
    var pendingImageMimeType by remember { mutableStateOf("image/jpeg") }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isRecording by remember { mutableStateOf(false) }
    var cancelVoicePending by remember { mutableStateOf(false) }
    var recordingSeconds by remember { mutableIntStateOf(0) }
    var playingMessageId by remember { mutableStateOf<String?>(null) }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val isAdmin = state.currentUser?.isAdmin == true
    val myUserId = state.currentUser?.id
    val hasDecryptError = state.messages.any { it.decryptFailed }
    val activeAccount = state.savedAccounts.firstOrNull { it.accountKey == state.activeAccountKey }
    val topBarTitle = if (state.savedAccounts.size > 1) {
        val num = if (activeAccount != null) {
            orderedAccountNumber(activeAccount.accountKey, state.savedAccounts)
        } else 1
        "家庭 $num（${state.savedAccounts.size}）"
    } else {
        formatFamilyLabel(
            account = activeAccount,
            savedAccounts = state.savedAccounts,
            fallbackName = state.serverInfo?.familyName.orEmpty(),
            fallbackServerUrl = state.serverUrl
        )
    }

    val mediaRecorderHolder = remember { arrayOfNulls<MediaRecorder>(1) }
    val recordingFileHolder = remember { arrayOfNulls<File>(1) }
    val mediaPlayerHolder = remember { arrayOfNulls<MediaPlayer>(1) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            onShowHint("需要麦克风权限才能发送语音消息")
        }
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val encoded = encodeImageUriToBase64(context, uri)
            if (encoded == null) {
                onShowHint("无法读取该图片，请换一张再试")
            } else {
                pendingImageMimeType = encoded.first
                pendingImageBase64 = encoded.second
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { mediaRecorderHolder[0]?.stop() }
            runCatching { mediaRecorderHolder[0]?.release() }
            mediaRecorderHolder[0] = null
            runCatching { mediaPlayerHolder[0]?.stop() }
            runCatching { mediaPlayerHolder[0]?.release() }
            mediaPlayerHolder[0] = null
        }
    }

    LaunchedEffect(state.messages.size, state.activeRoom?.id) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    LaunchedEffect(isRecording) {
        if (isRecording) {
            recordingSeconds = 1
            while (isRecording) {
                delay(1000)
                if (isRecording) {
                    recordingSeconds += 1
                }
            }
        } else {
            recordingSeconds = 0
        }
    }

    fun toggleVoicePlayback(messageId: String, base64Audio: String) {
        if (playingMessageId == messageId) {
            runCatching { mediaPlayerHolder[0]?.stop() }
            runCatching { mediaPlayerHolder[0]?.release() }
            mediaPlayerHolder[0] = null
            playingMessageId = null
            return
        }
        runCatching { mediaPlayerHolder[0]?.stop() }
        runCatching { mediaPlayerHolder[0]?.release() }
        mediaPlayerHolder[0] = null
        if (base64Audio.isBlank()) {
            onShowHint("该语音片段为空")
            return
        }
        runCatching {
            val bytes = Base64.decode(base64Audio, Base64.NO_WRAP)
            val tempFile = File(context.cacheDir, "voice_play_${messageId.hashCode()}.m4a")
            tempFile.writeBytes(bytes)
            val player = MediaPlayer().apply {
                setDataSource(tempFile.absolutePath)
                setOnCompletionListener {
                    playingMessageId = null
                    runCatching { release() }
                    if (mediaPlayerHolder[0] === this) {
                        mediaPlayerHolder[0] = null
                    }
                }
                prepare()
                start()
            }
            mediaPlayerHolder[0] = player
            playingMessageId = messageId
        }.onFailure {
            playingMessageId = null
            onShowHint("播放语音失败")
        }
    }

    Scaffold(
        containerColor = HearthCanvas,
        topBar = {
            Surface(color = HearthSurface, shadowElevation = 0.dp) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val displayRooms = state.rooms.ifEmpty {
                            listOf(
                                RoomDto(
                                    id = HearthProtocol.ROOM_ID_FAMILY,
                                    name = "家庭",
                                    description = "家庭日常沟通交流，默认全体成员可见",
                                    createdAt = 1L,
                                    isPublic = false,
                                    visibleToAll = true,
                                    channelKey = HearthProtocol.CHANNEL_KEY_FAMILY,
                                    aiEnabled = false
                                ),
                                RoomDto(
                                    id = HearthProtocol.ROOM_ID_HOMEWORK,
                                    name = "作业",
                                    description = "发送孩子作业题目或拍照，开启 AI 后自动生成通俗辅导",
                                    createdAt = 2L,
                                    isPublic = false,
                                    visibleToAll = true,
                                    channelKey = HearthProtocol.CHANNEL_KEY_HOMEWORK,
                                    aiEnabled = true
                                ),
                                RoomDto(
                                    id = HearthProtocol.ROOM_ID_TABLE,
                                    name = "表格",
                                    description = "发送图片或杂乱文本，开启 AI 后自动整理成规范表格",
                                    createdAt = 3L,
                                    isPublic = false,
                                    visibleToAll = true,
                                    channelKey = HearthProtocol.CHANNEL_KEY_TABLE,
                                    aiEnabled = true
                                ),
                                RoomDto(
                                    id = HearthProtocol.ROOM_ID_TASKS,
                                    name = "任务",
                                    description = "家庭待办分工与事项提醒",
                                    createdAt = 4L,
                                    isPublic = false,
                                    visibleToAll = true,
                                    channelKey = HearthProtocol.CHANNEL_KEY_TASKS,
                                    aiEnabled = false
                                ),
                                RoomDto(
                                    id = HearthProtocol.ROOM_ID_PRIVATE,
                                    name = "私密",
                                    description = "私密交流频道，可在授权管理中指定可见成员",
                                    createdAt = 5L,
                                    isPublic = false,
                                    visibleToAll = false,
                                    channelKey = HearthProtocol.CHANNEL_KEY_PRIVATE,
                                    aiEnabled = false
                                )
                            )
                        }
                        LazyRow(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            items(displayRooms, key = { it.id }) { room ->
                                val isSelected = room.id == (state.activeRoom?.id ?: displayRooms.firstOrNull()?.id)
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isSelected) HearthAccent else HearthInset,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onSelectRoom(room) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = room.name,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isSelected) Color.White else HearthInk,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (room.aiEnabled) {
                                            Text(
                                                text = "AI",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isSelected) Color(0xFFBFDBFE) else Color(0xFF0F6E63)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Box {
                            IconButton(onClick = { showSettingsMenu = true }) {
                                Icon(
                                    imageVector = Icons.Default.Settings,
                                    contentDescription = "设置与菜单",
                                    tint = HearthInk
                                )
                            }
                            DropdownMenu(
                                expanded = showSettingsMenu,
                                onDismissRequest = { showSettingsMenu = false },
                                containerColor = HearthSurface
                            ) {
                                val roleText = if (isAdmin) "管理员" else "成员"
                                val connText = if (state.wsConnected) "已连接" else "重连中"
                                Column(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = topBarTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = HearthInk
                                    )
                                    Text(
                                        text = "${state.currentUser?.displayName ?: ""} · $roleText · $connText",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (state.wsConnected) HearthMuted else Color(0xFFB45309)
                                    )
                                }
                                HorizontalDivider(color = HearthBorder)
                                DropdownMenuItem(
                                    text = { Text("切换家庭与账号", color = HearthInk) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.SwapHoriz,
                                            contentDescription = null,
                                            tint = HearthAccent
                                        )
                                    },
                                    onClick = {
                                        showSettingsMenu = false
                                        showAccountSwitcherDialog = true
                                    }
                                )
                                if (isAdmin) {
                                    DropdownMenuItem(
                                        text = { Text("家庭授权管理", color = HearthInk) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Default.AdminPanelSettings,
                                                contentDescription = null,
                                                tint = HearthAccent
                                            )
                                        },
                                        onClick = {
                                            showSettingsMenu = false
                                            onOpenAdminConsole()
                                        }
                                    )
                                }
                                HorizontalDivider(color = HearthBorder)
                                DropdownMenuItem(
                                    text = { Text("退出当前登录", color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    },
                                    onClick = {
                                        showSettingsMenu = false
                                        onLogout()
                                    }
                                )
                            }
                        }
                    }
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
            // Online status strip
            val onlineNames = state.members.filter { it.online }.joinToString("、") { it.displayName }
            Surface(color = HearthCanvas) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (onlineNames.isNotBlank()) "当前在线：$onlineNames" else "暂无其他成员在线",
                        style = MaterialTheme.typography.bodySmall,
                        color = HearthMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "端到端加密",
                        style = MaterialTheme.typography.labelSmall,
                        color = HearthMuted
                    )
                }
            }

            if (hasDecryptError) {
                Surface(
                    color = Color(0xFFFFFBEB),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "部分历史消息无法解密",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF92400E),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
                HorizontalDivider(color = Color(0xFFFDE68A))
            }

            if (state.activeRoom?.aiEnabled == true) {
                val aiHintText = when (state.activeRoom.channelKey.ifBlank { state.activeRoom.id }) {
                    HearthProtocol.CHANNEL_KEY_HOMEWORK, HearthProtocol.ROOM_ID_HOMEWORK ->
                        "AI 作业辅导已开启：发送作业照片或文字题目，AI 将自动生成通俗易懂的讲解"
                    HearthProtocol.CHANNEL_KEY_TABLE, HearthProtocol.ROOM_ID_TABLE ->
                        "AI 表格整理已开启：发送图片或杂乱文本，AI 将自动整理成规范表格"
                    HearthProtocol.CHANNEL_KEY_TASKS, HearthProtocol.ROOM_ID_TASKS ->
                        "AI 任务助手已开启：发送事项后将自动整理任务清单"
                    else ->
                        "AI 模型已在该频道开启：发送图片或文字后将自动识别回复"
                }
                Surface(color = Color(0xFFECFDF5), modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = Color(0xFF0F6E63),
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = aiHintText,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF065F46),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                HorizontalDivider(color = Color(0xFFA7F3D0))
            }

            // Large central chat area
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (state.messages.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        HearthSheet {
                            Text(
                                text = state.activeRoom?.name ?: "家庭",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = HearthInk
                            )
                            Text(
                                text = state.activeRoom?.description?.takeIf { it.isNotBlank() }
                                    ?: "在下方输入文字、选择图片或长按右侧“长按录音”，与家人开始加密对话。",
                                style = MaterialTheme.typography.bodySmall,
                                color = HearthMuted
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(state.messages, key = { it.id }) { msg ->
                            MessageBubble(
                                message = msg,
                                isMine = msg.senderId == myUserId,
                                isPlayingVoice = playingMessageId == msg.id,
                                onToggleVoice = { base64 -> toggleVoicePlayback(msg.id, base64) },
                                onPreviewImage = { bmp -> previewBitmap = bmp }
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = HearthBorder)
            if (pendingImageBase64 != null) {
                val thumbBitmap = remember(pendingImageBase64) {
                    decodeBase64Bitmap(pendingImageBase64)
                }
                Surface(color = HearthSurface) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (thumbBitmap != null) {
                            Image(
                                bitmap = thumbBitmap.asImageBitmap(),
                                contentDescription = "待发送图片",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                        }
                        Text(
                            text = "已选择图片，可附带文字说明后点击发送",
                            style = MaterialTheme.typography.bodySmall,
                            color = HearthMuted,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { pendingImageBase64 = null },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "移除图片",
                                tint = HearthMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                HorizontalDivider(color = HearthBorder)
            }
            // Bottom composer: image button + shorter text input + wider right button ("长按录音" / "发送")
            Surface(color = HearthSurface) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = HearthCanvas,
                        border = BorderStroke(1.dp, HearthBorder),
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable { imagePickerLauncher.launch("image/*") }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "发送图片",
                                tint = HearthInk,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        placeholder = {
                            Text(
                                text = if (activeRoom?.aiEnabled == true) "输入消息或点 + 传图..." else "输入消息...",
                                color = HearthMuted.copy(alpha = 0.7f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(22.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = HearthAccent,
                            unfocusedBorderColor = HearthBorder,
                            focusedContainerColor = HearthCanvas,
                            unfocusedContainerColor = HearthCanvas
                        ),
                        maxLines = 3
                    )

                    if (draft.isNotBlank() || pendingImageBase64 != null) {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = HearthAccent,
                            modifier = Modifier
                                .widthIn(min = 112.dp)
                                .height(50.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .clickable {
                                    val imgB64 = pendingImageBase64
                                    val textToSend = draft
                                    if (imgB64 != null) {
                                        onSendImage(imgB64, pendingImageMimeType, textToSend)
                                    } else {
                                        onSend(textToSend)
                                    }
                                    if (state.wsConnected) {
                                        draft = ""
                                        pendingImageBase64 = null
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Send,
                                    contentDescription = "发送",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "发送",
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    } else {
                        val buttonColor = when {
                            isRecording && cancelVoicePending -> Color(0xFFB45309)
                            isRecording -> Color(0xFFDC2626)
                            else -> HearthAccent
                        }
                        val buttonLabel = when {
                            isRecording && cancelVoicePending -> "松开取消"
                            isRecording -> "松开发送 ${recordingSeconds}″"
                            else -> "长按录音"
                        }
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = buttonColor,
                            modifier = Modifier
                                .widthIn(min = 128.dp)
                                .height(50.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .pointerInput(state.wsConnected, state.activeRoom?.id) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        val granted = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.RECORD_AUDIO
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (!granted) {
                                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                            return@awaitEachGesture
                                        }
                                        if (!state.wsConnected) {
                                            onShowHint("当前连接重连中，请稍候再试")
                                            return@awaitEachGesture
                                        }

                                        val outFile = File(context.cacheDir, "voice_rec_${System.currentTimeMillis()}.m4a")
                                        val recorder = runCatching {
                                            val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                                MediaRecorder(context)
                                            } else {
                                                @Suppress("DEPRECATION")
                                                MediaRecorder()
                                            }
                                            r.setAudioSource(MediaRecorder.AudioSource.MIC)
                                            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                                            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                                            r.setAudioEncodingBitRate(32000)
                                            r.setAudioSamplingRate(16000)
                                            r.setOutputFile(outFile.absolutePath)
                                            r.prepare()
                                            r.start()
                                            r
                                        }.getOrNull()

                                        if (recorder == null) {
                                            onShowHint("无法启动录音，请检查麦克风占用")
                                            return@awaitEachGesture
                                        }

                                        mediaRecorderHolder[0] = recorder
                                        recordingFileHolder[0] = outFile
                                        val startTime = System.currentTimeMillis()
                                        cancelVoicePending = false
                                        isRecording = true

                                        try {
                                            while (true) {
                                                val event = awaitPointerEvent()
                                                val change = event.changes.firstOrNull { it.id == down.id }
                                                    ?: event.changes.firstOrNull()
                                                if (change == null || !change.pressed) {
                                                    break
                                                }
                                                cancelVoicePending = (change.position.y - down.position.y) < -90f
                                            }
                                        } finally {
                                            val elapsedMs = System.currentTimeMillis() - startTime
                                            val shouldCancel = cancelVoicePending
                                            isRecording = false
                                            cancelVoicePending = false
                                            runCatching { recorder.stop() }
                                            runCatching { recorder.release() }
                                            if (mediaRecorderHolder[0] === recorder) {
                                                mediaRecorderHolder[0] = null
                                            }
                                            if (!shouldCancel && elapsedMs >= 500L && outFile.exists() && outFile.length() > 0L) {
                                                val bytes = runCatching { outFile.readBytes() }.getOrNull()
                                                if (bytes != null && bytes.isNotEmpty()) {
                                                    val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                                                    val sec = ((elapsedMs + 500L) / 1000L).toInt().coerceAtLeast(1)
                                                    scope.launch { onSendVoice(sec, b64) }
                                                }
                                            } else if (!shouldCancel && elapsedMs < 500L) {
                                                onShowHint("长按按钮开始录音，松开发送")
                                            }
                                            runCatching { outFile.delete() }
                                        }
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Mic,
                                    contentDescription = "长按录音",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = buttonLabel,
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAccountSwitcherDialog) {
        val orderedAccounts = state.savedAccounts.sortedBy { it.accountKey }
        AlertDialog(
            onDismissRequest = { showAccountSwitcherDialog = false },
            title = { Text("切换家庭与账号", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (orderedAccounts.isEmpty()) {
                        Text(
                            text = "暂无其他已保存的家庭账号",
                            style = MaterialTheme.typography.bodySmall,
                            color = HearthMuted
                        )
                    } else {
                        orderedAccounts.forEachIndexed { idx, account ->
                            SavedAccountRow(
                                account = account,
                                familyTitle = formatFamilyLabel(account, state.savedAccounts),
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
                                }
                            )
                            if (idx < orderedAccounts.lastIndex) {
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
            title = { Text("重新登录 ${formatFamilyLabel(target, state.savedAccounts)}", fontWeight = FontWeight.Bold) },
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

    previewBitmap?.let { bmp ->
        AlertDialog(
            onDismissRequest = { previewBitmap = null },
            title = { Text("图片预览", fontWeight = FontWeight.Bold) },
            text = {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "图片预览",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
            },
            confirmButton = {
                TextButton(onClick = { previewBitmap = null }) { Text("关闭") }
            }
        )
    }
}

@Composable
private fun SavedAccountRow(
    account: SavedFamilyAccount,
    familyTitle: String,
    isCurrent: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit
) {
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
    onUpdateRoomConfig: (String, Boolean, List<String>, Boolean) -> Unit,
    onResetMemberPin: (String, String) -> Unit,
    onRemoveMember: (String) -> Unit
) {
    val overview = state.adminOverview
    val clipboard = LocalClipboardManager.current
    var authPhoneInput by remember { mutableStateOf("") }
    var authNoteInput by remember { mutableStateOf("") }
    var editingRoomConfig by remember { mutableStateOf<RoomDto?>(null) }
    var editVisibleToAll by remember { mutableStateOf(true) }
    var editSelectedMemberIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var editAiEnabled by remember { mutableStateOf(false) }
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
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("家庭频道权限与 AI 模型配置", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                text = "固定五个专用频道（家庭、作业、表格、任务、私密）；可为每个频道设置可见成员及是否允许调用 AI 模型。",
                                style = MaterialTheme.typography.bodySmall,
                                color = HearthMuted
                            )
                        }

                        if (state.rooms.isNotEmpty()) {
                            HorizontalDivider(color = HearthBorder)
                            Column {
                                state.rooms.forEachIndexed { idx, room ->
                                    val memberNamesMap = state.members.associateBy { it.id }
                                    val visibilityDesc = when {
                                        room.visibleToAll -> "全部家庭成员可见"
                                        room.visibleMemberIds.isEmpty() -> "仅管理员可见"
                                        else -> {
                                            val names = room.visibleMemberIds.mapNotNull { id ->
                                                memberNamesMap[id]?.displayName
                                            }
                                            if (names.isEmpty()) "指定成员可见（${room.visibleMemberIds.size}人）"
                                            else "仅以下成员可见：${names.joinToString("、")}"
                                        }
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(
                                                    text = room.name,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = HearthInk
                                                )
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = if (room.aiEnabled) Color(0xFFDCFCE7) else HearthInset
                                                ) {
                                                    Text(
                                                        text = if (room.aiEnabled) "已开启 AI" else "未开启 AI",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = if (room.aiEnabled) Color(0xFF15803D) else HearthMuted,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                            if (room.description.isNotBlank()) {
                                                Text(
                                                    text = room.description,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = HearthMuted,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Text(
                                                text = visibilityDesc,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (room.visibleToAll) Color(0xFF15803D) else HearthAccent
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                editingRoomConfig = room
                                                editVisibleToAll = room.visibleToAll
                                                editSelectedMemberIds = room.visibleMemberIds.toSet()
                                                editAiEnabled = room.aiEnabled
                                            },
                                            enabled = !state.loading
                                        ) {
                                            Icon(
                                                Icons.Default.Tune,
                                                contentDescription = "配置成员权限与 AI",
                                                tint = HearthAccent
                                            )
                                        }
                                    }
                                    if (idx < state.rooms.lastIndex) {
                                        HorizontalDivider(color = HearthBorder)
                                    }
                                }
                            }
                        }
                    }
                }

                if (state.members.isNotEmpty()) {
                    item {
                        HearthSheet {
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

    editingRoomConfig?.let { targetRoom ->
        val nonAdminMembers = state.members.filter { !it.isAdmin }
        val aiBehaviorDesc = when (targetRoom.channelKey) {
            HearthProtocol.CHANNEL_KEY_HOMEWORK -> "开启后，成员发送孩子作业照片或题目，AI 自动识别并生成通俗易懂的作业辅导"
            HearthProtocol.CHANNEL_KEY_TABLE -> "开启后，成员发送图片或杂乱文本，AI 自动整理为规范表格并发送到频道"
            HearthProtocol.CHANNEL_KEY_TASKS -> "开启后，成员发送待办事项或清单截图，AI 自动整理成家庭任务分工"
            else -> "开启后，该频道新消息与图片将自动调用 AI 助手识别并回复"
        }
        AlertDialog(
            onDismissRequest = { editingRoomConfig = null },
            title = { Text("配置「${targetRoom.name}」频道", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (editAiEnabled) Color(0xFFECFDF5) else HearthInset,
                        border = BorderStroke(1.dp, if (editAiEnabled) Color(0xFFA7F3D0) else HearthBorder)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "允许该频道调用 AI 模型",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = HearthInk
                                )
                                Text(
                                    text = aiBehaviorDesc,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = HearthMuted
                                )
                            }
                            Switch(
                                checked = editAiEnabled,
                                onCheckedChange = { editAiEnabled = it }
                            )
                        }
                    }

                    HorizontalDivider(color = HearthBorder)

                    Text(
                        text = "成员可见权限",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = HearthInk
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (editVisibleToAll) HearthAccent else HearthInset,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { editVisibleToAll = true }
                        ) {
                            Text(
                                text = "全部成员可见",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (editVisibleToAll) Color.White else HearthInk,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (!editVisibleToAll) HearthAccent else HearthInset,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { editVisibleToAll = false }
                        ) {
                            Text(
                                text = "指定成员可见",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (!editVisibleToAll) Color.White else HearthInk,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
                            )
                        }
                    }
                    if (!editVisibleToAll) {
                        if (nonAdminMembers.isEmpty()) {
                            Text(
                                text = "暂无已加入的普通成员，保存后仅管理员可见。",
                                style = MaterialTheme.typography.bodySmall,
                                color = HearthMuted
                            )
                        } else {
                            nonAdminMembers.forEach { member ->
                                val checked = editSelectedMemberIds.contains(member.id)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            editSelectedMemberIds = if (checked) {
                                                editSelectedMemberIds - member.id
                                            } else {
                                                editSelectedMemberIds + member.id
                                            }
                                        },
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = { isChecked ->
                                            editSelectedMemberIds = if (isChecked) {
                                                editSelectedMemberIds + member.id
                                            } else {
                                                editSelectedMemberIds - member.id
                                            }
                                        }
                                    )
                                    Text(
                                        text = member.displayName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = HearthInk
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateRoomConfig(
                            targetRoom.id,
                            editVisibleToAll,
                            if (editVisibleToAll) emptyList() else editSelectedMemberIds.toList(),
                            editAiEnabled
                        )
                        editingRoomConfig = null
                    }
                ) { Text("保存配置") }
            },
            dismissButton = {
                TextButton(onClick = { editingRoomConfig = null }) { Text("取消") }
            }
        )
    }
}

private const val VOICE_MSG_PREFIX = "__HEARTH_VOICE__:"
private const val IMAGE_MSG_PREFIX = "__HEARTH_IMAGE__:"

private data class ParsedImagePayload(
    val mimeType: String,
    val base64Data: String,
    val caption: String
)

private sealed interface MessageSegment {
    data class TextBlock(val text: String) : MessageSegment
    data class TableBlock(val headers: List<String>, val rows: List<List<String>>) : MessageSegment
}

private suspend fun encodeImageUriToBase64(context: Context, uri: Uri): Pair<String, String>? =
    withContext(Dispatchers.IO) {
        runCatching {
            val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@withContext null
            if (rawBytes.isEmpty()) return@withContext null
            val original = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
                ?: return@withContext null
            val maxEdge = 1024f
            val scale = minOf(maxEdge / original.width.coerceAtLeast(1), maxEdge / original.height.coerceAtLeast(1), 1f)
            val scaled = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    original,
                    (original.width * scale).toInt().coerceAtLeast(1),
                    (original.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                original
            }
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 78, out)
            if (scaled !== original) {
                scaled.recycle()
            }
            original.recycle()
            val bytes = out.toByteArray()
            if (bytes.isEmpty()) return@withContext null
            "image/jpeg" to Base64.encodeToString(bytes, Base64.NO_WRAP)
        }.getOrNull()
    }

private fun decodeBase64Bitmap(base64: String?): Bitmap? {
    if (base64.isNullOrBlank()) return null
    return runCatching {
        val decoded = Base64.decode(base64, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(decoded, 0, decoded.size)
    }.getOrNull()
}

private fun parseImagePayload(text: String): ParsedImagePayload? {
    if (!text.startsWith(IMAGE_MSG_PREFIX)) return null
    val rest = text.removePrefix(IMAGE_MSG_PREFIX)
    val pipeIdx = rest.indexOf('|')
    val headerPart = if (pipeIdx >= 0) rest.substring(0, pipeIdx) else rest
    val caption = if (pipeIdx >= 0) rest.substring(pipeIdx + 1).trim() else ""
    val semiIdx = headerPart.indexOf(';')
    val mimeType = if (semiIdx >= 0) headerPart.substring(0, semiIdx).ifBlank { "image/jpeg" } else "image/jpeg"
    val base64Data = if (semiIdx >= 0) headerPart.substring(semiIdx + 1) else headerPart
    return ParsedImagePayload(
        mimeType = mimeType,
        base64Data = base64Data.trim(),
        caption = caption
    )
}

private fun parsePipeCells(line: String): List<String> {
    return line.trim()
        .removePrefix("|")
        .removeSuffix("|")
        .split("|")
        .map { it.trim() }
}

private fun isMarkdownSeparatorLine(line: String): Boolean {
    val trimmed = line.trim()
    if (!trimmed.contains("|") || !trimmed.contains("-")) return false
    val cells = parsePipeCells(trimmed)
    return cells.isNotEmpty() && cells.all { cell ->
        cell.isNotEmpty() && cell.all { ch -> ch == '-' || ch == ':' || ch == ' ' }
    }
}

private fun splitMessageIntoSegments(text: String): List<MessageSegment> {
    val lines = text.lines()
    val segments = mutableListOf<MessageSegment>()
    val textBuffer = mutableListOf<String>()

    fun flushText() {
        val joined = textBuffer.joinToString("\n").trim()
        if (joined.isNotEmpty()) {
            segments += MessageSegment.TextBlock(joined)
        }
        textBuffer.clear()
    }

    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val nextLine = lines.getOrNull(i + 1)
        if (line.trim().contains("|") && nextLine != null && isMarkdownSeparatorLine(nextLine)) {
            val headers = parsePipeCells(line)
            if (headers.size >= 2) {
                flushText()
                val rows = mutableListOf<List<String>>()
                i += 2
                while (i < lines.size && lines[i].trim().startsWith("|") && lines[i].trim().contains("|")) {
                    val rowCells = parsePipeCells(lines[i])
                    if (rowCells.isNotEmpty()) {
                        val normalizedRow = List(headers.size) { colIdx ->
                            rowCells.getOrNull(colIdx).orEmpty()
                        }
                        rows += normalizedRow
                    }
                    i += 1
                }
                segments += MessageSegment.TableBlock(headers = headers, rows = rows)
                continue
            }
        }
        textBuffer += line
        i += 1
    }
    flushText()
    return if (segments.isEmpty()) listOf(MessageSegment.TextBlock(text)) else segments
}

@Composable
private fun MarkdownTableBlock(
    headers: List<String>,
    rows: List<List<String>>,
    isMine: Boolean
) {
    val borderColor = if (isMine) Color.White.copy(alpha = 0.28f) else HearthBorder
    val headerBg = if (isMine) Color.White.copy(alpha = 0.16f) else Color(0xFFF1F5F9)
    val rowBg = if (isMine) Color.White.copy(alpha = 0.06f) else Color.White
    val textColor = if (isMine) Color.White else HearthInk

    Column(
        modifier = Modifier
            .horizontalScroll(rememberScrollState())
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, borderColor, RoundedCornerShape(10.dp))
    ) {
        Row(modifier = Modifier.background(headerBg)) {
            headers.forEachIndexed { idx, header ->
                Text(
                    text = header.ifBlank { "-" },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = textColor,
                    modifier = Modifier
                        .widthIn(min = 76.dp, max = 140.dp)
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                )
                if (idx < headers.lastIndex) {
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(30.dp)
                            .background(borderColor)
                    )
                }
            }
        }
        rows.forEach { row ->
            HorizontalDivider(color = borderColor)
            Row(modifier = Modifier.background(rowBg)) {
                row.forEachIndexed { idx, cell ->
                    Text(
                        text = cell.ifBlank { "-" },
                        style = MaterialTheme.typography.bodySmall,
                        color = textColor,
                        modifier = Modifier
                            .widthIn(min = 76.dp, max = 140.dp)
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                    if (idx < row.lastIndex) {
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(28.dp)
                                .background(borderColor)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(
    message: DecryptedMessage,
    isMine: Boolean,
    isPlayingVoice: Boolean = false,
    onToggleVoice: (String) -> Unit = {},
    onPreviewImage: (Bitmap) -> Unit = {}
) {
    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val isAiMessage = !isMine && (
        message.senderId == HearthProtocol.AI_SENDER_ID ||
            message.senderRole == HearthProtocol.AI_SENDER_ROLE
        )
    val isVoice = !message.decryptFailed && message.text.startsWith(VOICE_MSG_PREFIX)
    val imagePayload = remember(message.text, message.decryptFailed) {
        if (!message.decryptFailed) parseImagePayload(message.text) else null
    }
    val imageBitmap = remember(imagePayload?.base64Data) {
        decodeBase64Bitmap(imagePayload?.base64Data)
    }
    val textSegments = remember(message.text, isVoice, imagePayload, message.decryptFailed) {
        if (!message.decryptFailed && !isVoice && imagePayload == null) {
            splitMessageIntoSegments(message.text)
        } else {
            emptyList()
        }
    }

    val voicePayload = if (isVoice) message.text.removePrefix(VOICE_MSG_PREFIX) else ""
    val voiceSeconds = if (isVoice) {
        voicePayload.substringBefore(":").toIntOrNull()?.coerceAtLeast(1) ?: 1
    } else 0
    val voiceBase64 = if (isVoice) voicePayload.substringAfter(":", "") else ""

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
                    .background(if (isAiMessage) Color(0xFFD1FAE5) else HearthAccentSoft),
                contentAlignment = Alignment.Center
            ) {
                if (isAiMessage) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = "AI 助手",
                        tint = Color(0xFF0F6E63),
                        modifier = Modifier.size(18.dp)
                    )
                } else {
                    Text(
                        text = message.senderName.take(1),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = HearthAccent
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
        }

        Column(horizontalAlignment = if (isMine) Alignment.End else Alignment.Start) {
            val timeText = timeFormat.format(Date(message.createdAt))
            val senderLabel = when {
                isAiMessage -> "${message.senderName} · 自动识别回复 · $timeText"
                message.senderRole == "管理员" -> "${message.senderName} · 管理员 · $timeText"
                else -> "${message.senderName} · $timeText"
            }
            Text(
                text = senderLabel,
                style = MaterialTheme.typography.labelSmall,
                color = if (isAiMessage) Color(0xFF0F6E63) else HearthMuted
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
                    isAiMessage -> Color(0xFFF0FDF9)
                    else -> HearthSurface
                },
                border = when {
                    isAiMessage && !message.decryptFailed -> BorderStroke(1.dp, Color(0xFFA7F3D0))
                    !isMine && !message.decryptFailed -> BorderStroke(1.dp, HearthBorder)
                    else -> null
                },
                modifier = Modifier
                    .widthIn(max = 310.dp)
                    .let { base ->
                        if (isVoice) base.clickable { onToggleVoice(voiceBase64) } else base
                    }
            ) {
                when {
                    isVoice -> {
                        Row(
                            modifier = Modifier.padding(horizontal = 15.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (isPlayingVoice) Icons.Default.Stop else Icons.Default.PlayArrow,
                                contentDescription = if (isPlayingVoice) "停止播放" else "播放语音",
                                tint = if (isMine) Color.White else HearthAccent,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = if (isPlayingVoice) "正在播放 ${voiceSeconds}″" else "语音消息 ${voiceSeconds}″",
                                color = if (isMine) Color.White else HearthInk,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    imagePayload != null -> {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (imageBitmap != null) {
                                Image(
                                    bitmap = imageBitmap.asImageBitmap(),
                                    contentDescription = "图片消息",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 120.dp, max = 220.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onPreviewImage(imageBitmap) }
                                )
                            } else {
                                Text(
                                    text = "[图片消息无法解码]",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isMine) Color.White.copy(alpha = 0.85f) else HearthMuted
                                )
                            }
                            if (imagePayload.caption.isNotBlank()) {
                                Text(
                                    text = imagePayload.caption,
                                    color = if (isMine) Color.White else HearthInk,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                            }
                        }
                    }

                    else -> {
                        Column(
                            modifier = Modifier.padding(horizontal = 15.dp, vertical = 11.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (textSegments.isEmpty()) {
                                Text(
                                    text = message.text,
                                    color = if (isMine && !message.decryptFailed) Color.White else HearthInk,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            } else {
                                textSegments.forEach { segment ->
                                    when (segment) {
                                        is MessageSegment.TextBlock -> {
                                            Text(
                                                text = segment.text,
                                                color = if (isMine && !message.decryptFailed) Color.White else HearthInk,
                                                style = MaterialTheme.typography.bodyMedium
                                            )
                                        }
                                        is MessageSegment.TableBlock -> {
                                            MarkdownTableBlock(
                                                headers = segment.headers,
                                                rows = segment.rows,
                                                isMine = isMine
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}


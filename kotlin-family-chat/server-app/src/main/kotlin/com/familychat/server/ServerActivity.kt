package com.familychat.server

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import com.familychat.server.ai.ConsoleAuthState
import com.familychat.server.ai.ModelCatalog
import com.familychat.server.ai.OfflineModelSpec
import com.familychat.server.ai.ServerAdminViewModel
import com.familychat.server.data.AuthorizedPhoneEntity
import com.familychat.server.data.ExtractedFormEntity
import com.familychat.server.data.RoomEntity
import com.familychat.server.data.RoomMessageCount
import com.familychat.server.data.ServerDatabase
import com.familychat.server.service.HearthServerService
import com.familychat.server.service.ServerRuntimeState
import com.familychat.shared.HearthProtocol

private val ServerCanvas = Color(0xFFF4F6F5)
private val ServerSurface = Color(0xFFFFFFFF)
private val ServerInset = Color(0xFFEDF1EF)
private val ServerBorder = Color(0xFFE0E5E2)
private val ServerInk = Color(0xFF111827)
private val ServerMuted = Color(0xFF5D6661)
private val ServerSpruce = Color(0xFF0F6E63)
private val ServerSpruceSoft = Color(0xFFE3F3F0)
private val ServerObsidian = Color(0xFF0F172A)

private val ServerColorScheme = lightColorScheme(
    primary = ServerSpruce,
    onPrimary = Color.White,
    primaryContainer = ServerSpruceSoft,
    onPrimaryContainer = Color(0xFF0C4A42),
    background = ServerCanvas,
    surface = ServerSurface,
    surfaceVariant = ServerInset,
    onSurface = ServerInk,
    onSurfaceVariant = ServerMuted,
    outline = ServerBorder,
    error = Color(0xFFB91C1C),
    errorContainer = Color(0xFFFEE2E2)
)

class ServerActivity : ComponentActivity() {
    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        val db = ServerDatabase.getInstance(this)
        setContent {
            MaterialTheme(colorScheme = ServerColorScheme) {
                val adminVm: ServerAdminViewModel = viewModel()
                val consoleAuth by adminVm.consoleAuth.collectAsState()
                val runtime by HearthServerService.runtimeState.collectAsState()
                val authorizedPhones by db.authorizedPhoneDao().observeAll().collectAsState(initial = emptyList())
                val rooms by db.roomDao().observeAll().collectAsState(initial = emptyList())
                val roomMessageCounts by db.messageDao().observeCountsByRoom().collectAsState(initial = emptyList())
                val forms by db.extractedFormDao().observeAll().collectAsState(initial = emptyList())

                // Automatically start server & background reconnect loop once configured
                LaunchedEffect(consoleAuth.loaded, consoleAuth.configured) {
                    if (consoleAuth.loaded && consoleAuth.configured && !runtime.running) {
                        val intent = Intent(this@ServerActivity, HearthServerService::class.java).apply {
                            action = HearthServerService.ACTION_START
                            putExtra(HearthServerService.EXTRA_PORT, runtime.port)
                            putExtra(
                                HearthServerService.EXTRA_FAMILY_NAME,
                                runtime.familyName
                            )
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            startForegroundService(intent)
                        } else {
                            startService(intent)
                        }
                    }
                }

                if (!consoleAuth.loaded) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(ServerCanvas),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = ServerSpruce)
                    }
                } else if (!consoleAuth.unlocked) {
                    BackendAuthScreen(
                        state = consoleAuth,
                        onActivate = adminVm::activateBackendFromManager,
                        onLogin = adminVm::loginConsoleAdmin
                    )
                } else {
                    ServerAdminRoot(
                        runtime = runtime,
                        authorizedPhones = authorizedPhones,
                        rooms = rooms,
                        roomMessageCounts = roomMessageCounts,
                        forms = forms,
                        adminVm = adminVm,
                        consoleDisplayName = consoleAuth.displayName.ifBlank { consoleAuth.username },
                        onLockConsole = adminVm::lockConsole,
                        onRevokeAuthorizedPhone = { phone ->
                            startService(
                                Intent(this, HearthServerService::class.java).apply {
                                    action = HearthServerService.ACTION_REVOKE_PHONE
                                    putExtra(HearthServerService.EXTRA_PHONE, phone)
                                }
                            )
                        },
                        onResyncPendingPhones = {
                            startService(
                                Intent(this, HearthServerService::class.java).apply {
                                    action = HearthServerService.ACTION_RESYNC_PENDING_PHONES
                                }
                            )
                        },
                        onClearRoomMessages = { roomId ->
                            startService(
                                Intent(this, HearthServerService::class.java).apply {
                                    action = HearthServerService.ACTION_CLEAR_ROOM_MESSAGES
                                    putExtra(HearthServerService.EXTRA_ROOM_ID, roomId)
                                }
                            )
                        },
                        onClearAllMessages = {
                            startService(
                                Intent(this, HearthServerService::class.java).apply {
                                    action = HearthServerService.ACTION_CLEAR_ALL_MESSAGES
                                }
                            )
                        },
                        onSetRoomAutoClean = { roomId, days ->
                            startService(
                                Intent(this, HearthServerService::class.java).apply {
                                    action = HearthServerService.ACTION_SET_ROOM_AUTO_CLEAN
                                    putExtra(HearthServerService.EXTRA_ROOM_ID, roomId)
                                    putExtra(HearthServerService.EXTRA_AUTO_CLEAN_DAYS, days)
                                }
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ServerSheet(
    modifier: Modifier = Modifier,
    color: Color = ServerSurface,
    borderColor: Color = ServerBorder,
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
private fun ServerField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String = "",
    keyboardType: KeyboardType = KeyboardType.Text,
    isPassword: Boolean = false,
    monospace: Boolean = false,
    enabled: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = 1,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = if (placeholder.isNotBlank()) {
            { Text(placeholder, color = ServerMuted.copy(alpha = 0.65f)) }
        } else null,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
        textStyle = if (monospace) {
            MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
        } else {
            MaterialTheme.typography.bodyMedium
        },
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = ServerSpruce,
            unfocusedBorderColor = ServerBorder,
            focusedContainerColor = Color(0xFFFAFBFA),
            unfocusedContainerColor = Color(0xFFFAFBFA)
        ),
        singleLine = maxLines == 1,
        minLines = minLines,
        maxLines = maxLines,
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
private fun BackendAuthScreen(
    state: ConsoleAuthState,
    onActivate: (String, String, String, String, String, String, String) -> Unit,
    onLogin: (String, String) -> Unit
) {
    var phone by remember(state.username, state.configured) { mutableStateOf(state.username) }
    var passcode by remember(state.configured) { mutableStateOf("") }
    var displayName by remember(state.displayName, state.configured) { mutableStateOf(state.displayName) }
    var password by remember(state.configured) { mutableStateOf("") }
    var confirmPassword by remember(state.configured) { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ServerCanvas)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ServerObsidian),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Cloud,
                    contentDescription = null,
                    tint = Color(0xFF5EEAD4),
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = "HearthChat 服务端",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = ServerInk
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = if (state.configured) "解锁控制台" else "激活服务端",
            fontSize = 26.sp,
            lineHeight = 32.sp,
            fontWeight = FontWeight.Bold,
            color = ServerInk
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (state.configured) {
                "输入管理员手机号（或昵称）与密码进入后台。"
            } else {
                "凭管理端主手机号与 32 位口令码激活后将自动保持运行并断线重连。"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = ServerMuted
        )

        Spacer(modifier = Modifier.height(20.dp))

        ServerSheet {
            if (!state.configured) {
                ServerField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = "管理端授权手机号",
                    placeholder = "例如 13612345678",
                    keyboardType = KeyboardType.Phone
                )

                ServerField(
                    value = passcode,
                    onValueChange = { passcode = it },
                    label = "32 位口令码（管理端发放）",
                    placeholder = "粘贴管理端生成的 32 位主口令码",
                    monospace = true
                )

                ServerField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = "管理员昵称（将在聊天室展示）",
                    placeholder = "设置您的管理员聊天昵称"
                )

                ServerField(
                    value = password,
                    onValueChange = { password = it },
                    label = "设置管理员密码（至少 4 位）",
                    isPassword = true
                )

                ServerField(
                    value = confirmPassword,
                    onValueChange = { confirmPassword = it },
                    label = "确认管理员密码",
                    isPassword = true
                )
            } else {
                ServerField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = "管理员手机号或昵称"
                )

                ServerField(
                    value = password,
                    onValueChange = { password = it },
                    label = "管理员密码",
                    isPassword = true
                )
            }

            state.error?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Button(
                onClick = {
                    if (state.configured) {
                        onLogin(phone, password)
                    } else {
                        onActivate(
                            state.managerUrl,
                            phone,
                            passcode,
                            displayName,
                            password,
                            confirmPassword,
                            ""
                        )
                    }
                },
                enabled = !state.activating,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                if (state.activating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("正在激活服务端...", fontWeight = FontWeight.SemiBold)
                } else {
                    Text(
                        text = if (state.configured) "登录进入控制台" else "验证授权并自动启动",
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ServerAdminRoot(
    runtime: ServerRuntimeState,
    authorizedPhones: List<AuthorizedPhoneEntity>,
    rooms: List<RoomEntity>,
    roomMessageCounts: List<RoomMessageCount>,
    forms: List<ExtractedFormEntity>,
    adminVm: ServerAdminViewModel,
    consoleDisplayName: String,
    onLockConsole: () -> Unit,
    onRevokeAuthorizedPhone: (String) -> Unit,
    onResyncPendingPhones: () -> Unit,
    onClearRoomMessages: (String) -> Unit,
    onClearAllMessages: () -> Unit,
    onSetRoomAutoClean: (String, Int) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val snackbarHostState = remember { SnackbarHostState() }
    val uiScope = rememberCoroutineScope()
    val showSnackbar: (String) -> Unit = { msg ->
        uiScope.launch { snackbarHostState.showSnackbar(msg) }
    }

    Scaffold(
        containerColor = ServerCanvas,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Surface(color = ServerSurface) {
                Column {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = ServerSurface),
                        title = {
                            Column {
                                Text(
                                    text = "HearthChat 服务端",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = buildString {
                                        if (consoleDisplayName.isNotBlank()) append("$consoleDisplayName · ")
                                        append(if (runtime.running) "后台自动运行中 · 断线自动重连" else "正在自动启动服务...")
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (runtime.running) ServerSpruce else ServerMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        },
                        actions = {
                            IconButton(onClick = onLockConsole) {
                                Icon(Icons.Default.Lock, contentDescription = "锁定控制台")
                            }
                        }
                    )
                    HorizontalDivider(color = ServerBorder)
                }
            }
        },
        bottomBar = {
            Surface(color = ServerSurface) {
                Column {
                    HorizontalDivider(color = ServerBorder)
                    NavigationBar(containerColor = ServerSurface, tonalElevation = 0.dp) {
                        NavigationBarItem(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            icon = { Icon(Icons.Default.Key, contentDescription = null) },
                            label = { Text("授权口令") },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = ServerSpruce,
                                selectedTextColor = ServerSpruce,
                                indicatorColor = ServerSpruceSoft
                            )
                        )
                        NavigationBarItem(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            icon = { Icon(Icons.Default.AutoAwesome, contentDescription = null) },
                            label = { Text("离线 AI 整理") },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = ServerSpruce,
                                selectedTextColor = ServerSpruce,
                                indicatorColor = ServerSpruceSoft
                            )
                        )
                        NavigationBarItem(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            icon = { Icon(Icons.Default.DeleteSweep, contentDescription = null) },
                            label = { Text("聊天清理") },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = ServerSpruce,
                                selectedTextColor = ServerSpruce,
                                indicatorColor = ServerSpruceSoft
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            when (selectedTab) {
                0 -> AuthorizedPhonesTab(
                    runtime = runtime,
                    authorizedPhones = authorizedPhones,
                    onRevokeAuthorizedPhone = onRevokeAuthorizedPhone,
                    onResyncPendingPhones = onResyncPendingPhones,
                    onShowMessage = showSnackbar
                )

                1 -> OfflineAiTab(
                    rooms = rooms,
                    forms = forms,
                    adminVm = adminVm,
                    onShowMessage = showSnackbar
                )

                2 -> ChatCleanupTab(
                    rooms = rooms,
                    roomMessageCounts = roomMessageCounts,
                    onClearRoomMessages = onClearRoomMessages,
                    onClearAllMessages = onClearAllMessages,
                    onSetRoomAutoClean = onSetRoomAutoClean,
                    onShowMessage = showSnackbar
                )
            }
        }
    }
}

@Composable
private fun AuthorizedPhonesTab(
    runtime: ServerRuntimeState,
    authorizedPhones: List<AuthorizedPhoneEntity>,
    onRevokeAuthorizedPhone: (String) -> Unit,
    onResyncPendingPhones: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val powerManager = remember(context) {
        context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    }
    var ignoringBattery by remember(context, runtime.running) {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.M ||
                (powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true)
        )
    }

    val lifecycleOwner = context as? LifecycleOwner
    DisposableEffect(lifecycleOwner, powerManager) {
        if (lifecycleOwner == null) return@DisposableEffect onDispose {}
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                ignoringBattery = powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val normAdmin = HearthProtocol.normalizePhone(runtime.authorizedAdminAccount)
    val unsyncedCount = authorizedPhones.count {
        HearthProtocol.normalizePhone(it.phone) != normAdmin && !it.syncedToManager
    }
    val runtimeIssue = runtime.error
        ?: runtime.tunnel.error
        ?: runtime.tunnel.vpnWarning?.takeIf { !runtime.tunnel.connected && runtime.tunnel.reconnectAttempt >= 1 }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (!runtimeIssue.isNullOrBlank()) {
            item {
                ServerSheet(
                    color = if (runtime.error != null || runtime.tunnel.error != null) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        Color(0xFFFFFBEB)
                    },
                    borderColor = if (runtime.error != null || runtime.tunnel.error != null) {
                        Color(0xFFFCA5A5)
                    } else {
                        Color(0xFFFDE68A)
                    },
                    contentPadding = PaddingValues(16.dp)
                ) {
                    Text(
                        text = if (runtime.error != null || runtime.tunnel.error != null) "运行异常提示" else "网络环境提示",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (runtime.error != null || runtime.tunnel.error != null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            Color(0xFF92400E)
                        }
                    )
                    Text(
                        text = runtimeIssue,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (runtime.error != null || runtime.tunnel.error != null) {
                            Color(0xFF7F1D1D)
                        } else {
                            Color(0xFFB45309)
                        }
                    )
                }
            }
        }

        if (!ignoringBattery && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            item {
                ServerSheet(
                    color = Color(0xFFFFFBEB),
                    borderColor = Color(0xFFFDE68A),
                    contentPadding = PaddingValues(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("建议开启后台常驻放行", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Color(0xFF92400E))
                            Text(
                                text = "防止息屏后系统清理进程导致服务中断",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFB45309)
                            )
                        }
                        OutlinedButton(
                            shape = RoundedCornerShape(12.dp),
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                            Uri.parse("package:${context.packageName}")
                                        )
                                    )
                                }.onFailure {
                                    runCatching {
                                        context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                    }
                                }
                                ignoringBattery = powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
                            }
                        ) { Text("去设置") }
                    }
                }
            }
        }

        item {
            ServerSheet {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "授权手机号与口令码（${authorizedPhones.size}）",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = ServerInk
                        )
                        Text(
                            text = "服务已自动运行 · 仅展示授权手机号与 32 位口令码",
                            style = MaterialTheme.typography.bodySmall,
                            color = ServerMuted
                        )
                    }
                    if (unsyncedCount > 0) {
                        OutlinedButton(
                            onClick = onResyncPendingPhones,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("重传 ($unsyncedCount)")
                        }
                    }
                }

                if (authorizedPhones.isEmpty()) {
                    Text(
                        text = "暂无授权记录，请先在前端管理员端添加成员手机号与口令码。",
                        style = MaterialTheme.typography.bodySmall,
                        color = ServerMuted
                    )
                } else {
                    HorizontalDivider(color = ServerBorder)
                    Column {
                        authorizedPhones.forEachIndexed { idx, entry ->
                            val isAdminPhone = normAdmin.isNotBlank() &&
                                HearthProtocol.normalizePhone(entry.phone) == normAdmin
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = entry.phone,
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Bold,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = ServerInk
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = if (isAdminPhone) ServerSpruceSoft else ServerInset
                                            ) {
                                                Text(
                                                    text = if (isAdminPhone) "管理员" else "成员",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (isAdminPhone) ServerSpruce else ServerMuted,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        if (entry.note.isNotBlank() || !entry.usedByDisplayName.isNullOrBlank()) {
                                            val noteText = if (entry.note.isNotBlank()) "${entry.note} · " else ""
                                            val memberText = entry.usedByDisplayName?.takeIf { it.isNotBlank() }?.let { "已绑定：$it" } ?: "待激活"
                                            Text(
                                                text = "$noteText$memberText",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = ServerMuted
                                            )
                                        }
                                    }

                                    Row {
                                        if (entry.passcode.isNotBlank()) {
                                            IconButton(
                                                onClick = {
                                                    clipboard.setText(AnnotatedString(entry.passcode))
                                                    onShowMessage("已复制 32 位口令码")
                                                }
                                            ) {
                                                Icon(
                                                    Icons.Default.ContentCopy,
                                                    contentDescription = "复制口令码",
                                                    tint = ServerSpruce
                                                )
                                            }
                                        }
                                        if (!isAdminPhone) {
                                            IconButton(onClick = { onRevokeAuthorizedPhone(entry.phone) }) {
                                                Icon(
                                                    Icons.Default.Delete,
                                                    contentDescription = "撤销授权",
                                                    tint = MaterialTheme.colorScheme.error
                                                )
                                            }
                                        }
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = ServerInset,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = entry.passcode.ifBlank { "已由管理端校验绑定" },
                                        fontFamily = FontFamily.Monospace,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ServerInk,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                    )
                                }
                            }
                            if (idx < authorizedPhones.lastIndex) {
                                HorizontalDivider(color = ServerBorder)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OfflineAiTab(
    rooms: List<RoomEntity>,
    forms: List<ExtractedFormEntity>,
    adminVm: ServerAdminViewModel,
    onShowMessage: (String) -> Unit
) {
    val aiState by adminVm.aiState.collectAsState()
    val downloadState by adminVm.downloadState.collectAsState()
    val downloadedFiles by adminVm.downloadedFiles.collectAsState()
    val clipboard = LocalClipboardManager.current

    var showRoomImportDialog by remember { mutableStateOf(false) }
    var pendingCsvToExport by remember { mutableStateOf<String?>(null) }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) adminVm.recognizeImage(uri)
    }

    val modelFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) adminVm.importLocalModel(uri)
    }

    val csvExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri: Uri? ->
        val content = pendingCsvToExport
        pendingCsvToExport = null
        if (uri != null && content != null) {
            adminVm.exportCsvToUri(uri, content)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Obsidian RAM & Current Engine Hero (No secondary verification gate!)
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = ServerObsidian,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "离线 AI 整理中心",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.weight(1f)
                        )
                        if (aiState.loadedModelId != null) {
                            TextButton(onClick = adminVm::unloadCurrentModel) {
                                Text("卸载当前模型", color = Color(0xFF5EEAD4))
                            }
                        }
                    }
                    Text(
                        text = "本机内存 ${aiState.totalRamGb}GB · 可用 ${aiState.availRamGb}GB · 推荐 ${aiState.recommendedTier.label}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = Color(0xFF5EEAD4)
                    )
                    Text(
                        text = "当前运行引擎：${aiState.activeModelName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFE2E8F0)
                    )
                }
            }
        }

        // Quick Switcher for Downloaded Models
        if (downloadedFiles.isNotEmpty()) {
            item {
                ServerSheet {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.SwapHoriz, contentDescription = null, tint = ServerSpruce, modifier = Modifier.size(18.dp))
                        Text(
                            text = "已下载模型一键切换（${downloadedFiles.size}）",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = ServerInk
                        )
                    }
                    Text(
                        text = "点击任意已下载模型即可自动卸载旧模型并切换使用",
                        style = MaterialTheme.typography.bodySmall,
                        color = ServerMuted
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        downloadedFiles.forEach { (id, file) ->
                            val spec = ModelCatalog.models.find { it.id == id }
                            val label = spec?.name ?: "本地导入模型 (${file.name})"
                            val isActive = aiState.loadedModelId == id
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isActive) ServerSpruceSoft else Color(0xFFFAFBFA),
                                border = BorderStroke(1.dp, if (isActive) ServerSpruce else ServerBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !aiState.processing) {
                                        adminVm.switchOrLoadModel(id, label, file)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = label,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isActive) ServerSpruce else ServerInk
                                        )
                                        Text(
                                            text = spec?.paramBadge ?: file.name,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = ServerMuted
                                        )
                                    }
                                    if (isActive) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(Icons.Default.Check, contentDescription = null, tint = ServerSpruce, modifier = Modifier.size(16.dp))
                                            Text("使用中", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = ServerSpruce)
                                        }
                                    } else {
                                        Text(
                                            text = "切换使用",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = ServerSpruce
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Complete Model Catalog with Introductions, Mirror Toggle, Download & Switching
        item {
            ServerSheet {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("离线模型下载与介绍", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("全部模型均在本地运行，断网也可整理账单", style = MaterialTheme.typography.bodySmall, color = ServerMuted)
                    }
                    OutlinedButton(
                        onClick = { modelFilePicker.launch(arrayOf("*/*")) },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("导入本地")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("国内镜像加速 (hf-mirror.com)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text("开启后可不挂代理直连高速下载", style = MaterialTheme.typography.bodySmall, color = ServerMuted)
                    }
                    Switch(checked = aiState.useCnMirror, onCheckedChange = adminVm::setUseCnMirror)
                }

                HorizontalDivider(color = ServerBorder)

                Column {
                    ModelCatalog.models.forEachIndexed { idx, spec: OfflineModelSpec ->
                        val localFile = downloadedFiles[spec.id]
                        val isDownloading = downloadState.downloading && downloadState.modelId == spec.id
                        val isLoaded = aiState.loadedModelId == spec.id
                        val isRecommended = spec.tier == aiState.recommendedTier
                        val ramEnough = aiState.totalRamGb >= spec.minRamGb

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    when {
                                        isLoaded -> ServerSpruceSoft.copy(alpha = 0.7f)
                                        isRecommended -> ServerSpruceSoft.copy(alpha = 0.35f)
                                        else -> Color.Transparent
                                    }
                                )
                                .padding(vertical = 14.dp, horizontal = if (isLoaded || isRecommended) 12.dp else 0.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = spec.name,
                                    fontWeight = FontWeight.Bold,
                                    color = ServerInk,
                                    modifier = Modifier.weight(1f)
                                )
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (isRecommended) ServerSpruce else ServerInset
                                ) {
                                    Text(
                                        text = when {
                                            isLoaded -> "当前使用中"
                                            isRecommended -> "推荐本机"
                                            ramEnough -> "内存适配"
                                            else -> "建议≥${spec.minRamGb}GB"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isRecommended) Color.White else ServerMuted,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }

                            Text(
                                text = "${spec.paramBadge} · 体积 ${spec.sizeMb}MB · 最低内存 ${spec.minRamGb}GB",
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.labelSmall,
                                color = ServerSpruce
                            )

                            Text(
                                text = spec.summary,
                                style = MaterialTheme.typography.bodySmall,
                                color = ServerInk
                            )
                            Text(
                                text = "适用场景：${spec.highlights}",
                                style = MaterialTheme.typography.bodySmall,
                                color = ServerMuted
                            )

                            if (isDownloading) {
                                LinearProgressIndicator(
                                    progress = { downloadState.progressPercent / 100f },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "正在下载 ${downloadState.progressPercent}% (${downloadState.downloadedMb}/${downloadState.totalMb}MB)",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = FontFamily.Monospace,
                                        color = ServerSpruce
                                    )
                                    OutlinedButton(onClick = adminVm::cancelDownload, shape = RoundedCornerShape(10.dp)) {
                                        Text("取消")
                                    }
                                }
                            } else {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (localFile == null) {
                                        Button(
                                            onClick = { adminVm.downloadModel(spec) },
                                            enabled = !downloadState.downloading,
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(if (isRecommended) "推荐下载 (${spec.sizeMb}MB)" else "下载模型 (${spec.sizeMb}MB)")
                                        }
                                    } else {
                                        if (isLoaded) {
                                            FilledTonalButton(
                                                onClick = { adminVm.unloadCurrentModel() },
                                                enabled = !aiState.processing,
                                                shape = RoundedCornerShape(12.dp)
                                            ) {
                                                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("使用中（点击卸载）")
                                            }
                                        } else {
                                            Button(
                                                onClick = { adminVm.switchOrLoadModel(spec.id, spec.name, localFile) },
                                                enabled = !aiState.processing,
                                                shape = RoundedCornerShape(12.dp)
                                            ) {
                                                Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("切换使用")
                                            }
                                        }
                                        IconButton(onClick = { adminVm.deleteModel(spec.id) }) {
                                            Icon(Icons.Default.Delete, contentDescription = "删除模型", tint = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                        }
                        if (idx < ModelCatalog.models.lastIndex) {
                            HorizontalDivider(color = ServerBorder)
                        }
                    }
                }

                downloadState.error?.let { err ->
                    Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        }

        // Structured Form Extractor Sheet
        item {
            ServerSheet {
                Text("账单 / 聊天记录整理成表单", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = aiState.formType == "BILL",
                        onClick = { adminVm.setFormType("BILL") },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 3)
                    ) { Text("账单明细") }
                    SegmentedButton(
                        selected = aiState.formType == "TODO",
                        onClick = { adminVm.setFormType("TODO") },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 3)
                    ) { Text("采购待办") }
                    SegmentedButton(
                        selected = aiState.formType == "CHAT_SUMMARY",
                        onClick = { adminVm.setFormType("CHAT_SUMMARY") },
                        shape = SegmentedButtonDefaults.itemShape(index = 2, count = 3)
                    ) { Text("聊天纪要") }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { imagePicker.launch("image/*") },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                    ) {
                        Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("图片 OCR")
                    }
                    OutlinedButton(
                        onClick = { showRoomImportDialog = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                    ) {
                        Icon(Icons.Default.Forum, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("导入房间聊天")
                    }
                }

                ServerField(
                    value = aiState.inputText,
                    onValueChange = adminVm::setInputText,
                    label = "待整理的聊天文本或 OCR 结果",
                    minLines = 4,
                    maxLines = 8
                )

                aiState.statusMessage?.let { msg ->
                    Text(msg, style = MaterialTheme.typography.bodySmall, color = ServerSpruce)
                }

                Button(
                    onClick = adminVm::extractForm,
                    enabled = !aiState.processing && aiState.inputText.isNotBlank(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (aiState.processing) "离线识别整理中..." else "整理成结构化表单", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        if (forms.isNotEmpty()) {
            item {
                Text(
                    text = "已生成的表单（${forms.size}）",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = ServerInk
                )
            }
            items(forms.size, key = { forms[it].id }) { idx ->
                val form = forms[idx]
                ServerSheet(contentPadding = PaddingValues(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(form.title, fontWeight = FontWeight.SemiBold, color = ServerInk)
                            Text(form.modelUsed, style = MaterialTheme.typography.labelSmall, color = ServerMuted)
                        }
                        Row {
                            IconButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(form.csvContent))
                                    onShowMessage("已复制 CSV 内容到剪贴板")
                                }
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = "复制 CSV", tint = ServerMuted)
                            }
                            IconButton(
                                onClick = {
                                    pendingCsvToExport = form.csvContent
                                    csvExporter.launch("${form.title}.csv")
                                }
                            ) {
                                Icon(Icons.Default.FileDownload, contentDescription = "保存 CSV", tint = ServerMuted)
                            }
                            IconButton(onClick = { adminVm.deleteForm(form.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "删除表单", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ServerInset,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = form.csvContent,
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall,
                            color = ServerInk,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }
    }

    if (showRoomImportDialog) {
        var selectedRoomId by remember(rooms) { mutableStateOf(rooms.firstOrNull()?.id ?: "") }
        var passphrase by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showRoomImportDialog = false },
            title = { Text("解密并导入频道聊天记录", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "默认自动使用本机加密密钥解密；如有旧密文可留填旧口令。",
                        style = MaterialTheme.typography.bodySmall,
                        color = ServerMuted
                    )
                    if (rooms.isEmpty()) {
                        Text(
                            text = "暂无可导入的聊天频道，请先在前端创建频道并发送消息。",
                            style = MaterialTheme.typography.bodySmall,
                            color = ServerMuted
                        )
                    } else {
                        rooms.forEach { room ->
                            OutlinedButton(
                                onClick = { selectedRoomId = room.id },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (selectedRoomId == room.id) "✓ ${room.name}" else room.name)
                            }
                        }
                        ServerField(
                            value = passphrase,
                            onValueChange = { passphrase = it },
                            label = "加密口令（留空则自动解密）",
                            isPassword = true
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        adminVm.decryptAndImportRoomMessages(selectedRoomId, passphrase)
                        showRoomImportDialog = false
                    },
                    enabled = selectedRoomId.isNotBlank()
                ) { Text("导入并整理") }
            },
            dismissButton = {
                TextButton(onClick = { showRoomImportDialog = false }) { Text("取消") }
            }
        )
    }
}

private fun formatAutoCleanLabel(days: Int): String = when {
    days <= 0 -> "未开启定时清理"
    days == 1 -> "定时清理：仅保留近 1 天"
    else -> "定时清理：仅保留近 $days 天"
}

@Composable
private fun ChatCleanupTab(
    rooms: List<RoomEntity>,
    roomMessageCounts: List<RoomMessageCount>,
    onClearRoomMessages: (String) -> Unit,
    onClearAllMessages: () -> Unit,
    onSetRoomAutoClean: (String, Int) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val countMap = remember(roomMessageCounts) {
        roomMessageCounts.associate { it.roomId to it.messageCount }
    }
    val totalCount = remember(countMap) { countMap.values.sum() }
    val scheduledRoomsCount = remember(rooms) { rooms.count { it.autoCleanDays > 0 } }

    var confirmingClearRoom by remember { mutableStateOf<RoomEntity?>(null) }
    var confirmingClearAll by remember { mutableStateOf(false) }
    var schedulingRoom by remember { mutableStateOf<RoomEntity?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = ServerObsidian,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "频道聊天记录清理",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = "当前共存储 $totalCount 条加密记录 · $scheduledRoomsCount 个频道已开启定时清理",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = Color(0xFF5EEAD4)
                    )
                    Text(
                        text = "可按频道立即清理历史消息，或设置仅保留近 1/3/7/30 天记录，过期自动清除并同步客户端。",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFE2E8F0)
                    )
                    if (totalCount > 0) {
                        Spacer(modifier = Modifier.height(4.dp))
                        OutlinedButton(
                            onClick = { confirmingClearAll = true },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Color(0xFFFCA5A5))
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteSweep,
                                contentDescription = null,
                                tint = Color(0xFFFCA5A5),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "一键清空全部频道记录",
                                color = Color(0xFFFCA5A5),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        item {
            ServerSheet {
                Text(
                    text = "各频道记录与定时策略（${rooms.size}）",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = ServerInk
                )

                if (rooms.isEmpty()) {
                    Text(
                        text = "暂无频道数据，服务启动后将自动初始化五个固定频道。",
                        style = MaterialTheme.typography.bodySmall,
                        color = ServerMuted
                    )
                } else {
                    HorizontalDivider(color = ServerBorder)
                    Column {
                        rooms.forEachIndexed { idx, room ->
                            val msgCount = countMap[room.id] ?: 0
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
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
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = ServerInk
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = if (msgCount > 0) ServerSpruceSoft else ServerInset
                                            ) {
                                                Text(
                                                    text = if (msgCount > 0) "$msgCount 条记录" else "暂无记录",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (msgCount > 0) ServerSpruce else ServerMuted,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        if (room.description.isNotBlank()) {
                                            Text(
                                                text = room.description,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = ServerMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            text = formatAutoCleanLabel(room.autoCleanDays),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium,
                                            color = if (room.autoCleanDays > 0) ServerSpruce else ServerMuted
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { schedulingRoom = room },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(42.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Schedule,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("定时清理", fontWeight = FontWeight.Medium)
                                    }

                                    FilledTonalButton(
                                        onClick = { confirmingClearRoom = room },
                                        enabled = msgCount > 0,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(42.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = null,
                                            tint = if (msgCount > 0) MaterialTheme.colorScheme.error else ServerMuted,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "立即清理",
                                            color = if (msgCount > 0) MaterialTheme.colorScheme.error else ServerMuted,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                            if (idx < rooms.lastIndex) {
                                HorizontalDivider(color = ServerBorder)
                            }
                        }
                    }
                }
            }
        }
    }

    confirmingClearRoom?.let { targetRoom ->
        val count = countMap[targetRoom.id] ?: 0
        AlertDialog(
            onDismissRequest = { confirmingClearRoom = null },
            title = { Text("清理「${targetRoom.name}」聊天记录？", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = "将永久删除该频道本地存储的全部 $count 条聊天记录，并同步通知在线客户端刷新。",
                    style = MaterialTheme.typography.bodySmall,
                    color = ServerMuted
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onClearRoomMessages(targetRoom.id)
                        onShowMessage("已清理「${targetRoom.name}」的全部聊天记录")
                        confirmingClearRoom = null
                    }
                ) {
                    Text("确认清理", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmingClearRoom = null }) { Text("取消") }
            }
        )
    }

    if (confirmingClearAll) {
        AlertDialog(
            onDismissRequest = { confirmingClearAll = false },
            title = { Text("清空全部频道聊天记录？", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = "将永久删除所有频道的 $totalCount 条聊天记录（成员账号、授权口令及频道配置保留）。",
                    style = MaterialTheme.typography.bodySmall,
                    color = ServerMuted
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onClearAllMessages()
                        onShowMessage("已清空全部频道的聊天记录")
                        confirmingClearAll = false
                    }
                ) {
                    Text("全部清空", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmingClearAll = false }) { Text("取消") }
            }
        )
    }

    schedulingRoom?.let { targetRoom ->
        val options = listOf(
            0 to "不自动清理（手动管理）",
            1 to "每 1 天（仅保留近 24 小时记录）",
            3 to "每 3 天（仅保留近 3 天记录）",
            7 to "每 7 天（仅保留近 7 天记录）",
            30 to "每 30 天（仅保留近 30 天记录）"
        )
        AlertDialog(
            onDismissRequest = { schedulingRoom = null },
            title = { Text("「${targetRoom.name}」定时清理设置", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "开启后服务端将在后台定期自动清理超出保留天数的历史记录。",
                        style = MaterialTheme.typography.bodySmall,
                        color = ServerMuted
                    )
                    options.forEach { (days, label) ->
                        val selected = targetRoom.autoCleanDays == days
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) ServerSpruceSoft else ServerInset,
                            border = BorderStroke(1.dp, if (selected) ServerSpruce else ServerBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    onSetRoomAutoClean(targetRoom.id, days)
                                    val hint = if (days == 0) {
                                        "已关闭「${targetRoom.name}」定时清理"
                                    } else {
                                        "已设置「${targetRoom.name}」保留近 $days 天记录"
                                    }
                                    onShowMessage(hint)
                                    schedulingRoom = null
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) ServerSpruce else ServerInk
                                )
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = "已选中",
                                        tint = ServerSpruce,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { schedulingRoom = null }) { Text("关闭") }
            }
        )
    }
}

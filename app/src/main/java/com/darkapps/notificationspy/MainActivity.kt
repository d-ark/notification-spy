package com.darkapps.notificationspy

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.darkapps.notificationspy.ui.theme.NotificationSpyTheme
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleDeepLink(intent)
        enableEdgeToEdge()
        setContent {
            NotificationSpyTheme {
                MainScreen()
                NotificationAccessPrompt()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleDeepLink(intent)
    }

    private fun handleDeepLink(intent: Intent) {
        if (intent.action != Intent.ACTION_VIEW) return
        val uri = intent.data ?: return
        if (uri.scheme == "notificationspy" && uri.host == "webhook") {
            uri.getQueryParameter("url")?.takeIf { it.isNotBlank() }?.let { url ->
                vm.proposeWebhookUrl(url)
            }
        }
    }
}

@Composable
private fun NotificationAccessPrompt() {
    val context = LocalContext.current
    var hasAccess by remember { mutableStateOf(true) }
    var dismissed by rememberSaveable { mutableStateOf(false) }

    // Re-checked on every resume, so the dialog closes after access is granted in Settings
    LifecycleResumeEffect(Unit) {
        hasAccess = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)
        onPauseOrDispose { }
    }

    if (hasAccess || dismissed) return

    AlertDialog(
        onDismissRequest = { dismissed = true },
        title = { Text("Allow notification access") },
        text = {
            Text(
                "To forward notifications, Notification Spy needs permission to read them. " +
                    "Android grants this for all apps, but only notifications from apps you switch on " +
                    "are saved on this device and sent to your webhook, including their title, text and other details.\n\n" +
                    "On the next screen, turn on access for Notification Spy. You can turn it off at any time."
            )
        },
        confirmButton = {
            Button(onClick = {
                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }) { Text("Open settings") }
        },
        dismissButton = {
            TextButton(onClick = { dismissed = true }) { Text("Not now") }
        }
    )
}

private enum class Tab { HISTORY, APPS, SETTINGS }

private enum class HistoryFilter(val label: String, val statuses: Set<String>?) {
    ALL("All", null),
    SUCCESS("Success", setOf(EventStatus.SUCCESS)),
    ERROR("Error", setOf(EventStatus.FAILED, EventStatus.RETRYING))
}

@Composable
private fun ScreenHeader(title: String, description: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Text(
            description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun MainScreen(vm: AppViewModel = viewModel()) {
    val webhookUrl by vm.webhookUrl.collectAsState()
    val pendingWebhookUrl by vm.pendingWebhookUrl.collectAsState()
    var showQrScanner by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        if (webhookUrl.isBlank()) {
            SetupScreen(vm, onScanQr = { showQrScanner = true })
        } else {
            TabbedScreen(vm, onScanQr = { showQrScanner = true })
        }

        if (showQrScanner) {
            QrScanScreen(
                onQrDetected = { raw ->
                    showQrScanner = false
                    parseWebhookFromQr(raw)?.let { vm.proposeWebhookUrl(it) }
                },
                onDismiss = { showQrScanner = false }
            )
        }
    }

    pendingWebhookUrl?.let { url ->
        AlertDialog(
            onDismissRequest = { vm.discardPendingWebhookUrl() },
            title = { Text("Set webhook?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("The scanned QR code contains the following webhook URL:")
                    Text(
                        url,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                    )
                }
            },
            confirmButton = {
                Button(onClick = { vm.confirmPendingWebhookUrl() }) {
                    Text("Set")
                }
            },
            dismissButton = {
                TextButton(onClick = { vm.discardPendingWebhookUrl() }) {
                    Text("Cancel")
                }
            }
        )
    }
}

private fun isHttpsUrl(url: String): Boolean =
    url.trim().startsWith("https://", ignoreCase = true) && url.trim().length > "https://".length

private fun parseWebhookFromQr(raw: String): String? {
    if (raw.startsWith("https://", ignoreCase = true)) return raw
    return runCatching {
        val uri = Uri.parse(raw)
        if (uri.scheme == "notificationspy" && uri.host == "webhook") {
            uri.getQueryParameter("url")?.takeIf { it.isNotBlank() }
        } else null
    }.getOrNull()
}

@Composable
private fun SetupScreen(vm: AppViewModel, onScanQr: () -> Unit) {
    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Welcome", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(8.dp))
            Text(
                "Notification Spy forwards notifications from apps you choose to your own server. " +
                    "Enter the webhook URL (the https:// address that should receive them), then pick the apps on the Apps tab.",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            ServerSetupLink()
            Spacer(Modifier.height(24.dp))
            WebhookForm(vm = vm, onScanQr = onScanQr)
            Spacer(Modifier.height(24.dp))
            QrFormatHint()
        }
    }
}

@Composable
private fun TabbedScreen(vm: AppViewModel, onScanQr: () -> Unit) {
    var selectedTab by remember { mutableStateOf(Tab.HISTORY) }

    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == Tab.HISTORY,
                    onClick = { selectedTab = Tab.HISTORY },
                    icon = { Icon(Icons.Default.History, contentDescription = null) },
                    label = { Text("History") }
                )
                NavigationBarItem(
                    selected = selectedTab == Tab.APPS,
                    onClick = { selectedTab = Tab.APPS },
                    icon = { Icon(Icons.Default.Apps, contentDescription = null) },
                    label = { Text("Apps") }
                )
                NavigationBarItem(
                    selected = selectedTab == Tab.SETTINGS,
                    onClick = { selectedTab = Tab.SETTINGS },
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text("Settings") }
                )
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (selectedTab) {
                Tab.HISTORY -> HistoryTab(vm)
                Tab.APPS -> AppsTab(vm)
                Tab.SETTINGS -> SettingsTab(vm, onScanQr = onScanQr)
            }
        }
    }
}

@Composable
private fun WebhookForm(vm: AppViewModel, onScanQr: () -> Unit) {
    val savedUrl by vm.webhookUrl.collectAsState()
    var urlInput by remember(savedUrl) { mutableStateOf(savedUrl) }

    val isInvalid = urlInput.isNotBlank() && !isHttpsUrl(urlInput)

    OutlinedTextField(
        value = urlInput,
        onValueChange = { urlInput = it },
        label = { Text("Webhook URL") },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        placeholder = { Text("https://example.com/webhook") },
        isError = isInvalid,
        supportingText = if (isInvalid) {
            { Text("Webhook URL must start with https://") }
        } else null
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
    ) {
        OutlinedButton(onClick = onScanQr) {
            Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("Scan QR")
        }
        Button(
            onClick = { vm.saveWebhookUrl(urlInput) },
            enabled = urlInput.trim() != savedUrl && isHttpsUrl(urlInput)
        ) {
            Text("Save")
        }
    }
}

@Composable
private fun ServerSetupLink() {
    val uriHandler = LocalUriHandler.current
    TextButton(
        contentPadding = PaddingValues(0.dp),
        onClick = { uriHandler.openUri("https://github.com/d-ark/notification-spy#server-setup") }
    ) {
        Text("How to set up your server")
    }
}

@Composable
private fun QrFormatHint() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("QR code format", style = MaterialTheme.typography.labelMedium)
            Text(
                "To open the app directly from a QR scan, encode:",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "notificationspy://webhook?url=YOUR_WEBHOOK_URL",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
            )
            Text(
                "Or simply encode a plain https:// URL to scan in-app.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun HistoryTab(vm: AppViewModel) {
    val events by vm.events.collectAsState()
    val appNames by vm.packageNameToAppName.collectAsState()

    var filter by rememberSaveable { mutableStateOf(HistoryFilter.ALL) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    val visibleEvents = remember(events, filter) {
        events.filter { filter.statuses?.contains(it.status) != false }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            "History",
            "Notifications forwarded to your webhook in the last 30 days, and whether each one was delivered.",
            Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HistoryFilter.entries.forEach { option ->
                FilterChip(
                    selected = filter == option,
                    onClick = { filter = option },
                    label = { Text(option.label) }
                )
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { confirmClear = true }, enabled = events.isNotEmpty()) {
                Text("Clear")
            }
        }

        if (visibleEvents.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    when {
                        events.isEmpty() -> "No events yet. Turn on at least one app on the Apps tab; its new notifications will show up here."
                        filter == HistoryFilter.SUCCESS -> "No successful deliveries"
                        else -> "No failed deliveries"
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(visibleEvents, key = { it.id }) { event ->
                    EventRow(
                        event = event,
                        appName = appNames[event.packageName] ?: event.packageName,
                        onRetry = { vm.retryEvent(event) }
                    )
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear history?") },
            text = { Text("This removes all events from this device and can't be undone. Deliveries already queued will still be sent.") },
            confirmButton = {
                Button(onClick = {
                    vm.clearHistory()
                    confirmClear = false
                }) { Text("Clear") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun EventRow(event: EventEntity, appName: String, onRetry: () -> Unit) {
    val statusColor = when (event.status) {
        EventStatus.SUCCESS -> Color(0xFF4CAF50)
        EventStatus.FAILED -> Color(0xFFF44336)
        EventStatus.RETRYING -> Color(0xFFFF9800)
        else -> Color(0xFF9E9E9E)
    }
    val timeStr = remember(event.timestamp) {
        SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(event.timestamp))
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(appName, style = MaterialTheme.typography.labelMedium)
                if (event.notificationText.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(event.notificationText, style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    timeStr,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Surface(color = statusColor, shape = MaterialTheme.shapes.small) {
                    Text(
                        event.status,
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                if (event.retryCount > 0) {
                    Text(
                        "attempt ${event.retryCount}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (event.status == EventStatus.FAILED) {
                    TextButton(
                        onClick = onRetry,
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                    ) {
                        Text("Retry", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun AppsTab(vm: AppViewModel) {
    val installedApps by vm.installedApps.collectAsState()
    val allowedPackages by vm.allowedPackages.collectAsState()

    if (installedApps.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val sortedApps = remember(installedApps, allowedPackages) {
        installedApps.sortedWith(
            compareByDescending<InstalledApp> { it.packageName in allowedPackages }
                .thenBy { it.appName }
        )
    }

    var query by rememberSaveable { mutableStateOf("") }
    val visibleApps = sortedApps.filter {
        it.appName.contains(query.trim(), ignoreCase = true) ||
            it.packageName.contains(query.trim(), ignoreCase = true)
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ScreenHeader(
                "Apps",
                "Choose which apps to watch. Only notifications from apps switched on here are sent to your webhook."
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("Search apps") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Default.Clear, contentDescription = "Clear search")
                        }
                    }
                } else null
            )
        }

        if (visibleApps.isEmpty()) {
            Text(
                "No apps match your search",
                modifier = Modifier.fillMaxWidth().padding(24.dp),
                textAlign = TextAlign.Center
            )
        }

        LazyColumn(Modifier.fillMaxSize()) {
            items(visibleApps, key = { it.packageName }) { app ->
                ListItem(
                    headlineContent = { Text(app.appName) },
                    supportingContent = {
                        Text(app.packageName, style = MaterialTheme.typography.bodySmall)
                    },
                    trailingContent = {
                        Switch(
                            checked = app.packageName in allowedPackages,
                            onCheckedChange = { enabled -> vm.toggleApp(app.packageName, enabled) }
                        )
                    }
                )
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun SettingsTab(vm: AppViewModel, onScanQr: () -> Unit) {
    val lastEvent by vm.events.collectAsState()
    val lastStatus = lastEvent.firstOrNull()?.status
    val uriHandler = LocalUriHandler.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        ScreenHeader(
            "Webhook",
            "The address on your server that receives each notification as an HTTP POST with JSON. " +
                "Type it or scan a QR code, then save."
        )
        ServerSetupLink()
        Column {
            WebhookForm(vm = vm, onScanQr = onScanQr)
        }

        if (lastStatus != null) {
            val statusColor = when (lastStatus) {
                EventStatus.SUCCESS -> Color(0xFF4CAF50)
                EventStatus.FAILED -> Color(0xFFF44336)
                EventStatus.RETRYING -> Color(0xFFFF9800)
                else -> Color(0xFF9E9E9E)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Last delivery:", style = MaterialTheme.typography.bodyMedium)
                Surface(color = statusColor, shape = MaterialTheme.shapes.small) {
                    Text(
                        lastStatus,
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }

        QrFormatHint()

        TextButton(
            contentPadding = PaddingValues(0.dp),
            onClick = { uriHandler.openUri("https://d-ark.github.io/notification-spy/privacy-policy.html") }
        ) {
            Text("Privacy policy")
        }

        if (BuildConfig.DEBUG) {
            OutlinedButton(
                onClick = { vm.seedDummyData() },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Seed dummy data")
            }
        }
    }
}

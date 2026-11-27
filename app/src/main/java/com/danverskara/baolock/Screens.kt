package com.danverskara.baolock

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val Danger = Color(0xFFE53935)

// =====================================================================
// Shared widgets
// =====================================================================

@Composable
fun PinPad(length: Int, title: String, subtitle: String?, busy: Boolean, onComplete: (CharArray) -> Unit) {
    val buf = remember(title) { CharArray(12) }
    var n by remember(title) { mutableIntStateOf(0) }

    fun press(c: Char) {
        if (busy || n >= length) return
        buf[n] = c
        n++
        if (n == length) {
            val pin = buf.copyOf(length)
            buf.fill('0'); n = 0
            onComplete(pin)
        }
    }

    Column(
        Modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Default.Lock, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall)
        if (subtitle != null) {
            Spacer(Modifier.height(6.dp))
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.secondary)
        }
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(if (length > 9) 6.dp else 10.dp)) {
            repeat(length) { i ->
                Box(
                    Modifier.size(if (length > 9) 14.dp else 16.dp).background(
                        if (i < n) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                        CircleShape,
                    )
                )
            }
        }
        Spacer(Modifier.height(28.dp))
        if (busy) {
            CircularProgressIndicator()
            Spacer(Modifier.height(8.dp))
            Text("Decrypting…", color = MaterialTheme.colorScheme.secondary)
        } else {
            val rows = listOf("123", "456", "789", " 0<")
            rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    row.forEach { c ->
                        when (c) {
                            ' ' -> Spacer(Modifier.size(76.dp))
                            '<' -> TextButton(onClick = { if (n > 0) { n--; buf[n] = '0' } }, Modifier.size(76.dp)) {
                                Text("⌫", fontSize = 24.sp)
                            }
                            else -> FilledTonalButton(onClick = { press(c) }, Modifier.size(76.dp), shape = CircleShape) {
                                Text(c.toString(), fontSize = 26.sp)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }
}

@Composable
fun SecretField(value: String, onChange: (String) -> Unit, label: String, show: Boolean) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) },
        singleLine = true, modifier = Modifier.fillMaxWidth(),
        visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
    )
}

@Composable
fun InfoCard(title: String, body: String, color: Color = MaterialTheme.colorScheme.surfaceVariant) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = color)) {
        Column(Modifier.padding(14.dp)) {
            Text(title, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(body, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
fun Centered(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) { content() }
}

private fun fmtEpoch(s: Long): String = if (s <= 0) "—" else
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault()).format(Instant.ofEpochSecond(s))

private fun fmtTtl(s: Long): String = when {
    s <= 0 -> "never expires"
    s < 3600 -> "${s / 60} min left"
    s < 86400 -> "${s / 3600} h left"
    else -> "${s / 86400} days left"
}

// =====================================================================
// Setup:  server → keys + root token → PIN
// =====================================================================

@Composable
fun SetupFlow(act: MainActivity, onDone: (VaultData) -> Unit) {
    var step by remember { mutableIntStateOf(0) }
    var url by remember { mutableStateOf("http://192.168.8.100:8200") }
    var shares by remember { mutableIntStateOf(5) }
    var keys by remember { mutableStateOf(List(5) { "" }) }
    var token by remember { mutableStateOf("") }
    var pinLen by remember { mutableIntStateOf(6) }
    var firstPin by remember { mutableStateOf<CharArray?>(null) }
    var msg by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var connected by remember { mutableStateOf(false) }
    var show by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    BackHandler(enabled = step > 0 && !busy) { step--; msg = null; firstPin = null }

    Scaffold { pad ->
        when (step) {
            0 -> Column(
                Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text("BaoLock setup", style = MaterialTheme.typography.headlineMedium)
                Text("Step 1 of 3 — your OpenBao server (local IP or VPN IP).", color = MaterialTheme.colorScheme.secondary)
                OutlinedTextField(
                    url, { url = it; connected = false }, label = { Text("Server address") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
                // Plain http is allowed on purpose for a LAN server, but it is worth saying out
                // loud what it costs: the root token rides in the X-Vault-Token header, so anyone
                // on the same network can read it off the wire.
                if (url.trim().startsWith("http://", ignoreCase = true)) {
                    Text(
                        "Plain http: the root token is sent unencrypted. Fine over a VPN or a " +
                            "network you trust; use https:// otherwise.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Button(enabled = !busy, onClick = {
                    busy = true; msg = null
                    scope.launch {
                        try {
                            val st = BaoApi(url, null).sealStatus()
                            shares = st.n.coerceIn(1, 10)
                            keys = List(shares) { keys.getOrElse(it) { "" } }
                            connected = true
                            msg = "Connected ✓  OpenBao ${st.version}\n" +
                                (if (st.sealed) "Currently SEALED" else "Currently unsealed") +
                                " · needs ${st.t} of ${st.n} keys"
                        } catch (e: Exception) {
                            msg = "Can't reach server: ${e.message}"
                        } finally { busy = false }
                    }
                }) { Text(if (busy) "Testing…" else "Test connection") }
                msg?.let { Text(it) }
                Button(enabled = connected, onClick = { msg = null; step = 1 }, modifier = Modifier.fillMaxWidth()) { Text("Next") }
            }

            1 -> Column(
                Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Keys & root token", style = MaterialTheme.typography.headlineMedium)
                Text("Step 2 of 3 — these will be locked inside the phone's secure hardware and your PIN.",
                    color = MaterialTheme.colorScheme.secondary)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(show, { show = it }); Spacer(Modifier.width(8.dp)); Text("Show what I type")
                }
                keys.forEachIndexed { i, k ->
                    SecretField(k, { v -> keys = keys.toMutableList().also { it[i] = v.trim() } }, "Unseal key ${i + 1}", show)
                }
                SecretField(token, { token = it.trim() }, "Root token", show)
                Button(
                    enabled = !busy && token.isNotBlank() && keys.any { it.isNotBlank() },
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        busy = true; msg = null
                        scope.launch {
                            try {
                                val api = BaoApi(url, token)
                                if (api.sealStatus().sealed) {
                                    val st = api.unsealAll(keys)
                                    if (st.sealed) throw Exception("Server is sealed and these keys didn't unseal it. Check the keys.")
                                }
                                val me = api.lookupSelf()
                                val pol = me.optJSONArray("policies")?.toString() ?: ""
                                if (!pol.contains("\"root\"")) msg = "Note: this token isn't a root token — some screens may be empty."
                                step = 2
                            } catch (e: Exception) {
                                msg = "Verification failed: ${e.message}"
                            } finally { busy = false }
                        }
                    },
                ) { Text(if (busy) "Verifying…" else "Verify & continue") }
                msg?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }

            else -> Column(
                Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(12.dp))
                Text("Step 3 of 3 — choose PIN length", color = MaterialTheme.colorScheme.secondary)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(8.dp)) {
                    listOf(6, 9, 12).forEach { l ->
                        FilterChip(selected = pinLen == l, enabled = firstPin == null && !busy,
                            onClick = { pinLen = l }, label = { Text("$l digits") })
                    }
                }
                Text("3 wrong PINs = everything is erased.", color = Danger, style = MaterialTheme.typography.bodySmall)
                PinPad(
                    length = pinLen,
                    title = if (firstPin == null) "Create PIN" else "Confirm PIN",
                    subtitle = msg ?: if (pinLen == 6) "12 digits is much stronger." else null,
                    busy = busy,
                ) { pin ->
                    val first = firstPin
                    if (first == null) {
                        firstPin = pin; msg = null
                    } else if (!first.contentEquals(pin)) {
                        first.fill('0'); pin.fill('0'); firstPin = null
                        msg = "PINs didn't match — start again"
                    } else {
                        busy = true
                        scope.launch {
                            val data = VaultData(url.trim().trimEnd('/'), token, keys.filter { it.isNotBlank() })
                            val ok = withContext(Dispatchers.Default) {
                                runCatching { act.store.save(pin, data) }
                            }
                            pin.fill('0'); first.fill('0'); firstPin = null; busy = false
                            ok.onSuccess { token = ""; keys = List(shares) { "" }; onDone(data) }
                                .onFailure { msg = "Couldn't save securely: ${it.message}" }
                        }
                    }
                }
            }
        }
    }
}

// =====================================================================
// Lock screen
// =====================================================================

@Composable
fun LockScreen(act: MainActivity, onUnlocked: (VaultData) -> Unit) {
    var busy by remember { mutableStateOf(false) }
    var left by remember { mutableIntStateOf(MAX_ATTEMPTS - act.store.failures) }
    var err by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    Scaffold { pad ->
        Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.Center) {
            PinPad(
                length = act.store.pinLength,
                title = "Enter PIN" + "​".repeat(attempt), // resets dots after each try
                subtitle = err ?: "$left attempts before everything is erased",
                busy = busy,
            ) { pin ->
                busy = true
                scope.launch {
                    val res = withContext(Dispatchers.Default) { runCatching { act.store.tryUnlock(pin) } }
                    pin.fill('0'); busy = false; attempt++
                    val data = res.getOrNull()
                    val failure = res.exceptionOrNull()
                    when {
                        data != null -> onUnlocked(data)
                        // Only a PIN that was actually tested and found wrong costs an attempt.
                        // Anything that stopped us testing it leaves the count alone and erases
                        // nothing: a phone that cannot reach its own keystore for a moment must
                        // not destroy the only copy of the unseal keys.
                        failure != null -> err = "Secure storage unavailable: ${failure.message}" +
                            "\nNothing was erased. Try again, or unlock the phone first."
                        else -> {
                            left = MAX_ATTEMPTS - act.store.failures
                            if (left <= 0) Wiper.wipe(act)
                            else err = "Wrong PIN — $left attempt${if (left == 1) "" else "s"} left before wipe"
                        }
                    }
                }
            }
        }
    }
}

// =====================================================================
// Home
// =====================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(act: MainActivity, s: VaultData) {
    val api = remember(s) { BaoApi(s.url, s.token) }
    var tab by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf<SealStatus?>(null) }
    var statusErr by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var confirmSeal by remember { mutableStateOf(false) }
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val say: (String) -> Unit = { m -> scope.launch { snack.showSnackbar(m) } }

    LaunchedEffect(refresh) {
        runCatching { api.sealStatus() }
            .onSuccess { status = it; statusErr = null }
            .onFailure { statusErr = it.message }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("BaoLock", fontWeight = FontWeight.Bold)
                        val st = status
                        Text(
                            when {
                                statusErr != null -> "● Unreachable"
                                st == null -> "Checking…"
                                st.sealed -> "● SEALED"
                                else -> "● Unsealed · ${st.version}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (st?.sealed == false && statusErr == null) MaterialTheme.colorScheme.primary else Danger,
                        )
                    }
                },
                actions = {
                    Button(
                        onClick = { confirmSeal = true },
                        colors = ButtonDefaults.buttonColors(containerColor = Danger, contentColor = Color.White),
                    ) { Text("SEAL", fontWeight = FontWeight.Bold) }
                    IconButton(onClick = { act.lock() }) { Icon(Icons.Default.Lock, "Lock app") }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(tab == 0, { tab = 0 }, { Icon(Icons.Default.Lock, null) }, label = { Text("Secrets") })
                NavigationBarItem(tab == 1, { tab = 1 }, { Icon(Icons.Default.Person, null) }, label = { Text("Access") })
                NavigationBarItem(tab == 2, { tab = 2 }, { Icon(Icons.Default.Settings, null) }, label = { Text("Server") })
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                0 -> SecretsTab(act, api, refresh)
                1 -> AccessTab(api, say)
                else -> ServerTab(act, api, s, status, statusErr, say) { refresh++ }
            }
        }
    }

    if (confirmSeal) {
        AlertDialog(
            onDismissRequest = { confirmSeal = false },
            title = { Text("Seal OpenBao now?") },
            text = { Text("The server stops answering every request until it is unsealed again with the keys.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = Danger, contentColor = Color.White),
                    onClick = {
                        confirmSeal = false
                        scope.launch {
                            runCatching { api.seal() }
                                .onSuccess { say("OpenBao sealed 🔒") }
                                .onFailure { say("Seal failed: ${it.message}") }
                            refresh++
                        }
                    },
                ) { Text("SEAL") }
            },
            dismissButton = { TextButton({ confirmSeal = false }) { Text("Cancel") } },
        )
    }
}

// ---------------- Secrets ----------------

@Composable
fun SecretsTab(act: MainActivity, api: BaoApi, refresh: Int) {
    var mounts by remember { mutableStateOf<List<Mount>?>(null) }
    var mount by remember { mutableStateOf<Mount?>(null) }
    var folder by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf<String?>(null) }
    var err by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(refresh) {
        err = null
        runCatching { api.mounts() }.onSuccess { mounts = it }.onFailure { err = it.message }
    }

    fun up() {
        when {
            secret != null -> secret = null
            folder.isNotEmpty() -> folder = folder.trimEnd('/').substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
            else -> mount = null
        }
    }
    BackHandler(enabled = mount != null) { up() }

    val m = mount
    val sec = secret
    when {
        m == null -> {
            val list = mounts
            when {
                err != null -> Centered { Text("Couldn't load engines:\n$err", textAlign = TextAlign.Center) }
                list == null -> Centered { CircularProgressIndicator() }
                else -> LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                    item { Text("Secrets engines", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 12.dp)) }
                    items(list) { mt ->
                        Card(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable(enabled = mt.browsable) {
                                mount = mt; folder = ""; secret = null
                            }
                        ) {
                            Column(Modifier.padding(14.dp)) {
                                Text("${mt.path}/", fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                                Text(
                                    mt.type + (if (mt.kvVersion == 2) " v2" else "") +
                                        (if (mt.description.isNotBlank()) " · ${mt.description}" else "") +
                                        (if (!mt.browsable) " · view in web UI" else ""),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary,
                                )
                            }
                        }
                    }
                }
            }
        }
        sec != null -> SecretView(act, api, m, sec) { up() }
        else -> FolderView(api, m, folder, onBack = { up() }, onOpen = { k ->
            if (k.endsWith("/")) folder += k else secret = folder + k
        })
    }
}

@Composable
fun PathHeader(text: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(4.dp)) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
        Text(text, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.titleSmall, maxLines = 2)
    }
    HorizontalDivider()
}

@Composable
fun FolderView(api: BaoApi, m: Mount, folder: String, onBack: () -> Unit, onOpen: (String) -> Unit) {
    var keys by remember(m, folder) { mutableStateOf<List<String>?>(null) }
    var err by remember(m, folder) { mutableStateOf<String?>(null) }
    var filter by remember(m, folder) { mutableStateOf("") }
    LaunchedEffect(m, folder) {
        runCatching { api.list(m, folder) }.onSuccess { keys = it }.onFailure { err = it.message }
    }
    Column(Modifier.fillMaxSize()) {
        PathHeader("${m.path}/$folder", onBack)
        val k = keys
        when {
            err != null -> Centered { Text("Error: $err") }
            k == null -> Centered { CircularProgressIndicator() }
            k.isEmpty() -> Centered { Text("Empty") }
            else -> {
                if (k.size > 8) {
                    OutlinedTextField(filter, { filter = it }, label = { Text("Search") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp))
                }
                LazyColumn(Modifier.fillMaxSize()) {
                    items(k.filter { it.contains(filter, ignoreCase = true) }) { key ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onOpen(key) }.padding(horizontal = 16.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(if (key.endsWith("/")) "📁" else "🔑", fontSize = 20.sp)
                            Spacer(Modifier.width(14.dp))
                            Text(key, fontFamily = FontFamily.Monospace)
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
fun SecretView(act: MainActivity, api: BaoApi, m: Mount, key: String, onBack: () -> Unit) {
    var data by remember(m, key) { mutableStateOf<List<Pair<String, String>>?>(null) }
    var version by remember(m, key) { mutableStateOf<Int?>(null) }
    var err by remember(m, key) { mutableStateOf<String?>(null) }
    var shown by remember(m, key) { mutableStateOf(setOf<String>()) }
    LaunchedEffect(m, key) {
        runCatching { api.read(m, key) }
            .onSuccess { data = it.first; version = it.second }
            .onFailure { err = it.message }
    }
    Column(Modifier.fillMaxSize()) {
        PathHeader("${m.path}/$key" + (version?.let { "  (v$it)" } ?: ""), onBack)
        val d = data
        when {
            err != null -> Centered { Text("Error: $err") }
            d == null -> Centered { CircularProgressIndicator() }
            d.isEmpty() -> Centered { Text("No values") }
            else -> LazyColumn(Modifier.fillMaxSize().padding(12.dp)) {
                items(d) { (k, v) ->
                    Card(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                        Column(Modifier.padding(14.dp)) {
                            Text(k, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                if (k in shown) v else "••••••••••••",
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                                OutlinedButton(onClick = { shown = if (k in shown) shown - k else shown + k }) {
                                    Text(if (k in shown) "Hide" else "Show")
                                }
                                FilledTonalButton(onClick = { Clip.copy(act, k, v) }) { Text("Copy (30s)") }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------- Access ----------------

@Composable
fun AccessTab(api: BaoApi, say: (String) -> Unit) {
    var tokens by remember { mutableStateOf<List<TokenInfo>?>(null) }
    var auths by remember { mutableStateOf<List<NamedItem>>(emptyList()) }
    var audits by remember { mutableStateOf<List<NamedItem>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var revoke by remember { mutableStateOf<TokenInfo?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(reload) {
        err = null; tokens = null
        runCatching { api.tokens() }.onSuccess { tokens = it }.onFailure { err = it.message }
        auths = runCatching { api.authMethods() }.getOrDefault(emptyList())
        audits = runCatching { api.auditDevices() }.getOrNull()
    }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                Text("Who has access", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = { reload++ }) { Icon(Icons.Default.Refresh, "Refresh") }
            }
            InfoCard(
                "About IPs & devices",
                "OpenBao doesn't keep a live list of connections. Below is every active token (each login, app or " +
                    "service holding access). Source IP, user-agent and the exact secrets read are only recorded by " +
                    "an audit device in its log on the server" +
                    (if (audits.isNullOrEmpty()) " — and none is enabled right now." else "."),
            )
        }
        val t = tokens
        when {
            err != null -> item { Text("Couldn't list tokens: $err", color = MaterialTheme.colorScheme.error) }
            t == null -> item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
            else -> {
                item { Text("Active tokens (${t.size})", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp)) }
                items(t) { tk ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(tk.displayName.ifBlank { "(no name)" }, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                if (tk.isSelf) Text("THIS APP", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
                            }
                            Text("Policies: ${tk.policies.joinToString()}", style = MaterialTheme.typography.bodySmall)
                            Text("Login path: ${tk.path.ifBlank { "—" }}", style = MaterialTheme.typography.bodySmall)
                            Text("Created ${fmtEpoch(tk.created)} · ${fmtTtl(tk.ttl)}", style = MaterialTheme.typography.bodySmall)
                            if (tk.meta.isNotEmpty()) Text("Info: " + tk.meta.entries.joinToString { "${it.key}=${it.value}" }, style = MaterialTheme.typography.bodySmall)
                            if (tk.entityId.isNotBlank()) Text("Entity: ${tk.entityId}", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                            if (!tk.isSelf) {
                                TextButton(onClick = { revoke = tk }) { Text("Revoke access", color = Danger) }
                            }
                        }
                    }
                }
            }
        }
        item { Text("Login methods", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp)) }
        items(auths) { a -> Text("• ${a.path}  (${a.type})", fontFamily = FontFamily.Monospace) }
        item { Text("Audit devices", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp)) }
        val au = audits
        if (au.isNullOrEmpty()) item { Text("None enabled — enable one on the server to record IPs.", color = MaterialTheme.colorScheme.secondary) }
        else items(au) { a -> Text("• ${a.path}  (${a.type})", fontFamily = FontFamily.Monospace) }
        item { Spacer(Modifier.height(24.dp)) }
    }

    revoke?.let { tk ->
        AlertDialog(
            onDismissRequest = { revoke = null },
            title = { Text("Revoke ${tk.displayName}?") },
            text = { Text("That token, and every token created from it, loses access immediately.") },
            confirmButton = {
                Button(colors = ButtonDefaults.buttonColors(containerColor = Danger, contentColor = Color.White), onClick = {
                    revoke = null
                    scope.launch {
                        runCatching { api.revokeAccessor(tk.accessor) }
                            .onSuccess { say("Revoked"); reload++ }
                            .onFailure { say("Failed: ${it.message}") }
                    }
                }) { Text("Revoke") }
            },
            dismissButton = { TextButton({ revoke = null }) { Text("Cancel") } },
        )
    }
}

// ---------------- Server ----------------

@Composable
fun ServerTab(
    act: MainActivity, api: BaoApi, s: VaultData, status: SealStatus?, statusErr: String?,
    say: (String) -> Unit, onRefresh: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var confirmWipe by remember { mutableStateOf(false) }
    val protection = remember { Crypto.keyProtectionLevel() }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(s.url, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                when {
                    statusErr != null -> Text("Unreachable: $statusErr", color = Danger)
                    status == null -> Text("Checking…")
                    else -> {
                        Text(if (status.sealed) "SEALED 🔒" else "Unsealed ✓",
                            color = if (status.sealed) Danger else MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        Text("Version ${status.version}  ·  cluster ${status.clusterName.ifBlank { "—" }}")
                        Text("Unseal threshold ${status.t} of ${status.n}" +
                            if (status.sealed && status.progress > 0) "  ·  progress ${status.progress}" else "")
                    }
                }
            }
        }
        OutlinedButton(onClick = onRefresh, modifier = Modifier.fillMaxWidth()) { Text("Refresh status") }

        Button(
            enabled = !busy && status?.sealed == true,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                busy = true
                scope.launch {
                    runCatching { api.unsealAll(s.unsealKeys) }
                        .onSuccess { say(if (it.sealed) "Still sealed (${it.progress}/${it.t})" else "Unsealed ✓") }
                        .onFailure { say("Unseal failed: ${it.message}") }
                    busy = false; onRefresh()
                }
            },
        ) { Text(if (busy) "Unsealing…" else "Unseal with stored keys") }

        OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
            runCatching { act.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(api.uiSealUrl))) }
        }) { Text("Open Seal page in browser") }

        InfoCard("Key protection", "Your keys are encrypted with Argon2id(PIN) + AES-256-GCM, then sealed by a " +
            "non-exportable key in: $protection.")

        HorizontalDivider()
        OutlinedButton(onClick = { act.lock() }, modifier = Modifier.fillMaxWidth()) { Text("Lock app now") }
        Button(
            onClick = { confirmWipe = true }, modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = Danger, contentColor = Color.White),
        ) { Text("Erase everything & uninstall") }
    }

    if (confirmWipe) {
        AlertDialog(
            onDismissRequest = { confirmWipe = false },
            title = { Text("Erase BaoLock?") },
            text = { Text("Destroys the stored keys and token on this phone. Your OpenBao server is not touched.") },
            confirmButton = {
                Button(colors = ButtonDefaults.buttonColors(containerColor = Danger, contentColor = Color.White),
                    onClick = { confirmWipe = false; Wiper.wipe(act) }) { Text("Erase") }
            },
            dismissButton = { TextButton({ confirmWipe = false }) { Text("Cancel") } },
        )
    }
}

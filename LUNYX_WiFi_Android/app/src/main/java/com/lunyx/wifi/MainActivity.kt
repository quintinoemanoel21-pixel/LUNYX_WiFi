package com.lunyx.wifi

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

private val Bg = Color(0xFF080D18)
private val Panel = Color(0xFF111C2E)
private val Blue = Color(0xFF229DFF)
private val Muted = Color(0xFF9AAAC0)
private val White = Color(0xFFF4F8FF)
private val Green = Color(0xFF55D69E)

class MainActivity : ComponentActivity() {
    private lateinit var wifiManager: WifiManager
    private var scanCallback by mutableStateOf<List<WifiRow>>(emptyList())
    private var scanMessage by mutableStateOf("Toque em atualizar para procurar redes próximas.")
    private var scanReceiverRegistered = false
    private var qrResult by mutableStateOf<WifiQrData?>(null)
    private var qrMessage by mutableStateOf("Importe uma imagem do QR Code de compartilhamento do Wi-Fi.")
    private val qrImagePicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) readWifiQr(uri)
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            (Build.VERSION.SDK_INT >= 33 && grants[Manifest.permission.NEARBY_WIFI_DEVICES] == true)
        if (granted) scanWifi() else scanMessage = "Permissão negada. A busca de redes não foi iniciada."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Blue, background = Bg, surface = Panel,
                onBackground = White, onSurface = White
            )) {
                LunyxApp(
                    context = this,
                    networks = scanCallback,
                    scanMessage = scanMessage,
                    qrResult = qrResult,
                    qrMessage = qrMessage,
                    onPickQr = { qrImagePicker.launch("image/*") },
                    onCopyPassword = { value ->
                        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("Senha Wi-Fi", value))
                        qrMessage = "Senha copiada."
                    },
                    onScan = ::requestScanPermission,
                    onLogout = { }
                )
            }
        }
    }

    private fun requestScanPermission() {
        val needed = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) needed.add(Manifest.permission.NEARBY_WIFI_DEVICES)
        val missing = needed.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) scanWifi() else permissionLauncher.launch(missing.toTypedArray())
    }

    @Suppress("DEPRECATION")
    private fun scanWifi() {
        if (!wifiManager.isWifiEnabled) {
            scanMessage = "Ative o Wi-Fi do aparelho para procurar redes."
            scanCallback = emptyList()
            return
        }
        if (!scanReceiverRegistered) {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    val results = try { wifiManager.scanResults } catch (_: SecurityException) { emptyList() }
                    scanCallback = results
                        .filter { it.SSID.isNotBlank() }
                        .distinctBy { it.BSSID }
                        .sortedByDescending { it.level }
                        .map { WifiRow(it.SSID, it.level, it.capabilities) }
                    scanMessage = if (scanCallback.isEmpty())
                        "Nenhuma rede retornada. O Android pode limitar novas varreduras."
                    else "${scanCallback.size} rede(s) encontrada(s) nas proximidades."
                }
            }
            ContextCompat.registerReceiver(
                this, receiver, IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            scanReceiverRegistered = true
            scanReceiver = receiver
        }
        scanMessage = "Procurando redes próximas…"
        try {
            val started = wifiManager.startScan()
            if (!started) scanMessage = "O Android limitou a varredura. Tente novamente em instantes."
        } catch (_: SecurityException) {
            scanMessage = "Permissão insuficiente para procurar redes."
        }
    }

    private fun readWifiQr(uri: Uri) {
        qrResult = null
        qrMessage = "Lendo QR Code..."
        try {
            val image = InputImage.fromFilePath(this, uri)
            val options = BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .build()
            val scanner = BarcodeScanning.getClient(options)
            scanner.process(image)
                .addOnSuccessListener { codes ->
                    val raw = codes.firstNotNullOfOrNull { it.rawValue }
                    val parsed = raw?.let { parseWifiQr(it) }
                    if (parsed != null) {
                        qrResult = parsed
                        qrMessage = "QR Code Wi-Fi reconhecido."
                    } else {
                        qrMessage = "Não encontrei um QR Code de compartilhamento Wi-Fi válido nessa imagem."
                    }
                }
                .addOnFailureListener {
                    qrMessage = "Não foi possível ler a imagem. Tente uma captura mais nítida."
                }
                .addOnCompleteListener { scanner.close() }
        } catch (_: Exception) {
            qrMessage = "Não foi possível abrir essa imagem."
        }
    }

    private var scanReceiver: BroadcastReceiver? = null

    override fun onDestroy() {
        if (scanReceiverRegistered) {
            try { unregisterReceiver(scanReceiver) } catch (_: Exception) { }
        }
        super.onDestroy()
    }
}

private data class WifiRow(val ssid: String, val level: Int, val security: String)
private data class WifiQrData(val ssid: String, val password: String?, val security: String)

private fun parseWifiQr(raw: String): WifiQrData? {
    if (!raw.startsWith("WIFI:", ignoreCase = true)) return null
    val body = raw.substringAfter(':')
    val fields = linkedMapOf<String, String>()
    var key = StringBuilder()
    var value = StringBuilder()
    var readingValue = false
    var escaped = false

    fun saveField() {
        if (key.isNotEmpty()) fields[key.toString()] = value.toString()
        key = StringBuilder()
        value = StringBuilder()
        readingValue = false
    }

    for (ch in body) {
        if (escaped) {
            (if (readingValue) value else key).append(ch)
            escaped = false
        } else when (ch) {
            '\\' -> escaped = true
            ':' -> if (!readingValue) readingValue = true else value.append(ch)
            ';' -> saveField()
            else -> (if (readingValue) value else key).append(ch)
        }
    }
    if (key.isNotEmpty()) saveField()

    val ssid = fields["S"]?.takeIf { it.isNotBlank() } ?: return null
    val password = fields["P"]?.takeIf { it.isNotEmpty() }
    val security = fields["T"]?.takeIf { it.isNotBlank() } ?: "Não informada"
    return WifiQrData(ssid, password, security)
}

@Composable
private fun LunyxApp(
    context: Context,
    networks: List<WifiRow>,
    scanMessage: String,
    qrResult: WifiQrData?,
    qrMessage: String,
    onPickQr: () -> Unit,
    onCopyPassword: (String) -> Unit,
    onScan: () -> Unit,
    onLogout: () -> Unit
) {
    var loggedIn by remember { mutableStateOf(false) }
    var registering by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }

    if (!loggedIn) {
        AuthScreen(
            registering = registering,
            email = email, onEmail = { email = it },
            password = password, onPassword = { password = it },
            message = message,
            onSubmit = {
                val cleanEmail = email.trim().lowercase()
                if (!cleanEmail.contains("@") || password.length < 8) {
                    message = "Use um e-mail válido e uma senha com pelo menos 8 caracteres."
                } else {
                    val prefs = context.getSharedPreferences("lunyx_local_accounts", Context.MODE_PRIVATE)
                    val key = cleanEmail
                    if (registering) {
                        if (prefs.contains("$key.salt")) message = "Já existe uma conta local com esse e-mail."
                        else {
                            val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
                            val hash = hashPassword(password, salt)
                            prefs.edit()
                                .putString("$key.salt", salt.toHex())
                                .putString("$key.hash", hash)
                                .apply()
                            message = "Conta criada neste aparelho. Entre para continuar."
                            registering = false
                            password = ""
                        }
                    } else {
                        val saltHex = prefs.getString("$key.salt", null)
                        val savedHash = prefs.getString("$key.hash", null)
                        if (saltHex == null || savedHash == null) {
                            message = "Conta local não encontrada. Crie uma conta neste aparelho."
                        } else {
                            val valid = hashPassword(password, saltHex.hexToBytes()) == savedHash
                            if (valid) { loggedIn = true; message = "" }
                            else message = "E-mail ou senha incorretos."
                        }
                    }
                }
            },
            onToggle = {
                registering = !registering
                message = ""
            }
        )
    } else {
        Dashboard(
            networks = networks,
            scanMessage = scanMessage,
            qrResult = qrResult,
            qrMessage = qrMessage,
            onPickQr = onPickQr,
            onCopyPassword = onCopyPassword,
            onScan = onScan,
            onLogout = {
                loggedIn = false
                password = ""
                onLogout()
            }
        )
    }
}

private fun hashPassword(password: String, salt: ByteArray): String {
    val spec = PBEKeySpec(password.toCharArray(), salt, 120_000, 256)
    val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    spec.clearPassword()
    return bytes.toHex()
}

private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
private fun String.hexToBytes() = chunked(2).map { it.toInt(16).toByte() }.toByteArray()

@Composable
private fun AuthScreen(
    registering: Boolean,
    email: String, onEmail: (String) -> Unit,
    password: String, onPassword: (String) -> Unit,
    message: String, onSubmit: () -> Unit, onToggle: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().background(Bg).padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text("LUNYX", color = Blue, fontSize = 36.sp, fontWeight = FontWeight.Black)
        Text("WI-FI NETWORK", color = Muted, fontSize = 11.sp, letterSpacing = 3.sp)
        Spacer(Modifier.height(40.dp))
        Text(if (registering) "Criar conta" else "Acesse sua conta", color = White,
            fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text("Conta local armazenada somente neste aparelho.", color = Muted, fontSize = 13.sp)
        Spacer(Modifier.height(26.dp))
        OutlinedTextField(
            value = email, onValueChange = onEmail, modifier = Modifier.fillMaxWidth(),
            label = { Text("E-mail") }, singleLine = true, colors = fieldColors()
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = password, onValueChange = onPassword, modifier = Modifier.fillMaxWidth(),
            label = { Text("Senha (mínimo 8 caracteres)") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), colors = fieldColors()
        )
        if (message.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            Text(message, color = Color(0xFFFFB86B), fontSize = 12.sp)
        }
        Spacer(Modifier.height(22.dp))
        Button(onClick = onSubmit, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text(if (registering) "CRIAR CONTA" else "ENTRAR", fontWeight = FontWeight.Bold)
        }
        TextButton(onClick = onToggle, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text(if (registering) "Já tenho conta" else "Criar uma conta", color = Blue)
        }
        Spacer(Modifier.height(18.dp))
        Text("ACESSO LOCAL • NÃO SINCRONIZA ENTRE APARELHOS", color = Muted,
            fontSize = 9.sp, letterSpacing = 1.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Blue, unfocusedBorderColor = Color(0xFF33445C),
    focusedLabelColor = Blue, unfocusedLabelColor = Muted, cursorColor = Blue,
    focusedTextColor = White, unfocusedTextColor = White
)

@Composable
private fun Dashboard(
    networks: List<WifiRow>,
    scanMessage: String,
    qrResult: WifiQrData?,
    qrMessage: String,
    onPickQr: () -> Unit,
    onCopyPassword: (String) -> Unit,
    onScan: () -> Unit,
    onLogout: () -> Unit
) {
    Column(Modifier.fillMaxSize().background(Bg).padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("LUNYX", color = Blue, fontSize = 27.sp, fontWeight = FontWeight.Black)
                Text("PAINEL DE REDE", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp)
            }
            TextButton(onClick = onLogout) { Text("SAIR", color = Muted) }
        }
        Spacer(Modifier.height(16.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Panel),
            shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                Text("Ler QR Code de Wi-Fi", color = White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text("Importe a imagem do QR Code compartilhado pelo Android para visualizar os dados nele contidos.",
                    color = Muted, fontSize = 11.sp)
                Spacer(Modifier.height(10.dp))
                Button(onClick = onPickQr, modifier = Modifier.fillMaxWidth()) {
                    Text("IMPORTAR QR CODE")
                }
                Text(qrMessage, color = Blue, fontSize = 11.sp)
                if (qrResult != null) {
                    Spacer(Modifier.height(8.dp))
                    Text("Rede: ${qrResult.ssid}", color = White, fontWeight = FontWeight.SemiBold)
                    Text("Segurança: ${qrResult.security}", color = Muted, fontSize = 11.sp)
                    if (qrResult.password != null) {
                        Text("Senha: ${qrResult.password}", color = White, fontSize = 14.sp)
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton(onClick = { onCopyPassword(qrResult.password) },
                            modifier = Modifier.fillMaxWidth()) {
                            Text("COPIAR SENHA")
                        }
                    } else {
                        Text("Este QR Code não contém senha (rede aberta ou sem senha informada).",
                            color = Muted, fontSize = 11.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("Redes próximas", color = White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
        Text("Identifica redes visíveis e informações públicas do sinal.", color = Muted, fontSize = 12.sp)
        Spacer(Modifier.height(14.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Panel),
            shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text(scanMessage, color = Muted, fontSize = 12.sp)
                Spacer(Modifier.height(12.dp))
                Button(onClick = onScan, modifier = Modifier.fillMaxWidth()) {
                    Text("PROCURAR REDES")
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        if (networks.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Nenhuma rede listada ainda.", color = Muted, fontSize = 13.sp)
            }
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                items(networks) { network ->
                    Card(colors = CardDefaults.cardColors(containerColor = Panel),
                        shape = RoundedCornerShape(14.dp)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp)) {
                            Text(network.ssid, color = White, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(4.dp))
                            Text("Sinal: ${network.level} dBm • ${signalLabel(network.level)}",
                                color = Blue, fontSize = 12.sp)
                            Text("Segurança anunciada: ${securityLabel(network.security)}",
                                color = Muted, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF14243A))) {
            Column(Modifier.padding(13.dp)) {
                Text("Privacidade e autorização", color = Blue, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    "A busca de redes próximas não revela senhas. A senha só é exibida quando está presente em um QR Code de Wi-Fi que você selecionou para importar.",
                    color = Muted, fontSize = 11.sp
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("LUNYX WiFi • v1.2.0", color = Muted, fontSize = 10.sp,
            modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}

private fun signalLabel(dbm: Int) = when {
    dbm >= -55 -> "Excelente"
    dbm >= -67 -> "Boa"
    dbm >= -75 -> "Regular"
    else -> "Fraca"
}

private fun securityLabel(capabilities: String) = when {
    capabilities.contains("WPA3", true) -> "WPA3"
    capabilities.contains("WPA2", true) -> "WPA2"
    capabilities.contains("WPA", true) -> "WPA"
    capabilities.contains("WEP", true) -> "WEP (antigo)"
    else -> "Aberta ou não identificada"
}

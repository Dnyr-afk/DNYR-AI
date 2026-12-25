package com.dnyr.ai

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.text.TextUtils
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

private data class ChatMessage(val text: String, val fromUser: Boolean)

class MainActivity : ComponentActivity() {
    private var speaker: TextToSpeech? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        speaker = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) speaker?.language = Locale("ar")
        }
        setContent {
            DnyrHome(
                accessibilityEnabled = { isAccessibilityServiceEnabled(this, ComponentName(this, com.dnyr.ai.automation.DnyrAccessibilityService::class.java)) },
                openAccessibilitySettings = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                onCommand = ::runCommand,
                onSpeak = { speaker?.speak(it, TextToSpeech.QUEUE_FLUSH, null, "dnyr-response") }
            )
        }
    }

    override fun onDestroy() {
        speaker?.stop()
        speaker?.shutdown()
        super.onDestroy()
    }

    private fun runCommand(raw: String): String {
        val text = raw.trim().lowercase(Locale.ROOT)
        if (text.isEmpty()) return "اكتب أمر الأول."
        return try {
            when {
                has(text, "مساعدة", "help", "تقدر تعمل ايه") ->
                    "أنا DNYR AI. أقدر أفتح تطبيقاتك وصفحات إعدادات أندرويد، أبدأ بحثًا على الويب، وأجهز رقمًا في شاشة الاتصال. جرّب: افتح واتساب، افتح يوتيوب، افتح البلوتوث، أو ابحث عن الطقس."
                has(text, "الإعدادات", "الاعدادات", "settings") ->
                    launch(Intent(Settings.ACTION_SETTINGS), "تم فتح الإعدادات.")
                has(text, "الواي فاي", "wifi", "wi-fi") ->
                    launch(Intent(Settings.ACTION_WIFI_SETTINGS), "فتحت إعدادات Wi‑Fi.")
                has(text, "البلوتوث", "bluetooth") ->
                    launch(Intent(Settings.ACTION_BLUETOOTH_SETTINGS), "فتحت إعدادات Bluetooth.")
                has(text, "الشاشة", "display") ->
                    launch(Intent(Settings.ACTION_DISPLAY_SETTINGS), "فتحت إعدادات الشاشة.")
                has(text, "الصوت", "sound") ->
                    launch(Intent(Settings.ACTION_SOUND_SETTINGS), "فتحت إعدادات الصوت.")
                has(text, "البطارية", "battery") ->
                    launch(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS), "فتحت إعدادات البطارية.")
                has(text, "الكاميرا", "camera") ->
                    launch(Intent("android.media.action.IMAGE_CAPTURE"), "تم فتح الكاميرا.")
                has(text, "المتصفح", "الإنترنت", "الانترنت", "browser") ->
                    launch(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com")), "تم فتح المتصفح.")
                has(text, "يوتيوب", "youtube") -> openApp(listOf("com.google.android.youtube"), "يوتيوب")
                has(text, "واتساب", "whatsapp") -> openApp(listOf("com.whatsapp", "com.whatsapp.w4b"), "واتساب")
                has(text, "تيليجرام", "telegram") -> openApp(listOf("org.telegram.messenger"), "تيليجرام")
                has(text, "فيسبوك", "facebook") -> openApp(listOf("com.facebook.katana"), "فيسبوك")
                has(text, "انستجرام", "إنستجرام", "instagram") -> openApp(listOf("com.instagram.android"), "إنستجرام")
                text.startsWith("اتصل ") || text.startsWith("كلم ") -> {
                    val number = raw.substringAfter(' ').trim().replace(" ", "")
                    if (number.isBlank()) "اكتب رقم الهاتف بعد كلمة اتصل."
                    else launch(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")), "جهزت الرقم في شاشة الاتصال. راجعه واضغط اتصال بنفسك.")
                }
                text.startsWith("ابحث عن ") || text.startsWith("دور على ") -> {
                    val query = raw.substringAfter(' ').substringAfter(' ').trim()
                    launch(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(query))), "بدأت البحث عن: $query")
                }
                else -> "مش لاقي أمر مطابق لـ «$raw». اكتب «مساعدة» لعرض الأوامر المتاحة."
            }
        } catch (_: Exception) {
            "تعذر تنفيذ الأمر. تأكد إن التطبيق موجود وجرب تاني."
        }
    }

    private fun has(value: String, vararg terms: String) = terms.any(value::contains)

    private fun launch(intent: Intent, success: String): String {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            startActivity(intent)
            "$success أندرويد استقبل طلب الفتح."
        } catch (_: ActivityNotFoundException) {
            "مش لاقي تطبيق مناسب لتنفيذ الأمر."
        }
    }

    private fun openApp(packages: List<String>, label: String): String {
        for (packageName in packages) {
            val intent = packageManager.getLaunchIntentForPackage(packageName)
            if (intent != null) return launch(intent, "تم فتح $label.")
        }
        return "$label مش متثبت على الجهاز."
    }
}

@Composable
private fun DnyrHome(
    accessibilityEnabled: () -> Boolean,
    openAccessibilitySettings: () -> Unit,
    onCommand: (String) -> String,
    onSpeak: (String) -> Unit
) {
    var enabled by remember { mutableStateOf(accessibilityEnabled()) }
    var input by remember { mutableStateOf("") }
    val messages = remember {
        mutableStateListOf(ChatMessage("أنا DNYR AI. اكتب أمر أو استخدم الميكروفون، وهحاول أنفذه على جهازك.", false))
    }
    val voiceLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) {
            messages.add(ChatMessage(spoken, true))
            val reply = onCommand(spoken)
            messages.add(ChatMessage(reply, false))
            onSpeak(reply)
        }
    }
    val quickCommands = listOf("افتح واتساب", "افتح يوتيوب", "افتح الكاميرا", "الإعدادات")
    MaterialTheme(colorScheme = darkColorScheme(
        primary = Color(0xFF63E6BE),
        background = Color(0xFF090D12),
        surface = Color(0xFF121A22),
        onBackground = Color(0xFFEAF2F7),
        onSurface = Color(0xFFEAF2F7)
    )) {
        Surface(Modifier.fillMaxSize(), color = Color(0xFF090D12)) {
            Column(Modifier.fillMaxSize().padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("DNYR", color = Color(0xFF63E6BE), fontSize = 30.sp, fontWeight = FontWeight.Black)
                        Text("AI  •  PHONE ASSISTANT", color = Color(0xFF91A4B4), fontSize = 11.sp, letterSpacing = 2.sp)
                    }
                    Surface(color = Color(0xFF16372F), shape = RoundedCornerShape(50)) {
                        Text("● READY", Modifier.padding(horizontal = 12.dp, vertical = 7.dp), color = Color(0xFF63E6BE), fontSize = 10.sp)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF121A22))) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(if (enabled) "خدمة التحكم مفعّلة" else "التحكم المتقدم غير مفعّل", color = Color(0xFFEAF2F7), fontSize = 13.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = openAccessibilitySettings, modifier = Modifier.weight(1f)) {
                                Text("إعداد صلاحية التحكم", fontSize = 11.sp)
                            }
                            OutlinedButton(onClick = { enabled = accessibilityEnabled() }) { Text("تحديث", fontSize = 11.sp) }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(messages) { message ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = if (message.fromUser) Arrangement.End else Arrangement.Start) {
                            Surface(
                                color = if (message.fromUser) Color(0xFF164C40) else Color(0xFF18232D),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.widthIn(max = 310.dp)
                            ) {
                                Text(message.text, Modifier.padding(14.dp), color = Color(0xFFEAF2F7), fontSize = 15.sp)
                            }
                        }
                    }
                }
                Text("أوامر سريعة", color = Color(0xFF91A4B4), fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    quickCommands.forEach { command ->
                        SuggestionChip(onClick = {
                            messages.add(ChatMessage(command, true))
                            val reply = onCommand(command)
                            messages.add(ChatMessage(reply, false))
                            onSpeak(reply)
                        }, label = { Text(command, fontSize = 10.sp) })
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth().background(Color(0xFF18232D), RoundedCornerShape(18.dp)).padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BasicTextField(
                        value = input, onValueChange = { input = it },
                        modifier = Modifier.weight(1f).padding(8.dp),
                        textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 15.sp),
                        decorationBox = { inner ->
                            if (input.isEmpty()) Text("اكتب أمر لـ DNYR...", color = Color(0xFF718392))
                            inner()
                        }
                    )
                    IconButton(onClick = {
                        try {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar")
                                putExtra(RecognizerIntent.EXTRA_PROMPT, "قول الأمر")
                            }
                            voiceLauncher.launch(intent)
                        } catch (_: Exception) {
                            messages.add(ChatMessage("ميزة التعرف على الصوت غير متاحة على الجهاز.", false))
                        }
                    }) { Icon(Icons.Default.Mic, contentDescription = "صوت", tint = Color(0xFF63E6BE)) }
                    IconButton(onClick = {
                        val command = input.trim()
                        if (command.isNotEmpty()) {
                            messages.add(ChatMessage(command, true))
                            val reply = onCommand(command)
                            messages.add(ChatMessage(reply, false))
                            onSpeak(reply)
                            input = ""
                        }
                    }) { Icon(Icons.Default.Send, contentDescription = "تنفيذ", tint = Color(0xFF63E6BE)) }
                }
                Spacer(Modifier.height(6.dp))
                Text("التنفيذ يتم من خلال واجهات أندرويد الرسمية؛ المكالمات لا تتم إلا بعد تأكيدك.", color = Color(0xFF657786), fontSize = 10.sp)
            }
        }
    }
}

private fun isAccessibilityServiceEnabled(context: Context, service: ComponentName): Boolean {
    val enabledServices = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    ) ?: return false
    val expected = service.flattenToString()
    return TextUtils.SimpleStringSplitter(':').run {
        setString(enabledServices)
        any { it.equals(expected, ignoreCase = true) }
    }
}

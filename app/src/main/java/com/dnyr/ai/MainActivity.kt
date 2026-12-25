package com.dnyr.ai

import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.app.PendingIntent
import android.os.Build
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import android.text.TextUtils
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.posthog.PostHog
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import java.util.Locale

private data class ChatMessage(val text: String, val fromUser: Boolean)

private fun normalizeArabic(value: String): String = value.lowercase(Locale.ROOT)
    .replace(Regex("[\\u064B-\\u065F\\u0670]"), "")
    .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا')
    .replace('ة', 'ه').replace('ى', 'ي')
    .replace(Regex("\\s+"), " ").trim()

class MainActivity : ComponentActivity() {
    private lateinit var secrets: SecretStore
    private lateinit var gemini: GeminiClient
    private lateinit var github: GitHubClient
    private val terminalOutput = mutableStateOf("لم يتم تشغيل أوامر بعد.")
    private val terminalReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val result = intent.getBundleExtra("result")
            val stdout = result?.getString("stdout").orEmpty()
            val stderr = result?.getString("stderr").orEmpty()
            val exit = result?.getInt("exitCode", -1) ?: -1
            val error = result?.getString("errmsg").orEmpty()
            terminalOutput.value = (stdout + "\n" + stderr + "\n" + error + "\n[exit code: " + exit + "]").takeLast(12000)
            PostHog.capture("termux_command_completed", properties = mapOf("exit_code" to exit, "success" to (exit == 0)))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        secrets = SecretStore(this)
        gemini = GeminiClient()
        github = GitHubClient()
        val filter = android.content.IntentFilter("com.dnyr.ai.TERMUX_RESULT")
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(terminalReceiver, filter, Context.RECEIVER_NOT_EXPORTED) else registerReceiver(terminalReceiver, filter)
        setContent {
            DnyrApp(
                apiKeySaved = secrets.getApiKey().isNotBlank(),
                saveApiKey = { secrets.saveApiKey(it) },
                askAi = { prompt, history -> if (looksLikeDeviceTask(prompt) && (requiresAiDevicePlan(prompt) || !isDeviceCommand(prompt))) executeAiDevicePlan(prompt) else if (isDeviceCommand(prompt)) runCommand(prompt) else gemini.ask(secrets.getApiKey(), prompt, history) },
                githubTokenSaved = secrets.getGitHubToken().isNotBlank(),
                saveGithubToken = { secrets.saveGitHubToken(it) },
                loadGithubRepos = { github.repositories(secrets.getGitHubToken()) },
                loadGithubContents = { repository, path, branch -> github.contents(secrets.getGitHubToken(), repository, path, branch) },
                readGithubFile = { repository, path, branch -> github.readFile(secrets.getGitHubToken(), repository, path, branch) },
                writeGithubFile = { repository, path, branch, content, sha, message -> github.writeFile(secrets.getGitHubToken(), repository, path, branch, content, sha, message) },
                openAccessibility = {
                    PostHog.capture("accessibility_settings_opened")
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                },
                accessibilityEnabled = { isAccessibilityServiceEnabled(this, ComponentName(this, com.dnyr.ai.automation.DnyrAccessibilityService::class.java)) },
                runLocalCommand = ::runCommand,
                openTermux = ::openTermux,
                runTermuxCommand = ::runTermuxCommand,
                terminalOutput = { terminalOutput.value },
                readFile = { uri -> contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty() },
                writeFile = { uri, content -> contentResolver.openOutputStream(uri, "wt")?.bufferedWriter()?.use { it.write(content) } ?: error("تعذر فتح الملف للكتابة") }
            )
        }
    }


    private fun looksLikeDeviceTask(raw: String): Boolean {
        val q = normalizeArabic(raw)
        return listOf("افتح", "فتح", "افتحلي", "فتحلي", "شغل", "روح", "خش", "ادخل", "اضغط", "انقر", "اكتب",
            "ابعت", "ابعث", "ارسل", "ترسل", "تبعت", "تكتب", "تفتح", "تشغل", "تضغط",
            "احذف", "تحذف", "انقل", "تنقل", "صور", "تصور", "التقط", "تلتقط",
            "نزّل", "حمل", "اسحب", "مرر", "دور على", "تدور", "ابحث عن",
            "تحكم", "تتحكم", "نفذ", "نفذلي", "اعمل", "اشتغل على", "هديك الصلاحيات",
            "هديلك الصلاحيات", "اديلك الصلاحيات", "تقدر تتحكم", "التحكم في الهاتف").any { it in q }
    }

    private fun requiresAiDevicePlan(raw: String): Boolean {
        val q = normalizeArabic(raw)
        return listOf("عايزك", "محتاجك", "ممكن", "من فضلك", "وبعدها", "وبعدين",
            " ثم ", "وابعت", "وارسل", "واكتب", "واضغط", "وبعد كده", "وبعد ذلك",
            "تقدر تتحكم", "عايزك تتحكم", "تحكم في الهاتف", "نفذلي", "نفذ الأمر", "اشتغل على").any { it in " $q " }
    }

    private suspend fun executeAiDevicePlan(task: String): String {
        val key = secrets.getApiKey()
        if (key.isBlank()) return "المهمة محتاجة مفتاح Gemini عشان أحول كلامك لخطوات تنفيذ. أضف المفتاح من الإعدادات."
        val actions = gemini.planDeviceActions(key, task)
        if (actions.isEmpty()) return "فهمت إنك عايز أنفذ مهمة على الهاتف، لكن مقدرتش أحولها لخطوات آمنة وواضحة. وضّح التطبيق أو الخطوة الناقصة."
        val results = mutableListOf<String>()
        var stoppedEarly = false
        for ((index, action) in actions.withIndex()) {
            val result = runCommand(action)
            results.add("${index + 1}. $action — $result")
            delay(650)
            if (result.contains("فعّل خدمة") || result.contains("خدمة التحكم غير مفعّلة") ||
                result.contains("ملقتش عنصرًا") || result.contains("ملقتش تطبيق")) {
                stoppedEarly = true
                break
            }
        }
        PostHog.capture(
            "device_plan_executed",
            properties = mapOf("planned_step_count" to actions.size, "executed_step_count" to results.size, "stopped_early" to stoppedEarly)
        )
        return "نتيجة تنفيذ المهمة:\n" + results.joinToString("\n")
    }

    private fun runCommand(raw: String): String {
        val text = normalizeArabic(raw)
        if (text.isEmpty()) return "اكتب أمر الأول."
        return try {
            when {
                has(text, "مساعدة", "help", "تقدر تعمل ايه", "تقدر تتحكم", "التحكم في الهاتف") ->
                    "أقدر أفتح التطبيقات المثبتة، أتنقل بين الشاشات، أقرأ النصوص الظاهرة، أضغط العناصر بالاسم أو بالإحداثيات، أكتب في الحقول النشطة، وأسحب وأمرر الشاشة. أقدر كمان أحول بعض طلباتك المركبة لخطوات متتابعة باستخدام Gemini. فعّل خدمة DNYR AI من إعدادات إمكانية الوصول. بعض التطبيقات والشاشات المحمية أو العناصر غير المتاحة لخدمة الوصول قد تمنع التحكم."
                has(text, "ارجع", "رجوع", "للخلف", "back") -> accessibilityAction("back", "تم تنفيذ الرجوع.")
                has(text, "الرئيسية", "الشاشة الرئيسية", "home") -> accessibilityAction("home", "تم الانتقال للشاشة الرئيسية.")
                has(text, "الإشعارات", "الاشعارات", "notification shade") -> accessibilityAction("notifications", "تم فتح لوحة الإشعارات.")
                has(text, "الإعدادات السريعة", "الاعدادات السريعة", "quick settings") -> accessibilityAction("quick_settings", "تم فتح الإعدادات السريعة.")
                has(text, "التطبيقات الأخيرة", "التطبيقات المفتوحة", "recent apps") -> accessibilityAction("recents", "تم فتح التطبيقات الأخيرة.")
                has(text, "اقرأ الشاشة", "اقرا الشاشة", "محتوى الشاشة", "اعرض الشاشة") ->
                    com.dnyr.ai.automation.DnyrAccessibilityService.readVisibleScreen()
                text.startsWith("اكتب ") || text.startsWith("اكتب النص ") || text.startsWith("اكتب النص:") -> {
                    val value = raw.substringAfter("اكتب", "").trim().removePrefix("النص").trim().removePrefix(":").trim()
                    if (value.isBlank()) "اكتب النص المطلوب بعد كلمة «اكتب»."
                    else if (com.dnyr.ai.automation.DnyrAccessibilityService.typeText(value)) "تم إدخال النص في الحقل النشط."
                    else "ملقتش حقل كتابة نشط. اضغط داخل مربع الكتابة الأول."
                }
                text.startsWith("اضغط عند ") || text.startsWith("اضغط في ") -> {
                    val nums = Regex("(\\d+(?:\\.\\d+)?)").findAll(text).map { it.value.toFloat() }.toList()
                    if (nums.size < 2) "اكتب الإحداثيات بالشكل: اضغط عند 400 800."
                    else if (com.dnyr.ai.automation.DnyrAccessibilityService.tap(nums[0], nums[1])) "تم إرسال ضغطة للموقع المحدد."
                    else "تعذر تنفيذ الضغطة. تأكد من تفعيل خدمة التحكم."
                }
                text.startsWith("اسحب ") || text.startsWith("مرر من ") -> {
                    val nums = Regex("(\\d+(?:\\.\\d+)?)").findAll(text).map { it.value.toFloat() }.toList()
                    if (nums.size < 4) "حدد أربع قيم: اسحب 500 1200 500 300."
                    else if (com.dnyr.ai.automation.DnyrAccessibilityService.swipe(nums[0], nums[1], nums[2], nums[3])) "تم تنفيذ حركة السحب."
                    else "تعذر تنفيذ السحب. تأكد من تفعيل خدمة التحكم."
                }
                has(text, "انزل", "مرر لتحت", "اسكرول لتحت", "scroll down") ->
                    if (com.dnyr.ai.automation.DnyrAccessibilityService.scroll("down")) "تم التمرير لأسفل." else "تعذر التمرير في الشاشة الحالية."
                has(text, "اطلع لفوق", "مرر لفوق", "اسكرول لفوق", "scroll up") ->
                    if (com.dnyr.ai.automation.DnyrAccessibilityService.scroll("up")) "تم التمرير لأعلى." else "تعذر التمرير في الشاشة الحالية."
                has(text, "أول محادثة", "اول محادثة", "أول شات", "اول شات") &&
                    has(text, "واتساب", "whatsapp", "خش على", "ادخل على", "افتح") -> {
                    if (com.dnyr.ai.automation.DnyrAccessibilityService.clickFirstWhatsAppConversation())
                        "تم فتح أول محادثة ظاهرة في قائمة واتساب."
                    else
                        "مش قادر أحدد أول محادثة. افتح قائمة الدردشات في واتساب وتأكد إن خدمة DNYR AI مفعّلة من إعدادات إمكانية الوصول."
                }
                text.startsWith("اضغط على ") || text.startsWith("انقر على ") || text.startsWith("اختار ") -> {
                    val target = raw.substringAfter(' ').substringAfter(' ').trim()
                    if (target.isBlank()) "حدد اسم العنصر اللي عايز تضغط عليه."
                    else if (com.dnyr.ai.automation.DnyrAccessibilityService.clickVisibleText(target)) "ضغطت على «$target»."
                    else "ملقتش عنصرًا ظاهرًا قابلًا للضغط باسم «$target». اطلب «اقرأ الشاشة» للتأكد من النص الظاهر."
                }
                has(text, "ادخل الحالات", "افتح الحالات", "الحالات", "التحديثات") -> {
                    val ok = com.dnyr.ai.automation.DnyrAccessibilityService.clickVisibleText("الحالات") ||
                        com.dnyr.ai.automation.DnyrAccessibilityService.clickVisibleText("التحديثات")
                    if (ok) "تم الضغط على تبويب الحالات/التحديثات." else "مش لاقي تبويب الحالات ظاهرًا. افتح التطبيق أولًا واطلب «اقرأ الشاشة»."
                }
                has(text, "الصلاحيات", "إمكانية الوصول", "امكانية الوصول", "accessibility") -> launch(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), "فتحت إعدادات إمكانية الوصول. فعّل خدمة DNYR AI يدويًا ثم ارجع للتطبيق.")
                has(text, "الإعدادات", "الاعدادات", "settings") -> launch(Intent(Settings.ACTION_SETTINGS), "تم فتح الإعدادات.")
                has(text, "الواي فاي", "wifi", "wi-fi") -> launch(Intent(Settings.ACTION_WIFI_SETTINGS), "فتحت إعدادات Wi-Fi.")
                has(text, "البلوتوث", "bluetooth") -> launch(Intent(Settings.ACTION_BLUETOOTH_SETTINGS), "فتحت إعدادات Bluetooth.")
                has(text, "الشاشة", "display") -> launch(Intent(Settings.ACTION_DISPLAY_SETTINGS), "فتحت إعدادات الشاشة.")
                has(text, "الصوت", "sound") -> launch(Intent(Settings.ACTION_SOUND_SETTINGS), "فتحت إعدادات الصوت.")
                has(text, "البطارية", "battery") -> launch(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS), "فتحت إعدادات البطارية.")
                has(text, "الكاميرا", "camera") -> launch(Intent("android.media.action.IMAGE_CAPTURE"), "تم فتح الكاميرا.")
                has(text, "المتصفح", "الإنترنت", "الانترنت", "browser") -> launch(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com")), "تم فتح المتصفح.")
                has(text, "يوتيوب", "youtube") -> openApp(listOf("com.google.android.youtube"), "يوتيوب")
                has(text, "واتساب", "whatsapp") -> openApp(listOf("com.whatsapp", "com.whatsapp.w4b"), "واتساب")
                has(text, "تيليجرام", "telegram") -> openApp(listOf("org.telegram.messenger"), "تيليجرام")
                has(text, "فيسبوك", "facebook") -> openApp(listOf("com.facebook.katana"), "فيسبوك")
                has(text, "انستا", "انستجرام", "إنستجرام", "instagram") -> openApp(listOf("com.instagram.android"), "إنستجرام")
                text.startsWith("افتح ") || text.startsWith("شغل ") || text.startsWith("روح ") || text.startsWith("خش ") || text.startsWith("ادخل على ") -> {
                    val appName = raw.substringAfter(' ').trim()
                    if (appName.isBlank()) "اكتب اسم التطبيق."
                    else openAppByName(appName)
                }
                text.startsWith("اتصل ") || text.startsWith("كلم ") -> {
                    val number = raw.substringAfter(' ').trim().replace(" ", "")
                    if (number.isBlank()) "اكتب رقم الهاتف بعد كلمة اتصل."
                    else launch(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")), "جهزت الرقم في شاشة الاتصال. راجعه واضغط اتصال بنفسك.")
                }
                text.startsWith("ابحث عن ") || text.startsWith("دور على ") -> {
                    val query = raw.substringAfter(' ').substringAfter(' ').trim()
                    launch(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(query))), "بدأت البحث عن: $query")
                }
                else -> "مش لاقي أمر مطابق لـ «$raw». افتح تبويب المحادثة للذكاء الاصطناعي أو اكتب «مساعدة»."
            }
        } catch (_: Exception) { "تعذر تنفيذ الأمر. تأكد إن التطبيق موجود وجرب تاني." }
    }

    private fun accessibilityAction(action: String, success: String): String {
        return if (com.dnyr.ai.automation.DnyrAccessibilityService.perform(action)) success
        else "فعّل خدمة DNYR AI من تبويب الجهاز > إعدادات الصلاحية، ثم جرّب الأمر مرة أخرى."
    }

    private fun isDeviceCommand(raw: String): Boolean {
        val value = normalizeArabic(raw)
        return value.startsWith("افتح ") || value.startsWith("شغل ") || value.startsWith("شغّل ") ||
            value.startsWith("روح ") || value.startsWith("اذهب ") || value.startsWith("ارجع") ||
            value.startsWith("رجوع") || value.startsWith("اقرأ الشاشة") || value.startsWith("اقرا الشاشة") ||
            value.startsWith("محتوى الشاشة") || value.startsWith("اعرض الشاشة") || value.startsWith("اديني الصلاحيات") ||
            value.startsWith("اديلك الصلاحيات") || value.startsWith("امنحك الصلاحيات") ||
            value.startsWith("خش على ") || value.startsWith("خش ") || value.startsWith("ادخل على ") ||
            value.startsWith("افتح أول ") || value.startsWith("افتح اول ") ||
            value.startsWith("افتحلي ") || value.startsWith("فتحلي ") ||
            value.startsWith("هديك الصلاحيات") || value.startsWith("هديلك الصلاحيات") ||
            value.startsWith("اديلك الصلاحيات") || value.startsWith("تقدر تتحكم") ||
            value.startsWith("تحكم في الهاتف") || value.startsWith("عايزك تتحكم") ||
            value.startsWith("اضغط على ") || value.startsWith("انقر على ") || value.startsWith("اختار ") ||
            value.startsWith("ابحث عن ") || value.startsWith("دور على ") || value.startsWith("اتصل ") ||
            value.startsWith("كلم ") || value.startsWith("اكتب ") || value.startsWith("اضغط عند ") || value.startsWith("اضغط في ") || value.startsWith("اسحب ") || value.startsWith("مرر من ") || value.startsWith("انزل") || value.startsWith("مرر لفوق") || value.startsWith("مرر لتحت") || value.startsWith("open ") || value.startsWith("launch ") ||
            value == "go home" || value == "go back" || value.startsWith("press ")
    }

private fun has(value: String, vararg terms: String): Boolean {
    val normalized = normalizeArabic(value)
    return terms.any { normalizeArabic(it) in normalized }
}
    private fun launch(intent: Intent, success: String): String {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try { startActivity(intent); success } catch (_: ActivityNotFoundException) { "مش لاقي تطبيق مناسب لتنفيذ الأمر." }
    }
    private fun openApp(packages: List<String>, label: String): String {
        packages.forEach { packageName ->
            packageManager.getLaunchIntentForPackage(packageName)?.let { return launch(it, "تم فتح $label.") }
        }
        return "$label مش متثبت على الجهاز."
    }
    private fun openAppByName(requestedName: String): String {
        val wanted = normalizeArabic(requestedName)
            .removePrefix("على ").removePrefix("في ").removePrefix("تطبيق ").removePrefix("برنامج ").trim()
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val matches = packageManager.queryIntentActivities(launcher, 0)
        val best = matches.firstOrNull { info ->
            val label = normalizeArabic(info.loadLabel(packageManager).toString())
            label == wanted || label.contains(wanted) || wanted.contains(label)
        }
        val packageName = best?.activityInfo?.packageName
        val launchIntent = packageName?.let { packageManager.getLaunchIntentForPackage(it) }
        val label = best?.loadLabel(packageManager)?.toString() ?: requestedName
        return if (launchIntent != null) launch(launchIntent, "فتحت تطبيق $label.")
        else "ملقتش تطبيق مثبت باسم «$requestedName». جرّب الاسم الظاهر تحت أيقونته."
    }

    private fun runTermuxCommand(command: String): String {
        if (command.isBlank()) return "اكتب أمرًا أولًا."
        return try {
            val callback = Intent("com.dnyr.ai.TERMUX_RESULT").setPackage(packageName)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val pending = PendingIntent.getBroadcast(this, (System.currentTimeMillis() % Int.MAX_VALUE).toInt(), callback, flags)
            val intent = Intent("com.termux.RUN_COMMAND").apply {
                setClassName("com.termux", "com.termux.app.RunCommandService")
                putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/usr/bin/bash")
                putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf("-lc", command))
                putExtra("com.termux.RUN_COMMAND_WORKDIR", "/data/data/com.termux/files/home")
                putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
                putExtra("com.termux.RUN_COMMAND_PENDING_INTENT", pending)
            }
            startService(intent)
            PostHog.capture("termux_command_submitted", properties = mapOf("success" to true))
            "تم إرسال الأمر إلى Termux. انتظر النتيجة بالأسفل."
        } catch (e: SecurityException) {
            PostHog.capture("termux_command_submitted", properties = mapOf("success" to false, "error_type" to e.javaClass.simpleName))
            "امنح DNYR AI صلاحية Run commands in Termux environment وفعّل allow-external-apps=true داخل Termux."
        } catch (e: Exception) {
            PostHog.capture("termux_command_submitted", properties = mapOf("success" to false, "error_type" to e.javaClass.simpleName))
            "تعذر تشغيل Termux: " + (e.localizedMessage ?: "تأكد من تثبيته")
        }
    }

    override fun onDestroy() {
        try { unregisterReceiver(terminalReceiver) } catch (_: Exception) {}
        super.onDestroy()
    }

    private fun openTermux() {
        val intent = packageManager.getLaunchIntentForPackage("com.termux")
        if (intent != null) startActivity(intent)
        else startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/termux/termux-app/releases")))
    }
}

private fun requiresAiDevicePlan(raw: String): Boolean {
    val q = normalizeArabic(raw)
    return listOf("عايزك", "محتاجك", "ممكن", "من فضلك", "وبعدها", "وبعدين",
        " ثم ", "وابعت", "وارسل", "واكتب", "واضغط", "وبعد كده", "وبعد ذلك").any { it in " $q " }
}

@Composable
private fun DnyrApp(
    apiKeySaved: Boolean,
    saveApiKey: (String) -> Unit,
    askAi: suspend (String, List<Pair<String, String>>) -> String,
    githubTokenSaved: Boolean,
    saveGithubToken: (String) -> Unit,
    loadGithubRepos: suspend () -> Result<List<GithubRepository>>,
    loadGithubContents: suspend (String, String, String) -> Result<List<GithubEntry>>,
    readGithubFile: suspend (String, String, String) -> Result<Pair<String, String>>,
    writeGithubFile: suspend (String, String, String, String, String?, String) -> Result<String>,
    openAccessibility: () -> Unit,
    accessibilityEnabled: () -> Boolean,
    runLocalCommand: (String) -> String,
    openTermux: () -> Unit,
    runTermuxCommand: (String) -> String,
    terminalOutput: () -> String,
    readFile: (Uri) -> String,
    writeFile: (Uri, String) -> Unit
) {
    var tab by remember { mutableStateOf("المحادثة") }
    var input by remember { mutableStateOf("") }
    var terminalCommand by remember { mutableStateOf("") }
    var terminalStatus by remember { mutableStateOf("") }
    var apiKey by remember { mutableStateOf("") }
    var githubToken by remember { mutableStateOf("") }
    var githubBusy by remember { mutableStateOf(false) }
    var githubError by remember { mutableStateOf("") }
    var repositories by remember { mutableStateOf(emptyList<GithubRepository>()) }
    var selectedRepository by remember { mutableStateOf<GithubRepository?>(null) }
    var remoteEntries by remember { mutableStateOf(emptyList<GithubEntry>()) }
    var remotePath by remember { mutableStateOf("") }
    var remoteSha by remember { mutableStateOf<String?>(null) }
    var remoteBusy by remember { mutableStateOf(false) }
    var remoteMessage by remember { mutableStateOf("") }
    var hasApiKey by remember { mutableStateOf(apiKeySaved) }
    var hasGithubToken by remember { mutableStateOf(githubTokenSaved) }
    var busy by remember { mutableStateOf(false) }
    var enabled by remember { mutableStateOf(accessibilityEnabled()) }
    var fileText by remember { mutableStateOf("") }
    var fileName by remember { mutableStateOf("لم يتم فتح ملف") }
    var status by remember { mutableStateOf("جاهز") }
    val messages = remember { mutableStateListOf(ChatMessage("أهلًا! أنا DNYR AI. أضف مفتاح Gemini من الإعدادات لتفعيل المحادثة الذكية، أو استخدم الأوامر المحلية.", false)) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) try {
            fileText = readFile(uri)
            fileName = uri.lastPathSegment ?: "ملف مفتوح"
            status = "تم فتح الملف"
            PostHog.capture("local_file_opened", properties = mapOf("success" to true))
            tab = "المشاريع"        } catch (e: Exception) {
            PostHog.capture("local_file_opened", properties = mapOf("success" to false, "error_type" to e.javaClass.simpleName))
            status = "فشل فتح الملف: ${e.message}"
        }    }
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) {
            input = spoken
            PostHog.capture("voice_input_captured")
        }
    }
    val saveFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) try {
            writeFile(uri, fileText); status = "تم حفظ الملف"
            PostHog.capture("local_file_saved", properties = mapOf("success" to true))
        } catch (e: Exception) {
            PostHog.capture("local_file_saved", properties = mapOf("success" to false, "error_type" to e.javaClass.simpleName))
            status = "فشل الحفظ: ${e.message}"
        }
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Color(0xFF63E6BE), secondary = Color(0xFF80CBC4),
            background = Color(0xFF090D12), surface = Color(0xFF121A22),
            onBackground = Color(0xFFEAF2F7), onSurface = Color(0xFFEAF2F7),
            surfaceVariant = Color(0xFF1A2630), outline = Color(0xFF344653)
        ),
        shapes = Shapes(
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(22.dp)
        )
    ) {
        Surface(Modifier.fillMaxSize(), color = Color(0xFF090D12)) {
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("DNYR", color = Color(0xFF63E6BE), fontSize = 28.sp, fontWeight = FontWeight.Black)
                        Text("AI DEVELOPER WORKSPACE", color = Color(0xFF91A4B4), fontSize = 10.sp, letterSpacing = 1.8.sp)
                    }
                    Text(status, color = Color(0xFF63E6BE), fontSize = 11.sp)
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                    listOf("المحادثة", "المشاريع", "المونتاج", "Terminal", "GitHub", "الجهاز", "الإعدادات").forEach { item ->
                        FilterChip(
                            selected = tab == item,
                            onClick = { tab = item },
                            label = { Text(item, fontSize = 11.sp, fontWeight = if (tab == item) FontWeight.SemiBold else FontWeight.Medium) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Color(0xFF164C40),
                                selectedLabelColor = Color(0xFF8FF5D8),
                                containerColor = Color(0xFF121A22),
                                labelColor = Color(0xFFB8C7D2)
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = tab == item,
                                borderColor = Color(0xFF2B3945),
                                selectedBorderColor = Color(0xFF63E6BE)
                            )
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                when (tab) {
                    "المحادثة" -> {
                        Text(if (hasApiKey) "Gemini متصل بالمفتاح المحفوظ" else "المحادثة الذكية تحتاج مفتاح Gemini", color = if (hasApiKey) Color(0xFF63E6BE) else Color(0xFFFFC078), fontSize = 12.sp)
                        Spacer(Modifier.height(8.dp))
                        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            items(messages) { m ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (m.fromUser) Arrangement.End else Arrangement.Start) {
                                    Surface(color = if (m.fromUser) Color(0xFF164C40) else Color(0xFF18232D), shape = RoundedCornerShape(16.dp), modifier = Modifier.widthIn(max = 330.dp)) {
                                        Text(m.text, Modifier.padding(13.dp), color = Color(0xFFEAF2F7), fontSize = 14.sp)
                                    }
                                }
                            }
                            if (busy) item { Text("DNYR بيجهز الرد…", color = Color(0xFF63E6BE)) }
                        }
                        Row(Modifier.fillMaxWidth().background(Color(0xFF18232D), RoundedCornerShape(16.dp)).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            BasicTextField(value = input, onValueChange = { input = it }, modifier = Modifier.weight(1f).padding(8.dp), textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 14.sp), decorationBox = { inner -> if (input.isEmpty()) Text("اكتب سؤالك أو الأمر...", color = Color.Gray); inner() })
                            IconButton(enabled = !busy, onClick = {
                                try {
                                    val voiceIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar")
                                        putExtra(RecognizerIntent.EXTRA_PROMPT, "اتكلم")
                                    }
                                    speech.launch(voiceIntent)
                                } catch (_: Exception) { messages.add(ChatMessage("التعرف على الصوت غير متاح على الجهاز.", false)) }
                            }) { Icon(Icons.Default.Mic, contentDescription = "إملاء صوتي", tint = Color(0xFF63E6BE)) }
                            IconButton(enabled = !busy, onClick = {
                                val q = input.trim()
                                if (q.isNotEmpty()) {
                                    input = ""; messages.add(ChatMessage(q, true))
                                    val route = when {
                                        isDeviceActionRequest(q) && !requiresAiDevicePlan(q) -> "local_command"
                                        hasApiKey -> "assistant"
                                        else -> "local_fallback"
                                    }
                                    PostHog.capture("chat_message_sent", properties = mapOf("route" to route, "has_api_key" to hasApiKey))
                                    if (isDeviceActionRequest(q) && !requiresAiDevicePlan(q)) {
                                        val result = runLocalCommand(q)
                                        messages.add(ChatMessage(result, false))
                                    } else if (hasApiKey) {
                                        busy = true
                                        scope.launch {
                                            val history = messages.dropLast(1).takeLast(12).map { (if (it.fromUser) "user" else "model") to it.text }
                                            val answer = askAi(q, history)
                                            messages.add(ChatMessage(answer, false)); busy = false
                                        }
                                    } else messages.add(ChatMessage(runLocalCommand(q), false))
                                }
                            }) { Icon(Icons.Default.Send, contentDescription = "إرسال", tint = Color(0xFF63E6BE)) }
                        }
                    }
                    "المشاريع" -> {
                        Text("مساحة الملفات", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("افتح ملفًا من ذاكرة الهاتف وعدّله ثم احفظه في المكان الذي تختاره.", color = Color(0xFF91A4B4), fontSize = 12.sp)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { openFile.launch(arrayOf("text/*", "application/json", "application/xml")) }) { Text("فتح ملف") }
                            OutlinedButton(onClick = { saveFile.launch(fileName.substringAfterLast('/').takeIf { it.contains('.') } ?: "DNYR-note.txt") }) { Text("حفظ نسخة") }
                        }
                        Text(fileName, color = Color(0xFF63E6BE), fontSize = 12.sp)
                        Spacer(Modifier.height(8.dp))
                        BasicTextField(value = fileText, onValueChange = { fileText = it }, modifier = Modifier.fillMaxSize().weight(1f).background(Color(0xFF121A22), RoundedCornerShape(12.dp)).padding(12.dp), textStyle = androidx.compose.ui.text.TextStyle(color = Color(0xFFEAF2F7), fontSize = 13.sp))
                    }
                    "المونتاج" -> {
                        Text("DNYR Video Studio", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("قص وتصدير الفيديو محليًا على الهاتف بدون رفع ملفاتك إلى الإنترنت.", color = Color(0xFF91A4B4), fontSize = 12.sp)
                        Spacer(Modifier.height(12.dp))
                        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF121A22))) {
                            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                                Text("Video Cutter", color = Color(0xFF63E6BE), fontWeight = FontWeight.Bold)
                                Text("اختيار فيديو، تحديد وقت البداية والنهاية بالثواني، ثم تصدير MP4 مع الحفاظ على ترميز الصوت والصورة الأصلي.", color = Color(0xFFEAF2F7), fontSize = 13.sp)
                                Spacer(Modifier.height(10.dp))
                                Button(onClick = { context.startActivity(Intent(context, VideoEditorActivity::class.java)) }, modifier = Modifier.fillMaxWidth()) { Text("فتح محرر الفيديو") }
                            }
                        }
                        Text("الإصدار الحالي يدعم القص والتصدير الأساسي فقط. لا يدعم بعد إضافة موسيقى منفصلة أو ترجمة تلقائية أو مؤثرات وانتقالات أو Timeline متعدد الطبقات.", color = Color(0xFFFFC078), fontSize = 12.sp)
                    }
                    "GitHub" -> {
                        Text("GitHub Code Workspace", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("تصفح الملفات وعدّلها وارفع Commit مباشرة إلى الفرع المحدد.", color = Color(0xFF91A4B4), fontSize = 12.sp)
                        if (selectedRepository == null) {
                            Button(enabled = hasGithubToken && !githubBusy, onClick = {
                                githubBusy = true
                                scope.launch {
                                    loadGithubRepos().fold(onSuccess = { repositories = it }, onFailure = { githubError = it.message ?: "تعذر تحميل المستودعات" })
                                    githubBusy = false
                                }
                            }) { Text(if (githubBusy) "جارٍ التحميل..." else "تحميل مستودعاتي") }
                            if (!hasGithubToken) Text("أضف GitHub Token من الإعدادات.", color = Color(0xFFFFC078))
                            if (githubError.isNotBlank()) Text(githubError, color = Color(0xFFFF8A80))
                            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(repositories) { repo ->
                                    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF121A22)), onClick = {
                                        selectedRepository = repo
                                        remotePath = ""
                                        remoteBusy = true
                                        scope.launch {
                                            loadGithubContents(repo.fullName, "", repo.branch).fold(onSuccess = { remoteEntries = it }, onFailure = { remoteMessage = it.message ?: "تعذر فتح المستودع" })
                                            remoteBusy = false
                                        }
                                    }) { Column(Modifier.fillMaxWidth().padding(12.dp)) { Text(repo.fullName, color = Color(0xFF63E6BE), fontWeight = FontWeight.Bold); Text(repo.description.ifBlank { "بدون وصف" }, color = Color.LightGray, fontSize = 12.sp); Text("Branch: ${repo.branch}", color = Color.Gray, fontSize = 10.sp) } }
                                }
                            }
                        } else {
                            val repo = selectedRepository!!
                            Row(verticalAlignment = Alignment.CenterVertically) { TextButton(onClick = { selectedRepository = null; remoteSha = null }) { Text("← المستودعات") }; Text(repo.fullName, color = Color(0xFF63E6BE), fontSize = 11.sp) }
                            Text("Branch: ${repo.branch}", color = Color.Gray, fontSize = 11.sp)
                            OutlinedTextField(value = remotePath, onValueChange = { remotePath = it }, modifier = Modifier.fillMaxWidth(), label = { Text("مسار الملف أو المجلد") }, singleLine = true)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Button(enabled = !remoteBusy, onClick = { remoteBusy = true; scope.launch { loadGithubContents(repo.fullName, remotePath, repo.branch).fold(onSuccess = { remoteEntries = it; remoteSha = null; remoteMessage = "تم تحميل المسار" }, onFailure = { remoteMessage = it.message ?: "تعذر التحميل" }); remoteBusy = false } }) { Text("فتح المسار") }
                                OutlinedButton(onClick = { remotePath = remotePath.substringBeforeLast("/", ""); remoteSha = null }) { Text("السابق") }
                                OutlinedButton(onClick = { remotePath = "new-file.txt"; remoteSha = null; fileText = ""; fileName = "ملف جديد"; remoteMessage = "اكتب مسار الملف ومحتواه ثم Commit." }) { Text("ملف جديد") }
                            }
                            if (remoteBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
                            if (remoteMessage.isNotBlank()) Text(remoteMessage, color = Color(0xFF91A4B4), fontSize = 11.sp)
                            LazyColumn(Modifier.weight(0.7f).fillMaxWidth()) { items(remoteEntries) { entry ->
                                TextButton(onClick = {
                                    if (entry.type == "dir") { remotePath = entry.path; remoteBusy = true; scope.launch { loadGithubContents(repo.fullName, entry.path, repo.branch).fold(onSuccess = { remoteEntries = it; remoteSha = null }, onFailure = { remoteMessage = it.message ?: "تعذر فتح المجلد" }); remoteBusy = false } }
                                    else { remoteBusy = true; scope.launch { readGithubFile(repo.fullName, entry.path, repo.branch).fold(onSuccess = { pair -> fileText = pair.first; remoteSha = pair.second; remotePath = entry.path; fileName = entry.path; remoteMessage = "تم فتح الملف. عدّل ثم ارفع Commit." }, onFailure = { remoteMessage = it.message ?: "تعذر قراءة الملف" }); remoteBusy = false } }
                                }, modifier = Modifier.fillMaxWidth()) { Text((if (entry.type == "dir") "📁 " else "📄 ") + entry.name, color = Color.White) }
                            } }
                            Text("المحرر: $fileName", color = Color(0xFF63E6BE), fontSize = 11.sp)
                            BasicTextField(value = fileText, onValueChange = { fileText = it }, modifier = Modifier.fillMaxWidth().weight(1f).background(Color(0xFF121A22), RoundedCornerShape(10.dp)).padding(10.dp), textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 12.sp))
                            Button(enabled = !remoteBusy && remotePath.isNotBlank(), onClick = { remoteBusy = true; scope.launch { writeGithubFile(repo.fullName, remotePath, repo.branch, fileText, remoteSha, "Update $remotePath via DNYR AI").fold(onSuccess = { remoteSha = it; remoteMessage = "تم إنشاء Commit بنجاح." }, onFailure = { remoteMessage = it.message ?: "فشل الرفع" }); remoteBusy = false } }, modifier = Modifier.fillMaxWidth()) { Text(if (remoteSha == null) "إنشاء ملف / Commit جديد" else "Commit التعديلات إلى GitHub") }
                            Text("لو المسار جديد سيُنشأ الملف؛ ولو موجود سيُحدّث باستخدام SHA الحالي. تأكد من المسار قبل الرفع.", color = Color.Gray, fontSize = 10.sp)
                        }
                    }
                    "Terminal" -> {
                        Text("Termux Command Bridge", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("تشغيل أوامر حقيقية داخل Termux وإظهار المخرجات هنا. كل أمر لا يعمل إلا بعد ضغطك على تشغيل.", color = Color(0xFF91A4B4), fontSize = 12.sp)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(value = terminalCommand, onValueChange = { terminalCommand = it }, modifier = Modifier.fillMaxWidth(), label = { Text("اكتب أمر Shell") }, minLines = 2)
                        Button(onClick = { terminalStatus = runTermuxCommand(terminalCommand) }, modifier = Modifier.fillMaxWidth()) { Text("تشغيل الأمر في Termux") }
                        OutlinedButton(onClick = openTermux, modifier = Modifier.fillMaxWidth()) { Text("فتح Termux") }
                        if (terminalStatus.isNotBlank()) Text(terminalStatus, color = Color(0xFFFFC078), fontSize = 11.sp)
                        Text("المخرجات", color = Color(0xFF63E6BE), fontWeight = FontWeight.Bold)
                        Surface(Modifier.fillMaxWidth().weight(1f), color = Color(0xFF05080B), shape = RoundedCornerShape(10.dp)) {
                            Text(terminalOutput(), Modifier.fillMaxSize().padding(10.dp).verticalScroll(rememberScrollState()), color = Color(0xFFB7E4C7), fontSize = 11.sp)
                        }
                        Text("المتطلبات: تثبيت Termux، منح DNYR AI صلاحية Run commands in Termux environment، وتفعيل allow-external-apps=true في ~/.termux/termux.properties. لا تشغّل أوامر لا تفهمها.", color = Color.Gray, fontSize = 10.sp)
                    }
                    "الجهاز" -> {
                        Text("تكامل الجهاز", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF121A22))) {
                            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                                Text(if (enabled) "خدمة إمكانية الوصول مفعّلة" else "خدمة إمكانية الوصول غير مفعّلة", color = Color(0xFFEAF2F7))
                                Text("تتيح الخدمة قراءة النصوص الظاهرة، الضغط على العناصر، النقر بالإحداثيات، إدخال النص في الحقول النشطة، السحب والتمرير والتنقل العام. قراءة الشاشة تتم محليًا ولا تُرسل إلى Gemini تلقائيًا. بعض التطبيقات والشاشات المحمية تمنع التحكم.", color = Color(0xFF91A4B4), fontSize = 12.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = openAccessibility) { Text("إعدادات الصلاحية") }
                                    OutlinedButton(onClick = { enabled = accessibilityEnabled() }) { Text("تحديث") }
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = { status = runLocalCommand("مساعدة"); tab = "المحادثة"; messages.add(ChatMessage("مساعدة", true)); messages.add(ChatMessage(status, false)) }) { Text("عرض الأوامر المحلية") }
                    }
                    "الإعدادات" -> {
                        Text("إعدادات الذكاء الاصطناعي", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("أدخل مفتاح Gemini API. يُحفظ مشفرًا باستخدام Android Keystore على هذا الجهاز.", color = Color(0xFF91A4B4), fontSize = 12.sp)
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(value = apiKey, onValueChange = { apiKey = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Gemini API key") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                        Button(onClick = {
                            if (apiKey.trim().isNotEmpty()) {
                                saveApiKey(apiKey.trim())
                                PostHog.capture("gemini_api_key_saved", properties = mapOf("is_replacement" to hasApiKey))
                                apiKey = ""; hasApiKey = true; status = "تم حفظ المفتاح مشفرًا"
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text("حفظ المفتاح") }
                        Text(if (hasApiKey) "يوجد مفتاح محفوظ." else "لا يوجد مفتاح محفوظ.", color = if (hasApiKey) Color(0xFF63E6BE) else Color(0xFFFFC078), fontSize = 12.sp)
                        Text("لا تضع المفتاح داخل GitHub أو تشاركه مع أي شخص. استخدام Gemini يتطلب اتصال إنترنت وقد يخضع لحدود Google.", color = Color(0xFF91A4B4), fontSize = 12.sp)
                        Spacer(Modifier.height(18.dp))
                        Text("GitHub Personal Access Token", color = Color.White, fontWeight = FontWeight.Bold)
                        OutlinedTextField(value = githubToken, onValueChange = { githubToken = it }, modifier = Modifier.fillMaxWidth(), label = { Text("GitHub token") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                        Button(onClick = {
                            if (githubToken.isNotBlank()) {
                                saveGithubToken(githubToken.trim())
                                PostHog.capture("github_token_saved", properties = mapOf("is_replacement" to hasGithubToken))
                                githubToken = ""; hasGithubToken = true; status = "تم حفظ GitHub Token مشفرًا"
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text("حفظ GitHub Token") }
                        Text(if (hasGithubToken) "يوجد GitHub Token محفوظ." else "لا يوجد GitHub Token محفوظ.", color = if (hasGithubToken) Color(0xFF63E6BE) else Color(0xFFFFC078), fontSize = 12.sp)
                        Text("للتصفح فقط: Metadata وContents Read-only. للرفع: Contents Read and write للمستودعات المطلوبة فقط. لا تمنح صلاحيات إدارة أو حذف.", color = Color(0xFF91A4B4), fontSize = 11.sp)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("DNYR AI • تحكم واضح وبموافقة المستخدم", color = Color(0xFF526574), fontSize = 10.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
            }
        }
    }
}

private fun isAccessibilityServiceEnabled(context: Context, service: ComponentName): Boolean {
    val enabledServices = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
    val expected = service.flattenToString()
    return TextUtils.SimpleStringSplitter(':').run { setString(enabledServices); any { it.equals(expected, ignoreCase = true) } }
}


/** Only explicit, deterministic device-action phrasing is executed locally.
 * General questions remain in Gemini; no AI-generated text is ever run as a command.
 */
private fun isDeviceActionRequest(raw: String): Boolean {
    val q = normalizeArabic(raw)
    val actionPrefixes = listOf(
        "افتح", "فتح", "شغل", "روح", "اذهب", "خش", "ادخل", "ارجع", "رجوع",
        "اضغط", "انقر", "اختار", "اكتب", "اقرا الشاشه", "اقرا لي الشاشه", "اعرض الشاشه",
        "محتوي الشاشه", "اتصل", "كلم", "ابحث عن", "دور علي", "اسحب", "مرر",
        "افتح الاشعارات", "افتح التطبيقات الاخيره", "go back", "go home", "open ", "launch "
    )
    val explicitActions = listOf(
        "الرئيسيه", "الشاشه الرئيسيه", "الاشعارات", "الاعدادات السريعه",
        "التطبيقات الاخيره", "التطبيقات المفتوحه", "اقرا الشاشه", "محتوي الشاشه",
        "اول محادثه", "اول شات", "الحالات", "التحديثات", "مساعده", "help"
    )
    return actionPrefixes.any { q.startsWith(it) } ||
        (explicitActions.any { it in q } && (q.contains("واتساب") || q.contains("whatsapp") || q == "مساعده" || q == "help"))
}
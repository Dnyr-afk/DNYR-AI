package com.dnyr.ai

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.text.TextUtils
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    DnyrHome(
                        accessibilityEnabled = { isAccessibilityServiceEnabled(this, ComponentName(this, com.dnyr.ai.automation.DnyrAccessibilityService::class.java)) },
                        openAccessibilitySettings = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                    )
                }
            }
        }
    }
}

@Composable
private fun DnyrHome(
    accessibilityEnabled: () -> Boolean,
    openAccessibilitySettings: () -> Unit
) {
    var enabled by remember { mutableStateOf(accessibilityEnabled()) }
    var command by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("جاهز لاستقبال الأوامر") }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("DNYR AI", style = MaterialTheme.typography.headlineLarge)
        Text("مساعدك الذكي للتحكم في الهاتف", style = MaterialTheme.typography.titleMedium)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("حالة التحكم", style = MaterialTheme.typography.titleMedium)
                Text(if (enabled) "خدمة إمكانية الوصول مفعّلة" else "خدمة إمكانية الوصول غير مفعّلة")
                Button(onClick = openAccessibilitySettings, modifier = Modifier.fillMaxWidth()) {
                    Text("إعداد صلاحية التحكم")
                }
                Button(onClick = { enabled = accessibilityEnabled() }, modifier = Modifier.fillMaxWidth()) {
                    Text("تحديث الحالة")
                }
            }
        }
        OutlinedTextField(
            value = command,
            onValueChange = { command = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("اكتب ما تريد من DNYR AI") },
            placeholder = { Text("مثال: افتح الإعدادات") },
            minLines = 2
        )
        Button(
            onClick = { status = if (command.isBlank()) "اكتب أمرًا أولًا" else "تم استلام الأمر. محرك تنفيذ المهام قيد البناء." },
            modifier = Modifier.fillMaxWidth()
        ) { Text("تنفيذ") }
        Text(status, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(8.dp))
        Text("التحكم لا يعمل إلا بعد تفعيلك للخدمة يدويًا من إعدادات Android.", style = MaterialTheme.typography.bodySmall)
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

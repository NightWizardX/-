package com.nwx.expensetracker.ui

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.nwx.expensetracker.AppScope
import com.nwx.expensetracker.data.SecureDatabase
import com.nwx.expensetracker.security.AppLock
import com.nwx.expensetracker.security.LocalDeviceAuth
import com.nwx.expensetracker.security.deviceIsSecure
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** How long the app may be away before it asks for the PIN again. */
private val TIMEOUTS = listOf(
    0L to "ทันที (กลับจากหน้าเลือกไฟล์ก็ต้องใส่ PIN ใหม่)",
    AppLock.DEFAULT_TIMEOUT_MS to "1 นาที",
    5 * 60_000L to "5 นาที",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecurityScreen(lock: AppLock, onBack: () -> Unit, onSetPin: () -> Unit) {
    val context = LocalContext.current
    val auth = LocalDeviceAuth.current
    val reauth = rememberReauth(lock)
    // The lock settings are read from storage; reading [version] reads them again after each change.
    val version by lock.changes.collectAsState()
    val enabled = remember(version) { lock.enabled }
    val biometricOn = remember(version) { lock.biometricEnabled }
    val timeout = remember(version) { lock.timeoutMs }
    val blockScreenshots = remember(version) { lock.blockScreenshots }
    val canBiometric = remember { auth?.biometricAvailable() == true }
    val secureDevice = remember { deviceIsSecure(context) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("ล็อกแอปและความปลอดภัย") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "กลับ") }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SettingsCard(
                "ล็อกแอป",
                if (enabled) {
                    "เปิดอยู่ ต้องใส่ PIN ก่อนเห็นข้อมูลทุกครั้งที่เปิดแอป"
                } else {
                    "ตั้ง PIN 6 หลัก กันคนที่หยิบมือถือของคุณไปเปิดดูรายจ่ายและเงินเก็บ"
                },
            ) {
                if (!enabled) {
                    Button(onClick = onSetPin, modifier = Modifier.fillMaxWidth()) { Text("ตั้ง PIN และเปิดล็อก") }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { reauth("ใส่ PIN ปัจจุบันก่อนเปลี่ยน", onSetPin) },
                            modifier = Modifier.weight(1f),
                        ) { Text("เปลี่ยน PIN") }
                        OutlinedButton(
                            onClick = {
                                reauth("ใส่ PIN ก่อนปิดล็อก") { AppScope.launch(Dispatchers.Default) { lock.disable() } }
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text("ปิดล็อก") }
                    }
                    if (canBiometric) {
                        Spacer(Modifier.height(8.dp))
                        SwitchRow(
                            title = "ปลดล็อกด้วยลายนิ้วมือหรือใบหน้า",
                            subtitle = "ใช้ได้ทุกนิ้วและทุกใบหน้าที่ลงทะเบียนไว้ในเครื่องนี้",
                            checked = biometricOn,
                        ) { on ->
                            if (on) {
                                // The PIN first: from now on every finger and face set up on this phone opens
                                // the app, which only the one who knows the PIN may decide.
                                reauth("ใส่ PIN ก่อนเปิดใช้ลายนิ้วมือหรือใบหน้า") {
                                    // Turned on only once it has worked.
                                    auth?.askBiometric("ยืนยันลายนิ้วมือหรือใบหน้า", negative = "ยกเลิก") { ok ->
                                        if (ok) lock.biometricEnabled = true
                                    }
                                }
                            } else {
                                lock.biometricEnabled = false
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("ล็อกอีกครั้งเมื่อออกจากแอปไปนานกว่า", style = MaterialTheme.typography.labelLarge)
                    Column(Modifier.selectableGroup()) {
                        TIMEOUTS.forEach { (ms, label) -> RadioRow(label, selected = timeout == ms) { lock.timeoutMs = ms } }
                    }
                    Spacer(Modifier.height(8.dp))
                    Hint(
                        if (secureDevice) {
                            "ลืม PIN: กด \"ลืม PIN?\" ที่หน้าล็อก ยืนยันด้วยรหัสล็อกหน้าจอของเครื่อง แล้วตั้ง PIN ใหม่"
                        } else {
                            "เครื่องนี้ไม่ได้ตั้งรหัสล็อกหน้าจอ ถ้าลืม PIN ต้องลบข้อมูลทั้งหมดแล้วกู้จากไฟล์สำรอง " +
                                "จึงควรสร้างไฟล์สำรองไว้ (หน้าตั้งค่า)"
                        }
                    )
                    if (Build.VERSION.SDK_INT < 33) {
                        Hint("ใน Android 12 ลงไป ขณะเปิดล็อก แอปจะห้ามจับภาพหน้าจอด้วย เพื่อไม่ให้หน้าแอปล่าสุด (Recent apps) เห็นยอดเงิน")
                    }
                }
            }

            SettingsCard("ห้ามจับภาพหน้าจอ", "กันการจับภาพและอัดหน้าจอของแอปนี้ รวมถึงแอปอื่นที่อัดหน้าจออยู่เบื้องหลัง") {
                SwitchRow(title = "ห้ามจับภาพหน้าจอ", subtitle = null, checked = blockScreenshots) { lock.blockScreenshots = it }
            }

            SettingsCard("ข้อมูลของคุณอยู่ที่ไหน", "ทุกอย่างอยู่ในเครื่องนี้เท่านั้น") {
                Hint("• เข้ารหัสด้วย AES-256 (SQLCipher) กุญแจอยู่ใน Android Keystore ของเครื่อง คัดลอกไฟล์ไปเปิดที่อื่นไม่ได้")
                Hint("• แอปไม่มีสิทธิ์ใช้อินเทอร์เน็ต จึงส่งข้อมูลออกไปเองไม่ได้ ยกเว้นไฟล์ที่คุณส่งออกเอง")
                Hint("• ไม่ถูกสำรองอัตโนมัติขึ้นคลาวด์และไม่ย้ายตามไปเครื่องใหม่ ใช้ไฟล์สำรองแบบเข้ารหัสในหน้าตั้งค่าแทน")
                if (Build.VERSION.SDK_INT >= 33) Hint("• หน้าแอปล่าสุด (Recent apps) ไม่แสดงภาพหน้าจอของแอปนี้")
                if (!SecureDatabase.encrypted) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "ยังเข้ารหัสข้อมูลเดิมไม่สำเร็จ แอปจะลองอีกครั้งตอนเปิดครั้งถัดไป " +
                            "(ปัดแอปออกจากหน้าแอปล่าสุดแล้วเปิดใหม่)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 4.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title)
            if (subtitle != null) Hint(subtitle)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun RadioRow(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .padding(vertical = 2.dp),
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

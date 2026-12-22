package com.nwx.expensetracker.ui

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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

    val scroll = rememberScrollState()
    AppScreen(title = "ล็อกแอปและความปลอดภัย", onBack = onBack, scrolled = { scroll.canScrollBackward }) { bars ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(contentPadding(bars)),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            if (!enabled) {
                RowGroup("ล็อกแอปปิดอยู่") {
                    action(
                        title = "ตั้ง PIN และเปิดล็อก",
                        summary = "PIN 6 หลัก กันคนที่หยิบมือถือของคุณไปเปิดดูรายจ่ายและเงินเก็บ",
                        emoji = "🔒",
                        onClick = onSetPin,
                    )
                }
            } else {
                RowGroup(
                    "ล็อกแอปเปิดอยู่",
                    note = if (secureDevice) {
                        "ลืม PIN: กด \"ลืม PIN?\" ที่หน้าล็อก ยืนยันด้วยรหัสล็อกหน้าจอของเครื่อง แล้วตั้ง PIN ใหม่"
                    } else {
                        "เครื่องนี้ไม่ได้ตั้งรหัสล็อกหน้าจอ ถ้าลืม PIN ต้องลบข้อมูลทั้งหมดแล้วกู้จากไฟล์สำรอง " +
                            "จึงควรสร้างไฟล์สำรองไว้ (หน้าตั้งค่า)"
                    },
                ) {
                    if (canBiometric) {
                        switch(
                            title = "ปลดล็อกด้วยลายนิ้วมือหรือใบหน้า",
                            summary = "ใช้ได้ทุกนิ้วและทุกใบหน้าที่ลงทะเบียนไว้ในเครื่องนี้",
                            emoji = "👆",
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
                    action("เปลี่ยน PIN", null, "🔑") { reauth("ใส่ PIN ปัจจุบันก่อนเปลี่ยน", onSetPin) }
                    action("ปิดล็อก", "เปิดแอปได้โดยไม่ต้องใส่ PIN", "🔓") {
                        reauth("ใส่ PIN ก่อนปิดล็อก") { AppScope.launch(Dispatchers.Default) { lock.disable() } }
                    }
                }

                RowGroup("ล็อกอีกครั้งเมื่อออกจากแอปไปนานกว่า") {
                    TIMEOUTS.forEach { (ms, label) -> choice(label, selected = timeout == ms) { lock.timeoutMs = ms } }
                }
            }

            RowGroup(
                "หน้าจอ",
                // Android 13 and later can hide the app in Recents without this.
                note = "ใน Android 12 ลงไป ขณะเปิดล็อก แอปจะห้ามจับภาพหน้าจอด้วย เพื่อไม่ให้หน้าแอปล่าสุด (Recent apps) เห็นยอดเงิน"
                    .takeIf { enabled && Build.VERSION.SDK_INT < 33 },
            ) {
                switch(
                    title = "ห้ามจับภาพหน้าจอ",
                    summary = "กันการจับภาพและอัดหน้าจอของแอปนี้ รวมถึงแอปอื่นที่อัดหน้าจออยู่เบื้องหลัง",
                    emoji = "📵",
                    checked = blockScreenshots,
                ) { lock.blockScreenshots = it }
            }

            SectionCard("ข้อมูลของคุณอยู่ในเครื่องนี้เท่านั้น") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Hint("• เข้ารหัสด้วย AES-256 (SQLCipher) กุญแจอยู่ใน Android Keystore ของเครื่อง คัดลอกไฟล์ไปเปิดที่อื่นไม่ได้")
                    Hint("• แอปไม่มีสิทธิ์ใช้อินเทอร์เน็ต จึงส่งข้อมูลออกไปเองไม่ได้ ยกเว้นไฟล์ที่คุณส่งออกเอง")
                    Hint("• ไม่ถูกสำรองอัตโนมัติขึ้นคลาวด์และไม่ย้ายตามไปเครื่องใหม่ ใช้ไฟล์สำรองแบบเข้ารหัสในหน้าตั้งค่าแทน")
                    if (Build.VERSION.SDK_INT >= 33) Hint("• หน้าแอปล่าสุด (Recent apps) ไม่แสดงภาพหน้าจอของแอปนี้")
                    if (!SecureDatabase.encrypted) {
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
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

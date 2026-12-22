package com.nwx.expensetracker.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nwx.expensetracker.data.SecureDatabase
import kotlinx.coroutines.delay

/** While the database opens. */
@Composable
fun OpeningScreen() {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Loading(message = "กำลังเปิดข้อมูล…") }
}

/** In the place of what is still being read. Usually that is a blink, so the spinner only shows if it takes a while. */
@Composable
internal fun Loading(modifier: Modifier = Modifier, message: String? = null) {
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(400)
        slow = true
    }
    Column(
        modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (slow) {
            CircularProgressIndicator()
            if (message != null) {
                Spacer(Modifier.height(16.dp))
                Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * The data is there but can't be opened. Nothing has been deleted: the user tries again, or chooses
 * to start over (and restore a backup).
 */
@Composable
internal fun DataProblemScreen(problem: SecureDatabase.Problem?, onRetry: () -> Unit, onDeleteEverything: () -> Unit) {
    var confirmDelete by remember { mutableStateOf(false) }
    val (title, cause) = when (problem) {
        SecureDatabase.Problem.KEY_UNAVAILABLE ->
            "เปิดข้อมูลไม่ได้" to
                "กุญแจเข้ารหัสใน Android Keystore ของเครื่องใช้งานไม่ได้ เช่น หลังล้างข้อมูลความปลอดภัยของเครื่อง"
        SecureDatabase.Problem.KEY_MISSING ->
            "ไม่พบกุญแจเข้ารหัส" to "มีไฟล์ข้อมูลที่เข้ารหัสอยู่ แต่ไม่พบกุญแจที่ใช้เปิด"
        SecureDatabase.Problem.CANNOT_OPEN ->
            "เปิดไฟล์ข้อมูลไม่ได้" to "ไฟล์ข้อมูลอาจเสียหาย หรือกุญแจที่มีเปิดไฟล์นี้ไม่ได้"
        SecureDatabase.Problem.APP_DAMAGED ->
            "แอปติดตั้งไม่สมบูรณ์" to "ส่วนของแอปที่ใช้เปิดข้อมูลโหลดไม่ขึ้น ข้อมูลของคุณไม่ได้เสียหาย"
        null ->
            "เปิดข้อมูลไม่สำเร็จ" to "เกิดข้อผิดพลาดที่ไม่คาดคิด ลองอีกครั้ง หรือรีสตาร์ทเครื่องแล้วเปิดแอปใหม่"
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(40.dp))
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text(cause, style = MaterialTheme.typography.bodyLarge)
            // A broken installation is mended by installing again; deleting the data would only lose it.
            val canStartOver = problem != SecureDatabase.Problem.APP_DAMAGED
            Text(
                if (canStartOver) {
                    "แอปยังไม่ได้ลบหรือแก้อะไร ลองอีกครั้งก่อน ถ้ายังเปิดไม่ได้ ทางเดียวที่จะใช้แอปต่อได้คือลบข้อมูลทั้งหมดแล้วเริ่มใหม่ " +
                        "จากนั้นกู้ข้อมูลจากไฟล์สำรองแบบเข้ารหัส ถ้าเคยสร้างไว้ (ตั้งค่า > กู้จากไฟล์สำรอง)"
                } else {
                    "ติดตั้งไฟล์ APK ของแอปนี้ทับอีกครั้ง โดยไม่ต้องถอนแอปเดิม ถ้าถอนแอป ข้อมูลจะถูกลบไปด้วย"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) { Text("ลองอีกครั้ง") }
            if (canStartOver) {
                OutlinedButton(
                    onClick = { confirmDelete = true },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("ลบข้อมูลทั้งหมดแล้วเริ่มใหม่") }
            }
        }
    }

    if (confirmDelete) {
        DeleteEverythingDialog(
            onConfirm = {
                confirmDelete = false
                onDeleteEverything()
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

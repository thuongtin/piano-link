package com.alittlewin.pianolink.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alittlewin.pianolink.app.PianoViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(vm: PianoViewModel, onBack: () -> Unit) {
    val pieces by vm.pieces.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
    }
    val notice = remember {
        runCatching { context.assets.open("web/verovio/NOTICE.txt").use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
    }
    var showNotice by remember { mutableStateOf(false) }
    val sources = remember(pieces) {
        pieces.groupBy { it.provider to it.license }.map { (k, v) -> Triple(k.first, k.second, v) }.sortedByDescending { it.third.size }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Nguồn nhạc và bản quyền") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Quay lại") } },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).navigationBarsPadding(),
        ) {
            Text("Piano Link $version", style = MaterialTheme.typography.titleMedium)
            Text("Ứng dụng cá nhân phát nhạc trên Roland FP-30 qua Bluetooth MIDI đã ghép đôi sẵn.",
                style = MaterialTheme.typography.bodyMedium)

            Heading("Kho nhạc")
            sources.forEach { (provider, license, list) ->
                Card {
                    Text(provider, style = MaterialTheme.typography.titleSmall)
                    Text("${list.size} bản · $license", style = MaterialTheme.typography.bodyMedium)
                    val composers = list.groupingBy { it.composer }.eachCount().entries.sortedByDescending { it.value }
                    Text(composers.joinToString { "${it.key} (${it.value})" }, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(licenseNote(license), style = MaterialTheme.typography.bodySmall)
                    list.firstNotNullOfOrNull { it.licenseUrl }?.let { url ->
                        TextButton(onClick = { runCatching { uri.openUri(url) } }) { Text("Xem giấy phép") }
                    }
                }
            }
            Text("Mỗi bản đều ghi tác giả bản số hóa, nguồn và giấy phép riêng trong mục Thông tin của màn phát.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            Heading("Hiển thị bản nhạc")
            Card {
                Text("Verovio 6.4.1", style = MaterialTheme.typography.titleSmall)
                Text("Thư viện khắc bản nhạc của RISM Digital Center, chạy cục bộ trong WebView. Giấy phép LGPL-3.0-only; " +
                    "app dùng bản build npm nguyên vẹn, không sửa đổi.", style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { runCatching { uri.openUri("https://github.com/rism-digital/verovio") } }) { Text("Mã nguồn Verovio") }
                if (notice != null) {
                    TextButton(onClick = { showNotice = !showNotice }) { Text(if (showNotice) "Ẩn NOTICE" else "Xem NOTICE") }
                    if (showNotice) Text(notice, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                }
            }

            Heading("Chính sách an toàn khi phát")
            Card {
                listOf(
                    "Chỉ gửi Note On, Note Off và pedal (CC 64, 66, 67) tới FP-30 đã ghép đôi.",
                    "Nội dung bài nhạc không bao giờ đổi được cài đặt đàn: Program Change, Bank Select, CC âm lượng, reverb và SysEx trong file đều bị bỏ.",
                    "Ngoại lệ duy nhất: khi bạn kéo thanh \"Âm lượng đàn\", app gửi lệnh Roland Master Volume (DT1 01 00 02 13, giá trị 0-100), kèm lệnh báo \"app đã kết nối\" (DT1 01 00 03 06) như Roland Piano App trước lần ghi đầu tiên. Khi kết nối, app chỉ đọc âm lượng hiện tại (RQ1), không ghi.",
                    "Tốc độ và lực nhấn chỉ thay đổi trong app; khi dừng, app nhả mọi nốt và pedal đang giữ.",
                    "Bài vẫn phát khi bạn rời app hoặc tắt màn hình; điều khiển ở thông báo và màn hình khóa. Mất Bluetooth thì bài dừng; vuốt app khỏi danh sách gần đây thì app dừng bài và nhả mọi nốt.",
                    "Không ghép đôi, hủy ghép đôi hay bật tắt Bluetooth; dùng lại kết nối có sẵn. Roland Piano App và dữ liệu của nó giữ nguyên.",
                    "Màn \"Đàn trực tiếp\" chỉ đọc các nốt và pedal bạn đàn trên FP-30 để hiển thị; màn này không gửi gì tới đàn.",
                    "Luyện tập chỉ đọc phím bạn bấm để chấm điểm; app vẫn chỉ gửi nốt và pedal của tay bạn không tập. Kết quả lưu trên máy này.",
                ).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 2.dp)) }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun licenseNote(license: String): String = when (license) {
    "CC BY-NC-SA 4.0" -> "Ghi nguồn, phi thương mại, chia sẻ tương tự. Dùng cá nhân trong app này là phù hợp; không bán hoặc phát hành thương mại."
    "Public Domain" -> "Phạm vi công cộng: dùng tự do."
    "Chỉ dùng cá nhân" -> "Bản soạn của cộng đồng MuseScore (giữ bản quyền), tải bằng tài khoản của bạn để nghe cá nhân. Không chia sẻ lại APK hoặc file sheet."
    "Bản số hóa chưa cấp phép" -> "Tác phẩm gốc thuộc phạm vi công cộng; bản số hóa học thuật công khai trên GitHub nhưng không ghi giấy phép " +
        "(hoặc ghi giữ quyền). Ghi đúng người số hóa, chỉ để nghe cá nhân trong APK riêng. Không chia sẻ lại APK hoặc file."
    else -> license
}

@Composable
private fun Heading(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 20.dp, bottom = 8.dp))
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
    ) { Column(Modifier.padding(14.dp)) { content() } }
}

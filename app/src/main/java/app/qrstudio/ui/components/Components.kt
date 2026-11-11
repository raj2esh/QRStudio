package app.qrstudio.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.qrstudio.core.RenderedImage
import app.qrstudio.data.Images
import app.qrstudio.domain.Risk
import app.qrstudio.ui.theme.BrandBrush
import app.qrstudio.ui.theme.LocalExtras
import app.qrstudio.ui.theme.Palette

@Composable
fun AppBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val dark = LocalExtras.current.isDark
    val bg = if (dark) Brush.verticalGradient(listOf(Color(0xFF0B1026), Color(0xFF10163A), Color(0xFF0B1026)))
    else Brush.verticalGradient(listOf(Color(0xFFF4F5FF), Color(0xFFEBEBFF)))
    Box(modifier.fillMaxSize().background(bg), content = content)
}

@Composable
fun GlassCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, contentPadding: PaddingValues = PaddingValues(16.dp), content: @Composable ColumnScope.() -> Unit) {
    val x = LocalExtras.current
    val shape = RoundedCornerShape(22.dp)
    val m = modifier.clip(shape).background(x.glass).border(BorderStroke(1.dp, x.glassBorder), shape).let { if (onClick != null) it.clickable(onClick = onClick) else it }
    Column(m.padding(contentPadding), content = content)
}

@Composable
fun GradientButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, brush: Brush = BrandBrush) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier.heightIn(min = 52.dp).clip(shape).background(if (enabled) brush else Brush.linearGradient(listOf(Color(0xFF555B7A), Color(0xFF555B7A))))
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, color = Color.White, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun IconBadge(icon: ImageVector, brush: Brush = BrandBrush, size: Int = 44) {
    Box(Modifier.size(size.dp).clip(RoundedCornerShape(14.dp)).background(brush), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size((size * 0.5).dp))
    }
}

@Composable
fun ScreenColumn(title: String? = null, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        if (title != null || onBack != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } else Spacer(Modifier.width(12.dp))
                Text(title ?: "", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).semantics { contentDescription = title ?: "" })
                actions()
            }
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), content = content)
    }
}

@Composable
fun SectionTitle(text: String) = Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 20.dp, bottom = 8.dp))

@Composable
fun AppField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, error: String? = null, keyboard: KeyboardType = KeyboardType.Text,
             singleLine: Boolean = true, minLines: Int = 1, placeholder: String? = null, secret: Boolean = false, suffix: @Composable (() -> Unit)? = null) {
    var shown by remember { mutableStateOf(!secret) }
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, isError = error != null, singleLine = singleLine, minLines = minLines,
        placeholder = placeholder?.let { { Text(it) } },
        supportingText = error?.let { { Text(it) } },
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = keyboard),
        visualTransformation = if (secret && !shown) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        trailingIcon = if (secret) ({ TextButton(onClick = { shown = !shown }) { Text(if (shown) "Hide" else "Show") } }) else suffix,
        shape = RoundedCornerShape(14.dp), modifier = modifier.fillMaxWidth().padding(vertical = 4.dp)
    )
}

@Composable
fun CodeImage(img: RenderedImage?, modifier: Modifier = Modifier, description: String = "QR code preview") {
    val bmp = remember(img) { img?.let { Images.toBitmap(it).asImageBitmap() } }
    Box(modifier.clip(RoundedCornerShape(18.dp)).background(Color.White), contentAlignment = Alignment.Center) {
        if (bmp != null) Image(bmp, description, Modifier.fillMaxWidth(), filterQuality = FilterQuality.None)
        else CircularProgressIndicator(Modifier.padding(40.dp), strokeWidth = 3.dp)
    }
}

@Composable
fun WarningBox(risk: Risk, text: String) {
    val color = when (risk) { Risk.DANGER -> Palette.Danger; Risk.CAUTION -> Palette.Caution; Risk.INFO -> Palette.Cyan }
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(14.dp)).background(color.copy(alpha = 0.14f)).border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(14.dp)).padding(12.dp)) {
        Icon(Icons.Filled.Warning, null, tint = color, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(text) }, shape = RoundedCornerShape(12.dp))
}

@Composable
fun EmptyState(icon: ImageVector, title: String, body: String) {
    Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(56.dp), tint = Palette.Muted)
        Spacer(Modifier.height(12.dp)); Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp)); Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

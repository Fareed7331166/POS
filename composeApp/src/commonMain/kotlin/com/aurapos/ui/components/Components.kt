package com.aurapos.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BakeryDining
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.Fastfood
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Icecream
import androidx.compose.material.icons.rounded.LocalDrink
import androidx.compose.material.icons.rounded.LocalPizza
import androidx.compose.material.icons.rounded.RamenDining
import androidx.compose.material.icons.rounded.RestaurantMenu
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import com.aurapos.ui.theme.PosColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/* ---------------- ViewModel base + messages ---------------- */

abstract class BaseViewModel : ViewModel() {
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages

    protected fun toast(message: String) { _messages.tryEmit(message) }

    protected fun launchSafe(block: suspend CoroutineScope.() -> Unit) = viewModelScope.launch {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            toast(e.message ?: "Something went wrong. Try again.")
        }
    }

    protected fun <T> Flow<T>.collectInto(onEach: (T) -> Unit) = viewModelScope.launch {
        this@collectInto
            .catch { toast("Couldn't load data: ${it.message ?: "check your connection"}") }
            .collect { onEach(it) }
    }
}

val LocalSnackbar = staticCompositionLocalOf { SnackbarHostState() }

@Composable
fun CollectMessages(messages: Flow<String>) {
    val snackbar = LocalSnackbar.current
    LaunchedEffect(messages) { messages.collect { snackbar.showSnackbar(it) } }
}

/* ---------------- Category icons ---------------- */

object CategoryIcons {
    val all: Map<String, ImageVector> = linkedMapOf(
        "coffee" to Icons.Rounded.Coffee,
        "drinks" to Icons.Rounded.LocalDrink,
        "food" to Icons.Rounded.Fastfood,
        "appetizer" to Icons.Rounded.RamenDining,
        "bakery" to Icons.Rounded.BakeryDining,
        "pizza" to Icons.Rounded.LocalPizza,
        "dessert" to Icons.Rounded.Icecream,
        "menu" to Icons.Rounded.RestaurantMenu,
    )

    fun of(key: String): ImageVector = all[key] ?: Icons.Rounded.RestaurantMenu
}

/* ---------------- Building blocks ---------------- */

@Composable
fun PosCard(modifier: Modifier = Modifier, padding: Dp = 0.dp, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = PosColors.Card,
        border = BorderStroke(1.dp, PosColors.Border),
    ) {
        Column(Modifier.padding(padding), content = content)
    }
}

@Composable
fun Pill(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = PosColors.Orange) {
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 36.dp),
        shape = CircleShape,
        color = if (selected) color else Color.White,
        border = BorderStroke(1.dp, if (selected) color else PosColors.Border),
    ) {
        Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
            Text(
                text,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) Color.White else PosColors.Ink,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun <T> PillGroup(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { Pill(label(it), it == selected, { onSelect(it) }) }
    }
}

@Composable
fun QtyStepper(qty: Int, onMinus: () -> Unit, onPlus: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        StepButton("-", filled = false, onClick = onMinus)
        Box(
            Modifier.size(width = 40.dp, height = 32.dp).clip(RoundedCornerShape(8.dp))
                .background(if (qty > 0) PosColors.Orange else PosColors.Canvas),
            contentAlignment = Alignment.Center,
        ) {
            Text("$qty", color = if (qty > 0) Color.White else PosColors.Ink, style = MaterialTheme.typography.labelLarge)
        }
        StepButton("+", filled = false, onClick = onPlus)
    }
}

@Composable
private fun StepButton(symbol: String, filled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(32.dp).clip(RoundedCornerShape(8.dp))
            .background(if (filled) PosColors.Orange else Color.White)
            .border(1.dp, PosColors.Border, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(symbol, color = PosColors.Orange, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
fun SearchField(value: String, onValueChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.heightIn(min = 48.dp),
        placeholder = { Text(placeholder, color = PosColors.Muted) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = PosColors.Muted) },
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedContainerColor = Color.White, focusedContainerColor = Color.White,
            unfocusedBorderColor = PosColors.Border,
        ),
    )
}

@Composable
fun PosTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
    supportingText: String? = null,
    isError: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = modifier,
        singleLine = singleLine,
        isError = isError,
        shape = RoundedCornerShape(10.dp),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        supportingText = supportingText?.let { { Text(it) } },
    )
}

@Composable
fun ExportButton(onClick: () -> Unit, label: String = "Export to Excel") {
    OutlinedButton(onClick = onClick, shape = RoundedCornerShape(10.dp)) {
        Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp), tint = PosColors.Green)
        Spacer(Modifier.width(6.dp))
        Text(label, color = PosColors.Green)
    }
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, color: Color = PosColors.Orange) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 44.dp),
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color),
    ) { Text(text) }
}

@Composable
fun ScreenHeader(title: String, subtitle: String? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = PosColors.Muted)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

@Composable
fun StatCard(title: String, value: String, modifier: Modifier = Modifier, note: String? = null, accent: Color = PosColors.Ink) {
    PosCard(modifier, padding = 16.dp) {
        Text(title, style = MaterialTheme.typography.bodySmall, color = PosColors.Muted)
        Spacer(Modifier.height(6.dp))
        Text(value, style = MaterialTheme.typography.titleLarge, color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = PosColors.Muted)
    }
}

@Composable
fun StatusChip(text: String, color: Color, background: Color) {
    Box(Modifier.clip(CircleShape).background(background).padding(horizontal = 10.dp, vertical = 3.dp)) {
        Text(text, color = color, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun EmptyState(title: String, body: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = PosColors.Muted, textAlign = TextAlign.Center)
        if (action != null) { Spacer(Modifier.height(12.dp)); action() }
    }
}

/** Product photo, or a tinted tile with the product's initials when there is no image URL. */
@Composable
fun ProductImage(url: String, name: String, modifier: Modifier = Modifier) {
    if (url.isNotBlank()) {
        AsyncImage(
            model = url,
            contentDescription = name,
            contentScale = ContentScale.Crop,
            modifier = modifier.clip(RoundedCornerShape(10.dp)).background(PosColors.Canvas),
        )
    } else {
        Box(modifier.clip(RoundedCornerShape(10.dp)).background(PosColors.OrangeSoft), contentAlignment = Alignment.Center) {
            Text(
                name.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() },
                color = PosColors.Orange, style = MaterialTheme.typography.titleLarge,
            )
        }
    }
}

/* ---------------- Data table ---------------- */

class Col<T>(
    val title: String,
    val weight: Float = 1f,
    val align: Alignment.Horizontal = Alignment.Start,
    val content: @Composable (T) -> Unit,
)

@Composable
fun CellText(text: String, muted: Boolean = false, bold: Boolean = false, color: Color? = null, maxLines: Int = 1) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = color ?: if (muted) PosColors.Muted else PosColors.Ink,
        fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Scrolls horizontally on narrow screens so tables stay readable on phones. */
@Composable
fun <T> DataTable(
    rows: List<T>,
    columns: List<Col<T>>,
    modifier: Modifier = Modifier,
    minWidth: Dp = 760.dp,
    key: ((T) -> Any)? = null,
    onRowClick: ((T) -> Unit)? = null,
    empty: @Composable () -> Unit = { EmptyState("Nothing here yet", "Records will appear here.") },
    footer: (@Composable () -> Unit)? = null,
) {
    BoxWithConstraints(modifier) {
        val tableWidth = if (maxWidth < minWidth) minWidth else maxWidth
        Box(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
            Column(Modifier.width(tableWidth).fillMaxHeight()) {
                Row(Modifier.fillMaxWidth().background(PosColors.Canvas.copy(alpha = 0.5f)).padding(horizontal = 16.dp, vertical = 10.dp)) {
                    columns.forEach { c ->
                        Box(Modifier.weight(c.weight), contentAlignment = if (c.align == Alignment.End) Alignment.CenterEnd else Alignment.CenterStart) {
                            Text(c.title, style = MaterialTheme.typography.labelMedium, color = PosColors.Muted)
                        }
                    }
                }
                HorizontalDivider(color = PosColors.Border)
                if (rows.isEmpty()) {
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.TopCenter) { empty() }
                } else {
                    LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                        items(rows, key = key) { row ->
                            Row(
                                Modifier.fillMaxWidth()
                                    .then(if (onRowClick != null) Modifier.clickable { onRowClick(row) } else Modifier)
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                columns.forEach { c ->
                                    Box(
                                        Modifier.weight(c.weight).padding(end = 8.dp),
                                        contentAlignment = if (c.align == Alignment.End) Alignment.CenterEnd else Alignment.CenterStart,
                                    ) { c.content(row) }
                                }
                            }
                            HorizontalDivider(color = PosColors.Border)
                        }
                        if (footer != null) item { footer() }
                    }
                }
            }
        }
    }
}

/* ---------------- Dialogs ---------------- */

@Composable
fun FormDialog(
    title: String,
    onDismiss: () -> Unit,
    confirmText: String,
    onConfirm: () -> Unit,
    confirmEnabled: Boolean = true,
    extraAction: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                Modifier.widthIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content,
            )
        },
        confirmButton = { PrimaryButton(confirmText, onConfirm, enabled = confirmEnabled) },
        dismissButton = {
            Row {
                extraAction?.invoke()
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
        containerColor = Color.White,
    )
}

@Composable
fun ConfirmDialog(title: String, body: String, confirmText: String, onConfirm: () -> Unit, onDismiss: () -> Unit, destructive: Boolean = true) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = { PrimaryButton(confirmText, { onConfirm(); onDismiss() }, color = if (destructive) PosColors.Danger else PosColors.Orange) },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        containerColor = Color.White,
    )
}

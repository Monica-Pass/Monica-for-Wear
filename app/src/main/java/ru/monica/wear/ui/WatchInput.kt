package ru.monica.wear.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.*

typealias InputRequest = (String, String, Boolean, (String) -> Unit) -> Unit

@Composable
fun rememberWatchInput(): InputRequest {
    val context = LocalContext.current
    val allowScreenshots = LocalAllowScreenshots.current
    var result by remember { mutableStateOf<((String) -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { activity ->
        if (activity.resultCode == Activity.RESULT_OK) {
            activity.data?.getStringExtra("value")?.let { result?.invoke(it) }
        }
        result = null
    }
    return { title, current, secret, callback ->
        result = callback
        launcher.launch(
            Intent(context, WatchInputActivity::class.java)
                .putExtra("title", title)
                .putExtra("value", current)
                .putExtra("secret", secret)
                .putExtra("allowScreenshots", allowScreenshots)
        )
    }
}

/** Input screen delegates keyboard and voice dictation to the watch IME. */
class WatchInputActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!intent.getBooleanExtra("allowScreenshots", true)) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        val title = intent.getStringExtra("title").orEmpty()
        val initial = intent.getStringExtra("value").orEmpty()
        val secret = intent.getBooleanExtra("secret", false)
        setContent {
            MonicaWearTheme {
                AppScaffold {
                    WatchInputScreen(
                        title = title,
                        initialValue = initial,
                        secret = secret,
                        onDone = { value ->
                            setResult(Activity.RESULT_OK, Intent().putExtra("value", value))
                            finish()
                        },
                        onCancel = { finish() },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WatchInputScreen(
    title: String,
    initialValue: String,
    secret: Boolean,
    onDone: (String) -> Unit,
    onCancel: () -> Unit,
) {
    var value by remember(initialValue) { mutableStateOf(initialValue) }
    var revealSecret by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
    val isSearch = !secret && (
        title.contains("搜索", ignoreCase = true) ||
            title.contains("Search", ignoreCase = true) ||
            title.contains("名称或", ignoreCase = true) ||
            title.contains("Name or", ignoreCase = true)
        )
    val headerIcon = when {
        secret -> Icons.Rounded.Key
        isSearch -> Icons.Rounded.Search
        else -> Icons.Rounded.Edit
    }
    val headerShape = when {
        secret -> MaterialShapes.Cookie9Sided
        isSearch -> MaterialShapes.Cookie6Sided
        else -> MaterialShapes.Pentagon
    }

    WearPage(
        title = title.ifBlank { words("输入内容", "Enter text") },
        headerIcon = headerIcon,
        headerShape = headerShape,
    ) {
        item(key = "__watch_input_field__") {
            androidx.compose.material3.MaterialTheme(colorScheme = MonicaMaterial3ColorScheme) {
                OutlinedTextField(
                    value = value,
                    onValueChange = { if (it.length <= 65536) value = it },
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                    shape = RoundedCornerShape(24.dp),
                    placeholder = {
                        androidx.compose.material3.Text(
                            text = if (isSearch) words("输入关键词…", "Type keywords…")
                            else if (secret) words("输入密钥或密码…", "Enter secret…")
                            else words("在此输入…", "Type here…"),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    leadingIcon = {
                        androidx.compose.material3.Icon(
                            imageVector = headerIcon,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MonicaWearColorScheme.primary,
                        )
                    },
                    trailingIcon = when {
                        secret -> {
                            {
                                IconButton(onClick = { revealSecret = !revealSecret }) {
                                    androidx.compose.material3.Icon(
                                        imageVector = if (revealSecret) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = if (revealSecret) words("隐藏内容", "Hide") else words("显示内容", "Show"),
                                        modifier = Modifier.size(18.dp),
                                        tint = MonicaWearColorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        value.isNotEmpty() -> {
                            {
                                IconButton(onClick = { value = "" }) {
                                    androidx.compose.material3.Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = words("清空", "Clear"),
                                        modifier = Modifier.size(18.dp),
                                        tint = MonicaWearColorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        else -> null
                    },
                    visualTransformation = if (secret && !revealSecret) PasswordVisualTransformation() else VisualTransformation.None,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (secret) KeyboardType.Password else KeyboardType.Text,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { onDone(value) }),
                    maxLines = 4,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MonicaWearColorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MonicaWearColorScheme.surfaceContainer,
                        focusedBorderColor = MonicaWearColorScheme.primary,
                        unfocusedBorderColor = MonicaWearColorScheme.outlineVariant,
                        focusedTextColor = MonicaWearColorScheme.onSurface,
                        unfocusedTextColor = MonicaWearColorScheme.onSurface,
                        cursorColor = MonicaWearColorScheme.primary,
                        focusedPlaceholderColor = MonicaWearColorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                        unfocusedPlaceholderColor = MonicaWearColorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                    ),
                )
            }
        }
        item(key = "__watch_input_actions__") {
            val cancelSrc = remember { MutableInteractionSource() }
            val doneSrc = remember { MutableInteractionSource() }
            ButtonGroup(
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            ) {
                FilledTonalIconButton(
                    onClick = onCancel,
                    modifier = Modifier.weight(0.36f).animateWidth(cancelSrc),
                    interactionSource = cancelSrc,
                    shapes = IconButtonDefaults.animatedShapes(),
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = words("取消", "Cancel"))
                }
                Button(
                    onClick = { onDone(value) },
                    modifier = Modifier.weight(0.64f).animateWidth(doneSrc),
                    interactionSource = doneSrc,
                    icon = {
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    label = { Text(words("完成", "Done"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
        }
    }
}

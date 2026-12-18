package com.matik.reatube.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.matik.reatube.nav.Route
import com.matik.reatube.net.catching
import kotlinx.coroutines.delay

// Our own keyboard: the China-market firmware may have no Russian layout in its system keyboard.
private val RussianRows = listOf("абвгдеёжзий", "клмнопрстуф", "хцчшщъыьэюя")
private val LatinRows = listOf("abcdefghijklm", "nopqrstuvwxyz")
private const val DIGITS = "1234567890"

// Material "mic" path (material-icons-core has no Mic icon; avoid pulling material-icons-extended).
private val MicIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "Mic",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(12f, 14f)
            curveTo(13.66f, 14f, 15f, 12.66f, 15f, 11f)
            verticalLineTo(5f)
            curveTo(15f, 3.34f, 13.66f, 2f, 12f, 2f)
            reflectiveCurveTo(9f, 3.34f, 9f, 5f)
            verticalLineTo(11f)
            curveTo(9f, 12.66f, 10.34f, 14f, 12f, 14f)
            close()
            moveTo(17.3f, 11f)
            curveTo(17.3f, 14f, 14.76f, 16.1f, 12f, 16.1f)
            reflectiveCurveTo(6.7f, 14f, 6.7f, 11f)
            horizontalLineTo(5f)
            curveTo(5f, 14.41f, 7.72f, 17.23f, 11f, 17.72f)
            verticalLineTo(21f)
            horizontalLineTo(13f)
            verticalLineTo(17.72f)
            curveTo(16.28f, 17.24f, 19f, 14.42f, 19f, 11f)
            horizontalLineTo(17.3f)
            close()
        }
    }.build()
}

@Composable
fun SearchScreen(onOpen: (Route) -> Unit) {
    val api = LocalServices.current.api
    var text by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var latin by rememberSaveable { mutableStateOf(false) }
    var suggestions by remember { mutableStateOf(emptyList<String>()) }
    var listening by remember { mutableStateOf(false) }
    var voiceError by remember { mutableStateOf<String?>(null) }
    val submit = { value: String -> if (value.isNotBlank()) { text = value; query = value.trim() } }
    val context = LocalContext.current
    val recognizer = remember { SpeechRecognizer.createSpeechRecognizer(context) }
    val listener = remember {
        object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onPartialResults(partialResults: Bundle?) {
                val phrase = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()?.trim().orEmpty()
                if (phrase.isNotEmpty()) text = phrase
            }
            override fun onResults(results: Bundle?) {
                listening = false
                val phrase = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()?.trim().orEmpty()
                if (phrase.isNotEmpty()) {
                    submit(phrase)
                } else {
                    voiceError = "Ничего не расслышал — попробуй ещё"
                }
            }
            override fun onError(error: Int) {
                listening = false
                voiceError = when (error) {
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Нужно разрешение на микрофон"
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Ничего не расслышал — попробуй ещё"
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Нет сети для распознавания"
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Распознаватель занят"
                    else -> "Ошибка распознавания ($error)"
                }
            }
        }
    }
    DisposableEffect(recognizer) {
        recognizer.setRecognitionListener(listener)
        onDispose { runCatching { recognizer.destroy() } }
    }
    val startListening = {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            voiceError = "Голосовой ввод недоступен на устройстве"
        } else {
            voiceError = null
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            }
            runCatching { recognizer.startListening(intent) }
                .onSuccess { listening = true }
                .onFailure { voiceError = "Не удалось запустить распознавание: ${it.message}" }
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startListening() else voiceError = "Нужно разрешение на микрофон"
    }
    val onVoiceClick = {
        if (listening) {
            runCatching { recognizer.stopListening() }
            listening = false
        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startListening()
        } else {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(text) {
        val typed = text.trim()
        suggestions = if (typed.length < 2) {
            emptyList()
        } else {
            delay(300)
            catching { api.suggestions(typed) }.getOrDefault(emptyList()).take(6)
        }
    }
    BackHandler(enabled = query.isNotEmpty()) { query = "" }

    if (query.isNotEmpty()) {
        key(query) {
            PagedGrid(api.searchUrl(query), onOpen) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { ScreenTitle("Поиск: «$query»") }
                    Button(onClick = { query = "" }) { Text("Изменить запрос") }
                }
            }
        }
        return
    }

    val firstKey = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { firstKey.requestFocus() }
    }
    Column(Modifier.fillMaxSize()) {
        ScreenTitle("Поиск")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.width(560.dp).height(52.dp).background(Panel, RoundedCornerShape(8.dp)).padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    if (text.isEmpty()) "Набери запрос кнопками ниже" else "$text▏",
                    style = MaterialTheme.typography.titleLarge,
                    color = if (text.isEmpty()) Muted else Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(12.dp))
            Button(onClick = { onVoiceClick() }) {
                if (listening) {
                    Icon(imageVector = MicIcon, contentDescription = null, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Слушаю…")
                } else {
                    Icon(imageVector = MicIcon, contentDescription = "Голосовой поиск", modifier = Modifier.size(24.dp))
                }
            }
        }
        voiceError?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, style = MaterialTheme.typography.bodyMedium, color = Muted)
        }
        Spacer(Modifier.height(16.dp))
        Row {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                (if (latin) LatinRows else RussianRows).forEachIndexed { rowIndex, letters ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        letters.forEachIndexed { i, ch ->
                            Key(ch.toString(), modifier = if (rowIndex == 0 && i == 0) Modifier.focusRequester(firstKey) else Modifier) {
                                text += ch
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DIGITS.forEach { ch -> Key(ch.toString()) { text += ch } }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Key("Пробел", width = 120.dp) { text += " " }
                    Key("⌫", width = 64.dp) { text = text.dropLast(1) }
                    Key("Очистить", width = 110.dp) { text = "" }
                    Key(if (latin) "РУС" else "ENG", width = 72.dp) { latin = !latin }
                    Key("Найти", width = 96.dp, accent = true) { submit(text) }
                }
            }
            Spacer(Modifier.width(24.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.widthIn(max = 280.dp)) {
                suggestions.forEach { suggestion ->
                    Button(onClick = { submit(suggestion) }) { Text(suggestion, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
        }
    }
}

@Composable
private fun Key(
    label: String,
    width: Dp = 40.dp,
    accent: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.width(width).height(40.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(6.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (accent) Accent else Panel,
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.1f),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.titleMedium)
        }
    }
}

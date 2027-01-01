package com.galaxyrio.gracelauncher.ui.draw

import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognition
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModelIdentifier
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizer
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizerOptions
import com.google.mlkit.vision.digitalink.recognition.Ink
import com.google.mlkit.vision.digitalink.recognition.RecognitionContext
import com.google.mlkit.vision.digitalink.recognition.WritingArea
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * The en-US handwriting model of ML Kit Digital Ink Recognition. The only network use it makes is the one
 * model download ([ensureDownloaded], Wi-Fi only). Recognition itself runs on the device.
 */
object HandwritingModel {
    enum class State { Unknown, Downloading, Ready, Failed }

    private val mutable = MutableStateFlow(State.Unknown)
    val state: StateFlow<State> = mutable
    val ready: Boolean get() = mutable.value == State.Ready

    internal val model: DigitalInkRecognitionModel by lazy {
        DigitalInkRecognitionModel.builder(DigitalInkRecognitionModelIdentifier.fromLanguageTag("en-US")!!).build()
    }

    /** Checks whether the model is on the device and downloads it if not. Safe to call again and again. */
    @Synchronized
    fun ensureDownloaded() {
        if (mutable.value == State.Ready || mutable.value == State.Downloading) return
        mutable.value = State.Downloading
        val manager = RemoteModelManager.getInstance()
        manager.isModelDownloaded(model)
            .addOnSuccessListener { have ->
                if (have) mutable.value = State.Ready
                else manager.download(model, DownloadConditions.Builder().requireWifi().build())
                    .addOnSuccessListener { mutable.value = State.Ready }
                    .addOnFailureListener { mutable.value = State.Failed }
            }
            .addOnFailureListener { mutable.value = State.Failed }
    }
}

internal object MlKitInkReader : InkReader {
    private val client: DigitalInkRecognizer by lazy {
        DigitalInkRecognition.getClient(DigitalInkRecognizerOptions.builder(HandwritingModel.model).build())
    }

    override suspend fun candidates(strokes: List<List<InkPoint>>): List<String> {
        val ink = Ink.builder()
        for (s in strokes) {
            val b = Ink.Stroke.builder()
            for (p in s) b.addPoint(Ink.Point.create(p.x, p.y, p.t))
            ink.addStroke(b.build())
        }
        val all = strokes.flatten()
        // The drawn box, made square so a thin letter like I is not read as a very tall, very narrow page.
        val side = maxOf(all.maxOf { it.x } - all.minOf { it.x }, all.maxOf { it.y } - all.minOf { it.y }, 1f)
        val context = RecognitionContext.builder().setPreContext("").setWritingArea(WritingArea(side, side)).build()
        return client.recognize(ink.build(), context).await().candidates.map { it.text }
    }
}

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { c ->
    addOnSuccessListener { c.resume(it) }
    addOnFailureListener { c.resumeWithException(it) }
}

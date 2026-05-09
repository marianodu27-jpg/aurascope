package com.aurascope.ml

import android.content.Context
import android.util.Log
import com.aurascope.context.UserContext
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import java.util.Calendar

/**
 * Predice il contesto utente usando un modello TFLite.
 *
 * Input (6 float): [activity_type, confidence, hour_of_day, day_of_week, wifi_home, bt_car]
 * Output (5 float): probabilità per [DRIVING, AT_HOME, IN_MEETING, WALKING, UNKNOWN]
 *
 * Il modello `context_model.tflite` va inserito in app/src/main/assets/.
 * Se non presente, il predictor restituisce UNKNOWN senza crashare.
 */
class ContextPredictor(private val context: Context) {

    companion object {
        private const val TAG = "ContextPredictor"
        private const val MODEL_FILE = "context_model.tflite"
        private const val INPUT_SIZE = 6
        private const val OUTPUT_SIZE = 5
        private const val CONFIDENCE_THRESHOLD = 0.60f
    }

    private var interpreter: Interpreter? = null

    fun init() {
        try {
            val model = loadModelFile()
            val options = Interpreter.Options().apply {
                numThreads = 2
                useNNAPI = false
            }
            interpreter = Interpreter(model, options)
            Log.i(TAG, "TFLite model loaded OK")
        } catch (e: Exception) {
            Log.w(TAG, "TFLite model not found or failed to load – using rule-based engine only")
        }
    }

    fun close() {
        interpreter?.close()
        interpreter = null
    }

    /**
     * Predice il contesto dato lo stato corrente dei sensori.
     * Ritorna null se il modello non è disponibile o la confidenza è bassa.
     */
    fun predict(
        activityType: Int,
        activityConfidence: Int,
        isWifiHome: Boolean,
        isBluetoothCar: Boolean
    ): UserContext? {
        val tflite = interpreter ?: return null

        return try {
            val calendar = Calendar.getInstance()
            val hourOfDay = calendar.get(Calendar.HOUR_OF_DAY).toFloat() / 23f
            val dayOfWeek = calendar.get(Calendar.DAY_OF_WEEK).toFloat() / 7f

            val input = ByteBuffer.allocateDirect(INPUT_SIZE * 4).apply {
                order(ByteOrder.nativeOrder())
                putFloat(activityType.toFloat() / 8f)
                putFloat(activityConfidence.toFloat() / 100f)
                putFloat(hourOfDay)
                putFloat(dayOfWeek)
                putFloat(if (isWifiHome) 1f else 0f)
                putFloat(if (isBluetoothCar) 1f else 0f)
            }

            val output = Array(1) { FloatArray(OUTPUT_SIZE) }
            tflite.run(input, output)

            val probs = output[0]
            val maxIdx = probs.indices.maxByOrNull { probs[it] } ?: return null
            val maxProb = probs[maxIdx]

            if (maxProb < CONFIDENCE_THRESHOLD) return null

            Log.d(TAG, "Predicted: idx=$maxIdx prob=$maxProb")
            indexToContext(maxIdx)
        } catch (e: Exception) {
            Log.e(TAG, "Prediction failed", e)
            null
        }
    }

    private fun indexToContext(idx: Int): UserContext = when (idx) {
        0 -> UserContext.DRIVING
        1 -> UserContext.AT_HOME
        2 -> UserContext.IN_MEETING
        3 -> UserContext.WALKING
        else -> UserContext.UNKNOWN
    }

    private fun loadModelFile(): MappedByteBuffer {
        val fd = context.assets.openFd(MODEL_FILE)
        return FileInputStream(fd.fileDescriptor).channel.map(
            FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength
        )
    }
}

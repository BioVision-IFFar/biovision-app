package br.edu.iffar.biovision.data.local.audio

import android.content.Context
import android.content.res.AssetFileDescriptor

object BirdNetAssets {
    const val MODEL_ASSET_PATH = "models/birdnet/acoustic_model_v2.4_fp32.tflite"
    const val LABELS_ASSET_PATH = "models/birdnet/species_labels.txt"

    fun openModel(context: Context): AssetFileDescriptor =
        context.assets.openFd(MODEL_ASSET_PATH)

    fun loadLabels(context: Context): List<String> =
        context.assets.open(LABELS_ASSET_PATH).bufferedReader().useLines { lines ->
            lines.map(String::trim).filter(String::isNotEmpty).toList()
        }
}

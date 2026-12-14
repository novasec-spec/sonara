package com.novasec.sonara.auto

/** A speech model SONARA can download for auto lyrics (whisper.cpp's quantized Whisper models, MIT). */
data class SpeechModel(
    val id: String,
    val label: String,
    val file: String,
    val bytes: Long,
    val sha256: String,
    val note: String,
) {
    val sizeLabel: String get() = "${(bytes + 500_000) / 1_000_000} MB"
    val url: String get() = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/$file"
}

object SpeechModels {
    val all = listOf(
        SpeechModel("tiny", "Tiny", "ggml-tiny-q5_1.bin", 32_152_673,
            "818710568da3ca15689e31a743197b520007872ff9576237bda97bd1b469c3d7", "Fastest, makes more mistakes"),
        SpeechModel("base", "Base", "ggml-base-q5_1.bin", 59_707_625,
            "422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898", "Good balance of speed and accuracy"),
        SpeechModel("small", "Small", "ggml-small-q5_1.bin", 190_085_487,
            "ae85e4a935d7a567bd102fe55afc16bb595bdb618e11b2fc7591bc08120411bb", "Most accurate, slow on most phones"),
    )

    fun byId(id: String): SpeechModel = all.firstOrNull { it.id == id } ?: all[1]

    /** Languages offered in the picker (Whisper understands about 100; these cover most listeners). */
    val languages = listOf(
        "auto" to "Detect automatically",
        "en" to "English", "sw" to "Swahili", "fr" to "French", "es" to "Spanish", "pt" to "Portuguese",
        "de" to "German", "it" to "Italian", "nl" to "Dutch", "ar" to "Arabic", "hi" to "Hindi",
        "zh" to "Chinese", "ja" to "Japanese", "ko" to "Korean", "ru" to "Russian", "tr" to "Turkish",
        "id" to "Indonesian", "yo" to "Yoruba", "ha" to "Hausa", "so" to "Somali", "am" to "Amharic",
        "ln" to "Lingala", "sn" to "Shona", "af" to "Afrikaans", "pl" to "Polish", "uk" to "Ukrainian",
    )

    fun languageLabel(code: String) = languages.firstOrNull { it.first == code }?.second ?: code
}

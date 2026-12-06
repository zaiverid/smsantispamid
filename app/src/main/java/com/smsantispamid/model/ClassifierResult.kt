package com.smsantispamid.model

data class ClassifierResult(
    val score: Int,
    val usedTflite: Boolean,
    val signals: List<String> = emptyList()
)

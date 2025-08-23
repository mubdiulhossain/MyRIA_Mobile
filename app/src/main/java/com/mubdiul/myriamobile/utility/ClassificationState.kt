package com.mubdiul.myriamobile.utility

sealed class ClassificationState {
    data object Fundus : ClassificationState()
    data object NonFundus : ClassificationState()
    data object Uncertain : ClassificationState()
    data object NotDetected : ClassificationState()
}
package com.purpleblues.uniremote.model

/** Text shown in the centred pop-up card (confirmations and important errors). */
data class ConfirmationModalData(
    val title: String,
    val description: String,
    val buttonLabel: String = "Done"
)

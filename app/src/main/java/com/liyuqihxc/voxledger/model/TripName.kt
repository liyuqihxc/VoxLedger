package com.liyuqihxc.voxledger.model

fun String?.normalizedTripName(): String? = this?.trim()?.takeIf { it.isNotEmpty() }

/** Null selects all trips. An empty string selects records without a trip name. */
fun String?.matchesTrip(selected: String?): Boolean =
    selected == null || normalizedTripName().orEmpty() == selected

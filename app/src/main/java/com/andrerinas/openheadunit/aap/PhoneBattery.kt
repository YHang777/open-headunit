package com.andrerinas.openheadunit.aap

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The battery level the phone last reported this session, 0 to 100, or null before it reports one. */
object PhoneBattery {
    private val _level = MutableStateFlow<Int?>(null)
    val level = _level.asStateFlow()

    fun report(percent: Int) { _level.value = percent.takeIf { it in 0..100 } }
    fun clear() { _level.value = null }
}

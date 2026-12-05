package com.fireiptv.feature.settings.phone

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/** The phone screen's view of [PhoneControl]: showing the screen starts the server. */
@HiltViewModel
class PhoneControlViewModel @Inject constructor(
    private val phoneControl: PhoneControl,
) : ViewModel() {

    val state: StateFlow<PhoneControlState> = phoneControl.state

    /** The last thing the phone changed, or why a request failed, for the TV screen. */
    val lastChange: StateFlow<String?> = phoneControl.lastChange

    fun start() = phoneControl.start()
}

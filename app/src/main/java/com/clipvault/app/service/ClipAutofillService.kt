package com.clipvault.app.service

import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import com.clipvault.app.features.autofill.AutofillEngine
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Android AutofillService entry point.
 * Thin framework shell delegating all fill and save evaluation to [AutofillEngine].
 */
@AndroidEntryPoint
class ClipAutofillService : AutofillService() {

    @Inject
    lateinit var autofillEngine: AutofillEngine

    override fun onFillRequest(
        request: FillRequest,
        cancellationSignal: CancellationSignal,
        callback: FillCallback,
    ) {
        autofillEngine.onFillRequest(request, cancellationSignal, callback)
    }

    override fun onSaveRequest(
        request: SaveRequest,
        callback: SaveCallback,
    ) {
        autofillEngine.onSaveRequest(request, callback)
    }
}


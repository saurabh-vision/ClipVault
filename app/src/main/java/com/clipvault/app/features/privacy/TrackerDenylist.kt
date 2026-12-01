package com.clipvault.app.features.privacy

import java.util.Locale

/**
 * Denylist of known tracking, analytics, crash reporting, ad network, and networking SDKs.
 *
 * This exact list is shared between:
 * 1. Runtime component package inspection in [PrivacyChecks]
 * 2. Build-time dependency check in Gradle (`checkNoTrackerDependencies`)
 */
object TrackerDenylist {

    val DENYLIST_PATTERNS: List<String> = listOf(
        "com.google.firebase",
        "com.google.android.gms",
        "com.google.android.play",
        "com.facebook",
        "io.sentry",
        "com.mixpanel",
        "com.amplitude",
        "com.flurry",
        "com.appsflyer",
        "com.adjust",
        "io.branch",
        "com.bugsnag",
        "com.microsoft.appcenter",
        "com.squareup.okhttp3",
        "com.squareup.retrofit2",
        "com.google.android.ump",
        "com.applovin",
        "com.unity3d.ads",
        "com.ironsource",
        "com.vungle",
        "com.inmobi",
        "com.chartboost",
        "com.adcolony",
        "com.criteo",
        "com.bytedance",
        "com.pangle",
    )

    /**
     * Checks if a dependency coordinate (group:artifact:version) or Android component class name
     * belongs to any denylisted tracking or networking SDK.
     */
    fun isDenylisted(identifier: String): Boolean {
        val lower = identifier.lowercase(Locale.ROOT)
        return DENYLIST_PATTERNS.any { pattern ->
            lower.contains(pattern) || lower.startsWith(pattern)
        }
    }
}


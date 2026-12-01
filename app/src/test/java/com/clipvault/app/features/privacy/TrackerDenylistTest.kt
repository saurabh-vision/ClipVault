package com.clipvault.app.features.privacy

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackerDenylistTest {

    @Test
    fun `isDenylisted identifies analytics and tracker SDK coordinates`() {
        // Prohibited analytics / ads / crash reporting
        assertTrue(TrackerDenylist.isDenylisted("com.google.firebase:firebase-analytics:21.0.0"))
        assertTrue(TrackerDenylist.isDenylisted("com.google.android.gms:play-services-ads:22.0.0"))
        assertTrue(TrackerDenylist.isDenylisted("io.sentry:sentry-android:6.0.0"))
        assertTrue(TrackerDenylist.isDenylisted("com.facebook.android:facebook-core:16.0.0"))
        assertTrue(TrackerDenylist.isDenylisted("com.appsflyer:af-android-sdk:6.9.0"))
        assertTrue(TrackerDenylist.isDenylisted("com.mixpanel.android:mixpanel-android:7.0.0"))
        assertTrue(TrackerDenylist.isDenylisted("com.adjust.sdk:adjust-android:4.33.0"))
        assertTrue(TrackerDenylist.isDenylisted("com.bugsnag:bugsnag-android:5.20.0"))
        assertTrue(TrackerDenylist.isDenylisted("com.microsoft.appcenter:appcenter-analytics:5.0.0"))

        // Prohibited network clients
        assertTrue(TrackerDenylist.isDenylisted("com.squareup.okhttp3:okhttp:4.12.0"))
        assertTrue(TrackerDenylist.isDenylisted("com.squareup.retrofit2:retrofit:2.9.0"))

        // Prohibited ad mediation
        assertTrue(TrackerDenylist.isDenylisted("com.applovin:applovin-sdk:11.0.0"))
        assertTrue(TrackerDenylist.isDenylisted("com.unity3d.ads:unity-ads:4.0.0"))
        assertTrue(TrackerDenylist.isDenylisted("com.inmobi.monetization:inmobi-ads:10.0.0"))
    }

    @Test
    fun `isDenylisted identifies component class names`() {
        assertTrue(TrackerDenylist.isDenylisted("com.google.firebase.analytics.FirebaseAnalytics"))
        assertTrue(TrackerDenylist.isDenylisted("com.facebook.FacebookActivity"))
        assertTrue(TrackerDenylist.isDenylisted("com.google.android.gms.ads.AdActivity"))
        assertTrue(TrackerDenylist.isDenylisted("io.sentry.android.core.SentryInitProvider"))
    }

    @Test
    fun `isDenylisted permits clean standard Android and FOSS libraries`() {
        assertFalse(TrackerDenylist.isDenylisted("androidx.core:core-ktx:1.15.0"))
        assertFalse(TrackerDenylist.isDenylisted("androidx.compose.material3:material3:1.3.1"))
        assertFalse(TrackerDenylist.isDenylisted("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.1"))
        assertFalse(TrackerDenylist.isDenylisted("net.zetetic:sqlcipher-android:4.6.1"))
        assertFalse(TrackerDenylist.isDenylisted("com.squareup.okio:okio:3.4.0"))
        assertFalse(TrackerDenylist.isDenylisted("com.clipvault.app.MainActivity"))
        assertFalse(TrackerDenylist.isDenylisted("com.clipvault.app.service.ClipKeyboardService"))
    }
}


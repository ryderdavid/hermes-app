package com.ryderdavid.hermes.push.fcm

import com.ryderdavid.hermes.push.PushProviders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class FcmConfigTest {
    private val two = "com.example.app|1:1:android:aa|key-a;com.example.app.dev|1:1:android:bb|key-b"

    @Test fun eachPackageGetsItsOwnFirebaseApp() {
        assertEquals(FcmClient("com.example.app.dev", "1:1:android:bb", "key-b"), FcmConfig.clientFor("com.example.app.dev", two))
        assertEquals("1:1:android:aa", FcmConfig.clientFor("com.example.app", two)?.appId)
    }

    @Test fun aPackageTheProjectDoesNotKnowHasNone() {
        assertNull(FcmConfig.clientFor("com.example.app.lab", two))
        assertNull(FcmConfig.clientFor("com.example.app", ""))
    }

    @Test fun brokenEntriesAreDropped() {
        assertEquals(1, FcmConfig.parse("a|b;com.example.app|1:1:android:aa|key-a;||").size)
    }

    @Test fun theBuildCarriesTheConfigItWasGiven() {
        // Whatever google-services.json this module was built with, it parsed to at least one app.
        assertNotNull(FcmConfig.parse(BuildConfig.CLIENTS).firstOrNull())
        assert(BuildConfig.PROJECT_ID.isNotBlank())
    }

    @Test fun theAppFindsTheProviderByItsClassName() {
        // The same reflection the app uses, with the name this module's manifest declares.
        val provider = PushProviders.instantiate("com.ryderdavid.hermes.push.fcm.FcmPushProvider")
        assertEquals("fcm", provider?.id)
        assertNull(PushProviders.instantiate("com.ryderdavid.hermes.push.fcm.Missing"))
        assertNull(PushProviders.instantiate(null))
    }
}

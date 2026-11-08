package com.elotmanik.driverbreak.testing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationOffWarningTest {

    @Test
    fun warningInItsOwnRootTaskIsRemoved() {
        val taskId = LocationOffWarning.warningRootTaskId(STACK_LIST, APP)
        assertEquals("42", taskId)
    }

    @Test
    fun warningSharingTheAppTaskIsLeftAlone() {
        val stackList = """
            RootTask id=41 bounds=[0,0][320,640]
              taskId=41: $APP/$APP.MainActivity visible=true
              taskId=41: com.google.android.gms/${LocationOffWarning.ACTIVITY} visible=true
        """.trimIndent()
        assertNull(LocationOffWarning.warningRootTaskId(stackList, APP))
    }

    @Test
    fun hiddenWarningLeftByStackRemoveIsIgnored() {
        val stackList = """
            RootTask id=42 bounds=[0,0][1080,2400]
              taskId=42: com.google.android.gms/${LocationOffWarning.ACTIVITY} visible=false
        """.trimIndent()
        assertNull(LocationOffWarning.warningRootTaskId(stackList, APP))
    }

    @Test
    fun testPackageDoesNotCountAsTheApp() {
        val stackList = """
            RootTask id=43 bounds=[0,0][320,640]
              taskId=43: $APP.test/androidx.test.core.app.InstrumentationActivityInvoker${'$'}EmptyActivity
            RootTask id=42 bounds=[0,0][320,640]
              taskId=42: com.google.android.gms/${LocationOffWarning.ACTIVITY} visible=true
        """.trimIndent()
        assertEquals("42", LocationOffWarning.warningRootTaskId(stackList, APP))
    }

    @Test
    fun stackListWithoutAKnownHeaderFails() {
        val error = runCatching { LocationOffWarning.requireStackList("usage: am stack") }
            .exceptionOrNull()
        assertTrue(error?.message?.contains("RootTask id=") == true)
    }

    @Test
    fun api30StackIdIsARootTask() {
        val stackList = """
            Stack id=9 bounds=[0,0][1080,2400]
              taskId=9: com.google.android.gms/${LocationOffWarning.ACTIVITY} visible=true
        """.trimIndent()
        LocationOffWarning.requireStackList(stackList)
        assertEquals("9", LocationOffWarning.warningRootTaskId(stackList, APP))
    }

    @Test
    fun api30DumpUsesMResumedActivity() {
        val dump = "    mResumedActivity: ActivityRecord{1 u0 $APP/.MainActivity t5}"
        assertEquals(dump, LocationOffWarning.resumedLine(dump))
    }

    @Test
    fun resumedLineMatchesTheAppComponentOnly() {
        val app = "topResumedActivity=ActivityRecord{1 u0 $APP/.MainActivity t41}"
        val test = "topResumedActivity=ActivityRecord{2 u0 $APP.test/.EmptyActivity t43}"
        assertTrue(LocationOffWarning.isAppResumed(app, APP))
        assertFalse(LocationOffWarning.isAppResumed(test, APP))
        assertFalse(LocationOffWarning.isAppResumed(null, APP))
    }

    private companion object {
        const val APP = "com.elotmanik.driverbreak"

        // Shape of `am stack list` on the API 37 emulator (RootTask id, then task lines).
        val STACK_LIST = """
            RootTask id=41 bounds=[0,0][1080,2400] displayId=0 userId=0
              taskId=41: $APP/$APP.MainActivity bounds=[0,0][1080,2400] userId=0 visible=false
            RootTask id=42 bounds=[0,0][1080,2400] displayId=0 userId=0
              taskId=42: com.google.android.gms/${LocationOffWarning.ACTIVITY} bounds=[0,0][1080,2400] userId=0 visible=true
            RootTask id=1 bounds=[0,0][1080,2400] displayId=0 userId=0
              taskId=6: com.google.android.apps.nexuslauncher/com.google.android.apps.nexuslauncher.NexusLauncherActivity
        """.trimIndent()
    }
}

package dz.hrez.app

import android.app.Activity
import dz.hrez.app.ui.askThenRun
import dz.hrez.app.ui.runIfConfirmed
import org.junit.Assert.assertEquals
import org.junit.Test

class ScreenLockTest {
    @Test fun withoutAScreenLockTheActionGoesThrough() {
        var asked = 0
        var ran = 0
        askThenRun<String>(null, { asked++ }) { ran++ }
        assertEquals(0, asked)
        assertEquals(1, ran)
    }

    @Test fun withAScreenLockItAsksAndDoesNotRunYet() {
        val asked = mutableListOf<String>()
        var ran = 0
        askThenRun("prompt", { asked += it }) { ran++ }
        assertEquals(listOf("prompt"), asked)
        assertEquals(0, ran)
    }

    @Test fun onlyAConfirmedLockRunsTheAction() {
        var ran = 0
        runIfConfirmed(Activity.RESULT_CANCELED) { ran++ }
        assertEquals(0, ran)
        runIfConfirmed(Activity.RESULT_OK) { ran++ }
        assertEquals(1, ran)
    }
}

package app.iris.benchmark

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProfileGenerator {
    @get:Rule val profile = BaselineProfileRule()

    @Test fun startup() = profile.collect(packageName = APP, includeInStartupProfile = true) {
        pressHome()
        home()
    }

    @Test fun writing() = profile.collect(packageName = APP) {
        home()
        prepareDraft()
        rewrite()
    }

    @Test fun lists() = profile.collect(packageName = APP) {
        home()
        openList("Words")
        flingList()
        openList("Apps")
        flingList()
    }
}

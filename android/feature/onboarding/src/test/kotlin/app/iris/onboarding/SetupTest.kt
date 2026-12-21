package app.iris.onboarding

import org.junit.Assert.assertEquals
import org.junit.Test

class SetupTest {
    @Test fun practiceRequiresAnInstalledModel() {
        assertEquals(Step.Model, Step.Enable.next(false))
        assertEquals(Step.Model, Step.Model.next(false))
        assertEquals(Step.Practice, Step.Model.next(true))
        assertEquals(Step.Complete, Step.Practice.next(true))
        assertEquals(Step.Complete, Step.Complete.next(true))
    }
}

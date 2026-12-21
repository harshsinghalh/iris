package app.iris.apps

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileTest {
    @Test fun searchByTitleAndPackage() {
        val app = Profile("org.example.mail", "Inbox", false, false, "professional")
        assertTrue(app.visible("INBOX"))
        assertTrue(app.visible("example"))
        assertFalse(app.visible("calendar"))
    }
}

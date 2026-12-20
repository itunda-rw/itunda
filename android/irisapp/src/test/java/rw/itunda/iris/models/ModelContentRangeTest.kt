package rw.itunda.iris.models

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelContentRangeTest {
    @Test fun acceptsExactResumeRange() {
        assertTrue(isValidModelContentRange("bytes 100-999/1000", 100, 1000))
    }

    @Test fun rejectsWrongStartEndOrTotal() {
        listOf(
            "bytes 99-999/1000",
            "bytes 100-998/1000",
            "bytes 100-999/1001",
            "bytes 100-999/*",
        ).forEach { assertFalse(it, isValidModelContentRange(it, 100, 1000)) }
    }

    @Test fun rejectsMalformedAndOverflowingValues() {
        listOf(
            "100-999/1000",
            "bytes 100-999/1000 extra",
            "bytes -1-999/1000",
            "bytes 100-999/9223372036854775808",
            "bytes 100-999/1000, bytes 1000-1999/2000",
        ).forEach { assertFalse(it, isValidModelContentRange(it, 100, 1000)) }
    }

    @Test fun rejectsInvalidBounds() {
        assertFalse(isValidModelContentRange("bytes 0-999/1000", -1, 1000))
        assertFalse(isValidModelContentRange("bytes 0-999/1000", 1000, 1000))
        assertFalse(isValidModelContentRange("bytes 0-0/0", 0, 0))
    }
}

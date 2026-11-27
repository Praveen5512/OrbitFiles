package com.orbitfiles.app.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class ConflictNameResolverTest {

    @Test
    fun `generates incremented conflict-safe names preserving simple and compound extensions`() {
        assertEquals(
            "invoice.pdf",
            ConflictNameResolver.resolveNonCollidingName("invoice.pdf", emptySet())
        )
        assertEquals(
            "invoice (1).pdf",
            ConflictNameResolver.resolveNonCollidingName("invoice.pdf", setOf("INVOICE.PDF"))
        )
        assertEquals(
            "invoice (2).pdf",
            ConflictNameResolver.resolveNonCollidingName("invoice.pdf", setOf("invoice.pdf", "invoice (1).pdf"))
        )
        assertEquals(
            "backup (1).tar.gz",
            ConflictNameResolver.resolveNonCollidingName("backup.tar.gz", setOf("backup.tar.gz"))
        )
        assertEquals(
            "README (1)",
            ConflictNameResolver.resolveNonCollidingName("README", setOf("README"))
        )
    }
}

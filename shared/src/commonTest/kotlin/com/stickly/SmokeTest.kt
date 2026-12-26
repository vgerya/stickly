package com.stickly
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest
class SmokeTest { @Test fun ok() = runTest { assertEquals(2, 1 + 1) } }

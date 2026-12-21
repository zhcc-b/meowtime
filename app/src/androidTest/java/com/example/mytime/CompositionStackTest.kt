package com.example.mytime

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.currentComposer
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Test

class CompositionStackTest {
    @Test
    fun repeatedRootCompositionReleasesProviderEntries() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val parent = Recomposer(Dispatchers.Main)
            val composition = Composition(object : AbstractApplier<Unit>(Unit) {
                override fun insertTopDown(index: Int, instance: Unit) = Unit
                override fun insertBottomUp(index: Int, instance: Unit) = Unit
                override fun remove(index: Int, count: Int) = Unit
                override fun move(from: Int, to: Int, count: Int) = Unit
                override fun onClear() = Unit
            }, parent)
            try {
                lateinit var composer: Any
                repeat(2048) { index ->
                    composition.setContent {
                        if (index == 0) composer = currentComposer
                    }
                }
                // Debug-only inspection of the exact stack from the MIX 2 OOM.
                val stack = composer.javaClass.getDeclaredField("providersInvalidStack")
                    .apply { isAccessible = true }.get(composer)
                val depth = stack.javaClass.getDeclaredField("tos")
                    .apply { isAccessible = true }.getInt(stack)
                assertEquals(0, depth)
            } finally {
                composition.dispose()
                parent.cancel()
            }
        }
    }
}

package com.example.mytime

import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.mytime.ui.HwuiCounterProbe
import com.example.mytime.ui.DiagnosticLogger
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Opt-in real GPU load; duration and primitive count are runner arguments. */
@RunWith(AndroidJUnit4::class)
class HwuiStressTest {
    @Test fun reproduceCounterWrapWhenExplicitlyRequested() {
        val args = InstrumentationRegistry.getArguments()
        org.junit.Assume.assumeTrue(args.getString("forceCounterWrap") == "true")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.uiAutomation.executeShellCommand("am start -W -n com.example.mytime/.MainActivity --ez prototype_legacy_hwui false")
            .use { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes() }
        val address = checkNotNull(HwuiCounterProbe.verifiedCounterAddress)
        val before = checkNotNull(HwuiCounterProbe.read())
        android.util.Log.w("MeowCounterInjection", "Intentional test-only wrap injection; before=" + before)
        // Only this opt-in test APK can write. Put the verified process-local counter
        // near its limit, then let ordinary UI rendering cross the boundary.
        java.io.RandomAccessFile("/proc/self/mem", "rw").use { memory ->
            memory.seek(address)
            memory.writeInt(Integer.reverseBytes(0xfffffc00L.toInt()))
        }
        Thread.sleep(15000)
        org.junit.Assert.fail("Expected the system renderer to abort after counter wrap")
    }

    @Test fun legacyBackendSurvivesTheSameCounterBoundary() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.uiAutomation.executeShellCommand(
            "am start -W -n com.example.mytime/.MainActivity --ez prototype_legacy_hwui true")
            .use { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes() }
        Thread.sleep(2000)
        assertTrue("Legacy renderer must leave the Skia counter idle", HwuiCounterProbe.read() == 0L)
        val address = checkNotNull(HwuiCounterProbe.verifiedCounterAddress)
        val boundary = 0xfffffc00L
        try {
            java.io.RandomAccessFile("/proc/self/mem", "rw").use { memory ->
                memory.seek(address)
                memory.writeInt(Integer.reverseBytes(boundary.toInt()))
            }
            Thread.sleep(15000)
            assertTrue("Legacy rendering must bypass the counter at its failure boundary",
                HwuiCounterProbe.read() == boundary)
            android.util.Log.i("MeowLegacyBoundary", "Survived 15 seconds at counter=" + boundary)
        } finally {
            java.io.RandomAccessFile("/proc/self/mem", "rw").use { memory ->
                memory.seek(address)
                memory.writeInt(0)
            }
        }
    }

    @Test fun measureClockCounterWithSelectedWeatherBackend() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val application = instrumentation.targetContext
        val isolated = InstrumentationRegistry.getArguments().getString("isolatedWeather") == "true"
        val intent = android.content.Intent(application, MainActivity::class.java)
            .putExtra("prototype_isolated_weather", isolated)
            .putExtra("prototype_legacy_hwui", false)
        instrumentation.uiAutomation.executeShellCommand("am start -W -n com.example.mytime/.MainActivity --ez prototype_legacy_hwui false")
            .use { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes() }
        ActivityScenario.launch<MainActivity>(intent).use {
            Thread.sleep(3000)
            val before = checkNotNull(HwuiCounterProbe.read())
            val start = android.os.SystemClock.elapsedRealtime()
            Thread.sleep(20000)
            val after = checkNotNull(HwuiCounterProbe.read())
            val elapsed = android.os.SystemClock.elapsedRealtime() - start
            val result = "isolated=" + isolated + "; before=" + before + "; after=" + after +
                "; elapsedMs=" + elapsed + "; opsPerSecond=" + ((after - before) * 1000.0 / elapsed)
            DiagnosticLogger.log("BACKEND_COUNTER", result)
            android.util.Log.i("MeowBackendCounter", result)
            assertTrue("Clock rendering must advance the verified counter", after > before)
        }
    }

    @Test fun measureActualGpuCounterUnderLoad() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        val seconds = (args.getString("stressSeconds")?.toIntOrNull() ?: 15).coerceIn(1, 600)
        val primitives = (args.getString("stressPrimitives")?.toIntOrNull() ?: 5000).coerceIn(1, 100000)
        instrumentation.uiAutomation.executeShellCommand("am start -W -n com.example.mytime/.MainActivity --ez prototype_legacy_hwui false")
            .use { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes() }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var load: View
            var before: Long? = null
            scenario.onActivity { activity ->
                before = HwuiCounterProbe.read()
                load = object : View(activity) {
                    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                    override fun onDraw(canvas: Canvas) {
                        repeat(primitives) { index ->
                            paint.color = 0x404080ff + (index and 255)
                            canvas.drawCircle((index * 37 % width.coerceAtLeast(1)).toFloat(),
                                (index * 71 % height.coerceAtLeast(1)).toFloat(), 2f, paint)
                        }
                        postInvalidateOnAnimation()
                    }
                }
                activity.addContentView(load, android.view.ViewGroup.LayoutParams(-1, -1))
            }
            try {
                repeat(seconds) { second ->
                    Thread.sleep(1000)
                    scenario.onActivity {
                        DiagnosticLogger.log("GPU_STRESS", "second=" + second +
                            "; primitives=" + primitives + "; counter=" + HwuiCounterProbe.read())
                    }
                }
                scenario.onActivity {
                    val after = HwuiCounterProbe.read()
                    assertTrue("Verified firmware counter must be readable", before != null && after != null)
                    assertTrue("GPU stress must advance the actual counter", after!! > before!!)
                }
            } finally {
                scenario.onActivity { (load.parent as? android.view.ViewGroup)?.removeView(load) }
            }
        }
    }
}

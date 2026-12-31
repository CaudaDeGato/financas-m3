package com.experimentoslcs.financas.basededados

import android.content.Context
import android.os.Looper
import android.provider.Settings
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.MotionDurationScale
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import kotlinx.coroutines.currentCoroutineContext
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** As telas de verdade (sem o relógio dos testes de tela) seguem o interruptor e a configuração do Android. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VelocidadeTest {
    @Test
    fun telasSeguemOInterruptor() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        if (!WorkManager.isInitialized()) WorkManager.initialize(ctx, Configuration.Builder().build())
        val atv = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        var escala: MotionDurationScale? = null
        atv.setContent { LaunchedEffect(Unit) { escala = currentCoroutineContext()[MotionDurationScale] } }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1f, escala!!.scaleFactor)
        App.trocarAnimar(atv, false)
        assertEquals(0f, escala!!.scaleFactor)
        App.trocarAnimar(atv, true)
        Settings.Global.putFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        assertEquals("Remover animações, do Android", 0f, escala!!.scaleFactor)
    }
}

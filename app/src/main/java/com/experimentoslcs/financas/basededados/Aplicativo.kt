package com.experimentoslcs.financas.basededados

import android.app.Application
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.platform.WindowRecomposerPolicy
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer

/** Faz todas as telas seguirem a [Velocidade], até as animações que são do próprio Compose (folhas, interruptores). */
class Aplicativo : Application() {
    @OptIn(InternalComposeUiApi::class, ExperimentalComposeUiApi::class)
    override fun onCreate() {
        super.onCreate()
        App.iniciar(this)
        WindowRecomposerPolicy.setFactory { it.createLifecycleAwareWindowRecomposer(Velocidade) }
    }
}

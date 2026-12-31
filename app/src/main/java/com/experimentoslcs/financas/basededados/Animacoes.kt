@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.experimentoslcs.financas.basededados

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import kotlin.math.sign
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

// Animações com as molas do Material 3 Expressive (MotionScheme.expressive, em Ui.kt). O Android as desliga
// sozinho em Configurações › Acessibilidade › Remover animações.

/** A velocidade de todas as animações do app: a do Android ou, com elas desligadas nos Ajustes, zero (tudo muda na hora). */
object Velocidade : MotionDurationScale {
    override val scaleFactor: Float get() = if (App.animar) App.velocidadeDoAndroid() else 0f
}

/** O ritmo das animações. */
object Ritmo {
    /** O que muda de lugar: telas, meses e abas entrando. */
    @Composable
    fun <T> lugar(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.defaultSpatialSpec()
    /** Cores e transparência. */
    @Composable
    fun <T> cor(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.defaultEffectsSpec()
    /** Gráficos e barras: uma mola mais lenta, sem passar do valor. */
    val grafico: FiniteAnimationSpec<Float> = spring(Spring.DampingRatioNoBouncy, 90f, 0.001f)
}

/** Aparece subindo um pouco ao abrir; quando [valor] muda, entra do lado para onde se foi (mês seguinte, aba à direita). */
@Composable
fun <T : Comparable<T>> Modifier.deslizando(valor: T, aoAbrir: Boolean = false): Modifier {
    val ultimo = remember { mutableListOf<T>() }
    val sentido = remember(valor) {
        val s = ultimo.firstOrNull()?.let { valor.compareTo(it).sign }
        ultimo.clear()
        ultimo.add(valor)
        s
    }
    val parada = !App.animar || (sentido == null && !aoAbrir)
    val p = remember(valor) { Animatable(if (parada) 1f else 0f) }
    val ritmo = Ritmo.lugar<Float>()
    LaunchedEffect(p) { p.animateTo(1f, ritmo) }
    return graphicsLayer {
        val falta = 1f - p.value
        alpha = p.value.coerceIn(0f, 1f)
        if (sentido == null) translationY = falta * 16.dp.toPx() else translationX = falta * sentido * 32.dp.toPx()
    }
}

/** Os gráficos que já se animaram desde que o app abriu: cada um só se anima na primeira vez em que aparece. */
object Vistos {
    private val lugares = mutableSetOf<String>()
    operator fun contains(lugar: String) = lugar in lugares
    fun marcar(lugar: String) { lugares += lugar }
    fun esquecer() = lugares.clear()
}

/** Onde o gráfico está (tela, mês, seção): é o que diz se ele já apareceu. */
private val LocalLugar = compositionLocalOf { "" }

@Composable
fun Lugar(nome: Any, conteudo: @Composable () -> Unit) =
    CompositionLocalProvider(LocalLugar provides "${LocalLugar.current}/$nome", content = conteudo)

/** De 0 a 1 na primeira vez em que o gráfico aparece na tela; depois, sempre 1. O [modifier] vai no gráfico. */
class Crescimento(private val estado: State<Float>, val modifier: Modifier) {
    val parte: Float get() = estado.value
}

/** [qual] separa os gráficos de um mesmo [Lugar]. */
@Composable
fun crescer(qual: Any = ""): Crescimento {
    val lugar = "${LocalLugar.current}/$qual"
    val p = remember(lugar) { Animatable(if (App.animar && lugar !in Vistos) 0f else 1f) }
    // Só começa com o gráfico à vista, para não acabar antes de ser visto.
    var aVista by remember(lugar) { mutableStateOf(p.value == 1f) }
    LaunchedEffect(p, aVista) {
        if (aVista && p.value < 1f) {
            Vistos.marcar(lugar)
            p.animateTo(1f, Ritmo.grafico)
        }
    }
    return Crescimento(
        p.asState(), if (aVista) Modifier else Modifier.onGloballyPositioned { if (it.boundsInWindow().height > it.size.height / 4f) aVista = true }
    )
}

/** A barra dividida em partes se abre da esquerda para a direita. */
@Composable
fun Modifier.abrindo(qual: Any = ""): Modifier {
    val c = crescer(qual)
    return then(c.modifier).drawWithContent { clipRect(right = size.width * c.parte) { this@drawWithContent.drawContent() } }
}

/** A parte cheia de uma barra. */
@Composable
fun Modifier.enchendo(fracao: Double, c: Color, qual: Any = ""): Modifier {
    val cheia = crescer(qual)
    val alvo = if (fracao > 0) fracao.coerceIn(0.03, 1.0).toFloat() else 0f
    return then(cheia.modifier).drawBehind {
        val f = alvo * cheia.parte
        if (f > 0f) drawRoundRect(c, size = Size(size.width * f, size.height), cornerRadius = CornerRadius(size.height / 2))
    }
}

/** O valor andando do anterior até o novo, quando muda. */
@Composable
fun contando(valor: Long): Long {
    val de = remember { longArrayOf(valor, valor) }
    val p = remember(valor) {
        de[0] = de[1]
        Animatable(if (de[0] == valor || !App.animar) 1f else 0f)
    }
    LaunchedEffect(p) { p.animateTo(1f, Ritmo.grafico) }
    val agora = if (p.value >= 1f) valor else de[0] + ((valor - de[0]) * p.value.toDouble()).toLong()
    de[1] = agora
    return agora
}

/** Quantos itens de uma lista longa já mostrar: os primeiros na hora e o resto nos quadros seguintes, sem travar a tela. */
@Composable
fun aosPoucos(total: Int, tudo: Boolean): Int {
    var quantos by remember { mutableIntStateOf(if (tudo) Int.MAX_VALUE else 8) }
    LaunchedEffect(total) {
        while (quantos < total) {
            withFrameNanos { }
            quantos += 8
        }
    }
    return minOf(total, quantos)
}

// ---------- Folhas ----------

/** Avisa a folha que ela vai fechar e espera ela descer. */
class Saida(val saindo: Boolean, val aoSair: () -> Unit)

val LocalSaida = compositionLocalOf<Saida?> { null }

private class Guardada<T> {
    var valor: T? = null
    var aberta = false
    var vez = 0
}

/** Mostra a folha de [valor] enquanto ele não é null; depois, só tira da tela quando ela termina de descer. */
@Composable
fun <T : Any> Enquanto(valor: T?, conteudo: @Composable (T) -> Unit) {
    val g = remember { Guardada<T>() }
    var saidas by remember { mutableIntStateOf(0) }
    if (valor != null) {
        // Cada abertura começa do zero, mesmo que a anterior ainda esteja descendo.
        if (!g.aberta) g.vez++
        g.valor = valor
    }
    g.aberta = valor != null
    val mostrado = g.valor.takeIf { saidas >= 0 } ?: return
    val vez = g.vez
    key(vez) {
        val saida = Saida(valor == null) {
            if (g.vez == vez) {
                g.valor = null
                saidas++
            }
        }
        CompositionLocalProvider(LocalSaida provides saida) { conteudo(mostrado) }
    }
}

@Composable
fun Enquanto(aberta: Boolean, conteudo: @Composable () -> Unit) = Enquanto(if (aberta) Unit else null) { conteudo() }

/** Dentro da folha: desce quando quem abriu fecha. Enquanto desce, os toques não valem (nada é salvo duas vezes). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Modifier.descendoAoSair(folha: SheetState): Modifier {
    val saida = LocalSaida.current
    val saindo = saida?.saindo == true
    LaunchedEffect(saindo) {
        if (!saindo) return@LaunchedEffect
        try {
            withTimeoutOrNull(1000) { folha.hide() }
        } finally {
            saida?.aoSair?.invoke()
        }
    }
    return if (!saindo) this else pointerInput(Unit) {
        awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
    }
}

// ---------- Tema ----------

/** Faz uma mudança de tema ou cor com a tela antiga sumindo aos poucos por cima da nova. */
val LocalTrocaSuave = staticCompositionLocalOf<(() -> Unit) -> Unit> { { it() } }

@Composable
fun TrocaSuave(conteudo: @Composable () -> Unit) {
    val camada = rememberGraphicsLayer()
    val escopo = rememberCoroutineScope()
    var fotografar by remember { mutableStateOf(false) }
    var foto by remember { mutableStateOf<ImageBitmap?>(null) }
    val alfa = remember { Animatable(0f) }
    val trocar = remember {
        { mudar: () -> Unit ->
            if (!App.animar) mudar() else escopo.launch {
                var mudou = false
                try {
                    // Sem a foto (celular lento, falta de memória), a cor troca de uma vez.
                    val f = withTimeoutOrNull(200) {
                        runCatching {
                            fotografar = true
                            withFrameNanos { }
                            withFrameNanos { }
                            camada.toImageBitmap()
                        }.getOrNull()
                    }
                    fotografar = false
                    if (f != null) {
                        alfa.snapTo(1f)
                        foto = f
                    }
                    mudou = true
                    mudar()
                    if (f != null) alfa.animateTo(0f, tween(350))
                } finally {
                    // Mesmo interrompida, a escolha vale e a foto não fica presa na tela.
                    if (!mudou) mudar()
                    fotografar = false
                    foto = null
                }
            }
            Unit
        }
    }
    Box(
        Modifier.drawWithContent {
            if (fotografar) {
                camada.record { this@drawWithContent.drawContent() }
            }
            drawContent()
            foto?.let { drawImage(it, alpha = alfa.value) }
        }
    ) { CompositionLocalProvider(LocalTrocaSuave provides trocar, content = conteudo) }
}

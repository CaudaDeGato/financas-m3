@file:OptIn(ExperimentalTextApi::class, ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.experimentoslcs.financas.basededados

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.animateColorAsState
import android.content.Context
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import java.time.YearMonth

// Interface em Material 3 Expressive. As cores vêm do esquema da cor de destaque
// (Esquemas.kt); só gasto, ganho, categorias e formas de pagamento têm cor própria.

// ---------- Cores ----------

/** Fundo das telas; os cartões e as listas ficam um tom acima dele. */
val Fundo: Color @Composable get() = if (App.escuro) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainer
val Cartao: Color @Composable get() = if (App.escuro) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceContainerLowest
/** Um tom acima do cartão, para o que fica dentro dele. */
val Dentro: Color @Composable get() = if (App.escuro) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainer
val Suave: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

/** A cor de destaque em textos: nos fundos claros, um tom mais escuro que a dos botões. */
val DestaqueTexto: Color @Composable get() = if (App.escuro) MaterialTheme.colorScheme.primary else App.destaque.textoNoClaro

val CorGasto = Color(0xFFE5484D)
val CorGanho = Color(0xFF12B76A)

val CorInvestimento = Color(0xFF7B1E57)
/** Perto do teto. */
val CorAtencao = Color(0xFFE09B00)

fun corTipo(tipo: String): Color = when (tipo) {
    "gasto" -> CorGasto
    "ganho" -> CorGanho
    else -> CorInvestimento
}

/** Cor cheia que leva texto branco por cima (seletor do tipo). */
fun corTipoForte(tipo: String): Color = when (tipo) {
    "gasto" -> Color(0xFFC4343A)
    "ganho" -> Color(0xFF0B7A48)
    else -> CorInvestimento
}

/** A cor em versão legível como texto sobre fundos claros (tema claro) ou escuros (tema escuro). */
fun comoTexto(c: Color): Color {
    var r = c
    if (App.escuro) while (r.luminance() < 0.32f) r = lerp(r, Color.White, 0.12f)
    else while (r.luminance() > 0.15f) r = lerp(r, Color.Black, 0.1f)
    return r
}

/** Cor de uma fatia ou barra: no escuro, as muito escuras clareiam para não sumir no fundo. */
fun noGrafico(c: Color): Color {
    var r = c
    if (App.escuro) while (r.luminance() < 0.1f) r = lerp(r, Color.White, 0.08f)
    return r
}

/** Fundo suave da cor, para ícones e destaques. */
@Composable
fun comoFundo(c: Color): Color = (if (App.escuro) comoTexto(c) else c).copy(alpha = if (App.escuro) 0.22f else 0.16f).compositeOver(Cartao)

/** Texto que fica legível em cima da cor cheia. */
fun sobre(c: Color): Color = if (c.luminance() > 0.36f) Color(0xFF1C1B1F) else Color.White

/** Verde de coisa boa e vermelho de coisa ruim: não mudam com o destaque. */
val CorBoa: Color get() = comoTexto(CorGanho)
val CorRuim: Color get() = comoTexto(CorGasto)

// ---------- Avisos (snackbar) ----------

object Avisos {
    val host = SnackbarHostState()
    val fila = Channel<String>(Channel.BUFFERED)
}

fun aviso(ctx: Context, msg: String) {
    if (Avisos.fila.trySend(msg).isFailure) avisoPorCima(ctx, msg)
}

/** Para avisar com uma folha aberta, que cobriria o snackbar. */
fun avisoPorCima(ctx: Context, msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()

/** Mostra os avisos da fila; um aviso novo substitui o que está na tela. */
@Composable
fun MostrarAvisos() {
    LaunchedEffect(Unit) {
        for (msg in Avisos.fila) {
            Avisos.host.currentSnackbarData?.dismiss()
            launch { Avisos.host.showSnackbar(msg, withDismissAction = true, duration = SnackbarDuration.Short) }
        }
    }
}

// ---------- Tema ----------

private fun fonte(peso: Int) = Font(
    R.font.roboto, weight = FontWeight(peso), variationSettings = FontVariation.Settings(FontVariation.weight(peso))
)

// Embutida, para o app ter a mesma cara em qualquer celular, seja qual for a fonte do sistema.
private val Roboto = FontFamily(fonte(400), fonte(500), fonte(600), fonte(700), fonte(800))

private val tipografia = Typography(fontFamily = Roboto).let { t ->
    fun forte(s: TextStyle, peso: Int) = s.copy(fontWeight = FontWeight(peso))
    t.copy(
        displayMediumEmphasized = forte(t.displayMediumEmphasized, 800),
        displaySmallEmphasized = forte(t.displaySmallEmphasized, 800),
        headlineMediumEmphasized = forte(t.headlineMediumEmphasized, 700),
        titleLargeEmphasized = forte(t.titleLargeEmphasized, 700),
        titleMediumEmphasized = forte(t.titleMediumEmphasized, 700)
    )
}

@Composable
fun Tema(conteudo: @Composable () -> Unit) {
    // Claro ou escuro conforme a escolha nos Ajustes (não segue o modo do celular).
    MaterialExpressiveTheme(
        colorScheme = esquema(App.destaque.nome, App.escuro, App.amoled),
        motionScheme = MotionScheme.expressive(),
        typography = tipografia
    ) {
        Surface(color = Fundo, contentColor = MaterialTheme.colorScheme.onSurface) { TrocaSuave(conteudo) }
    }
}

// ---------- Ícones ----------

@Composable
fun Icone(@DrawableRes id: Int, modifier: Modifier = Modifier, cor: Color = LocalContentColor.current, descricao: String? = null) =
    Icon(painterResource(id), descricao, modifier, cor)

/** Ícone de uma categoria, pelo nome (as criadas pelo usuário caem na etiqueta). */
@DrawableRes
fun iconeCategoria(nome: String): Int {
    val n = semAcento(nome)
    fun tem(vararg p: String) = p.any { n.contains(it) }
    return when {
        tem("aliment", "mercado", "comida", "beneficio") -> R.drawable.ic_alimentacao
        tem("transporte", "carro") -> R.drawable.ic_transporte
        tem("casa", "contas", "moradia") -> R.drawable.ic_casa
        tem("entreten", "lazer") -> R.drawable.ic_entretenimento
        tem("moda", "beleza", "roupa") -> R.drawable.ic_moda
        tem("saude") -> R.drawable.ic_saude
        tem("educa", "estudo") -> R.drawable.ic_educacao
        tem("presente", "doac") -> R.drawable.ic_presentes
        tem("viage") -> R.drawable.ic_viagem
        tem("salario", "trabalho") -> R.drawable.ic_salario
        tem("rendimento", "invest") -> R.drawable.ic_rendimentos
        tem("renda", "extra") -> R.drawable.ic_valor
        tem("reembolso") -> R.drawable.ic_reembolso
        else -> R.drawable.ic_outros
    }
}

/** Ícone dentro de uma forma colorida, para a ponta esquerda das listas. */
@Composable
fun Emblema(
    @DrawableRes icone: Int, c: Color, tam: Dp = 40.dp,
    forma: Shape = MaterialShapes.Cookie9Sided.toShape()
) {
    Box(Modifier.size(tam).clip(forma).background(comoFundo(c)), contentAlignment = Alignment.Center) {
        Icone(icone, Modifier.size(tam * 0.52f), comoTexto(c))
    }
}

/** O mesmo emblema nas cores do tema, para itens sem cor própria (Ajustes). */
@Composable
fun EmblemaTema(@DrawableRes icone: Int, tam: Dp = 40.dp) {
    Box(
        Modifier.size(tam).clip(MaterialShapes.Cookie9Sided.toShape()).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center
    ) { Icone(icone, Modifier.size(tam * 0.52f), MaterialTheme.colorScheme.onPrimaryContainer) }
}

// ---------- Seleção ----------

class Opcao(val chave: String, val rotulo: String, @DrawableRes val icone: Int? = null, val cor: Color? = null)

/** Grupo de botões conectados: a opção escolhida vira pílula cheia. */
@Composable
fun Seletor(opcoes: List<Opcao>, sel: String, modifier: Modifier = Modifier, altura: Dp = 52.dp, aoEscolher: (String) -> Unit) {
    val apertado = opcoes.size > 2
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
        opcoes.forEachIndexed { i, o ->
            val cheia = o.cor ?: MaterialTheme.colorScheme.primary
            ToggleButton(
                checked = o.chave == sel,
                onCheckedChange = { aoEscolher(o.chave) },
                modifier = Modifier.weight(1f).height(altura),
                shapes = when (i) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    opcoes.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                colors = ToggleButtonDefaults.colors(
                    containerColor = Cartao,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    checkedContainerColor = cheia,
                    checkedContentColor = if (o.cor != null) Color.White else MaterialTheme.colorScheme.onPrimary
                ),
                contentPadding = if (apertado) PaddingValues(horizontal = 6.dp) else ButtonDefaults.contentPaddingFor(altura)
            ) {
                if (o.icone != null) {
                    Icone(o.icone, Modifier.size(if (apertado) 18.dp else 20.dp))
                    Spacer(Modifier.width(if (apertado) 5.dp else 8.dp))
                }
                // Com três opções o texto diminui até caber.
                if (apertado) ValorQueCabe(o.rotulo, MaterialTheme.typography.titleMediumEmphasized, minimo = 11.sp)
                else Text(o.rotulo, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1)
            }
        }
    }
}

@Composable
fun SeletorTipo(sel: String, plural: Boolean = false, altura: Dp = 52.dp, aoEscolher: (String) -> Unit) = Seletor(
    listOf(
        Opcao("gasto", if (plural) "Gastos" else "Gasto", R.drawable.ic_gasto, corTipoForte("gasto")),
        Opcao("ganho", if (plural) "Ganhos" else "Ganho", R.drawable.ic_ganho, corTipoForte("ganho")),
        // Sem ícone: o nome por extenso já ocupa o botão.
        Opcao("investimento", if (plural) "Investimentos" else "Investimento", cor = corTipoForte("investimento"))
    ), sel, altura = altura, aoEscolher = aoEscolher
)

/** Opção pequena; com cor própria, a escolhida fica cheia dela. [semIcone]: só o texto, e menor, para telas pequenas. */
@Composable
fun Ficha(texto: String, sel: Boolean, c: Color? = null, @DrawableRes icone: Int? = null, folga: Dp = 10.dp, semIcone: Boolean = false, aoTocar: () -> Unit) {
    val cheia = c ?: MaterialTheme.colorScheme.primary
    val tinta = if (c != null) sobre(c) else MaterialTheme.colorScheme.onPrimary
    // Ao escolher, a cor enche a opção e os cantos se arredondam.
    val corFundo by animateColorAsState(if (sel) cheia else Dentro, Ritmo.cor(), label = "opção")
    val canto by animateDpAsState(if (sel) 24.dp else 12.dp, Ritmo.lugar(), label = "cantos")
    FilterChip(
        selected = sel, onClick = aoTocar,
        label = {
            Text(texto, Modifier.padding(vertical = folga), style = if (semIcone) MaterialTheme.typography.labelMedium else LocalTextStyle.current)
        },
        leadingIcon = if (semIcone) null else {
            {
                when {
                    sel -> Icone(R.drawable.ic_ok, Modifier.size(18.dp))
                    icone != null -> Icone(icone, Modifier.size(18.dp))
                    c != null -> Ponto(noGrafico(c), 12.dp)
                }
            }
        },
        shape = RoundedCornerShape(canto.coerceAtLeast(0.dp)),
        border = null,
        // Mais estreita na tela pequena, para as formas de pagamento caberem em duas linhas.
        contentPadding = if (semIcone) PaddingValues(horizontal = 3.dp) else FilterChipDefaults.ContentPadding,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = corFundo, labelColor = MaterialTheme.colorScheme.onSurface, iconColor = Suave,
            selectedContainerColor = corFundo, selectedLabelColor = tinta, selectedLeadingIconColor = tinta
        )
    )
}

@Composable
fun Ponto(c: Color, tam: Dp = 10.dp) = Box(Modifier.size(tam).background(c, CircleShape))

/** Mês com setas para o anterior e o seguinte, que passam de um ano para o outro; tocar no nome abre os 12 meses. */
@Composable
fun NavegaMes(mes: YearMonth, aoMudar: (YearMonth) -> Unit, aoAbrir: () -> Unit) {
    val anos = anosDoApp()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        val lado = Modifier.size(width = 48.dp, height = 52.dp)
        FilledTonalIconButton(
            { aoMudar(mes.minusMonths(1)) }, lado, enabled = mes > YearMonth.of(anos.first, 1), shape = MaterialTheme.shapes.large
        ) { Icone(R.drawable.ic_anterior, descricao = "Mês anterior") }
        FilledTonalButton(aoAbrir, ButtonDefaults.shapes(), Modifier.weight(1f).height(52.dp)) {
            Text(nomeMes(mes), Modifier.deslizando(mes), style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1)
            Spacer(Modifier.width(4.dp))
            Icone(R.drawable.ic_abrir, Modifier.size(20.dp))
        }
        FilledTonalIconButton(
            { aoMudar(mes.plusMonths(1)) }, lado, enabled = mes < YearMonth.of(anos.last, 12), shape = MaterialTheme.shapes.large
        ) { Icone(R.drawable.ic_proximo, descricao = "Próximo mês") }
    }
}

// ---------- Listas ----------

/** Formas de um item na lista segmentada (cantos grandes só nas pontas). */
@Composable
fun formasDaLista(i: Int, total: Int): ListItemShapes = ListItemDefaults.segmentedShapes(i, total)

@Composable
fun coresDaLista(fundo: Color = Cartao): ListItemColors = ListItemDefaults.segmentedColors(
    containerColor = fundo,
    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
    selectedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    selectedLeadingContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    selectedTrailingContentColor = MaterialTheme.colorScheme.onPrimaryContainer
)

/** Lista segmentada: itens separados por um vão pequeno, no lugar de linhas divisórias. */
@Composable
fun Lista(modifier: Modifier = Modifier, conteudo: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap), content = conteudo)

/** Um item da lista segmentada; sem [aoTocar], é só leitura. */
@Composable
fun ItemLista(
    titulo: String, i: Int, total: Int,
    sub: String? = null,
    fundo: Color = Cartao,
    c: Color = Color.Unspecified,
    linhas: Int = 1,
    chip: String? = null,
    esquerda: @Composable (() -> Unit)? = null,
    direita: @Composable (() -> Unit)? = null,
    aoTocar: (() -> Unit)? = null
) {
    val apoio: @Composable (() -> Unit)? = if (sub == null && chip == null) null else {
        {
            Column {
                if (chip != null) Chip(chip, Modifier.padding(vertical = 4.dp))
                if (sub != null) Text(sub, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    val nome: @Composable () -> Unit = {
        Text(titulo, color = c, style = MaterialTheme.typography.titleMedium, maxLines = linhas, overflow = TextOverflow.Ellipsis)
    }
    val formas = formasDaLista(i, total)
    val cores = coresDaLista(fundo)
    if (aoTocar == null) SegmentedListItem(
        shapes = formas, colors = cores, leadingContent = esquerda, trailingContent = direita,
        supportingContent = apoio, verticalAlignment = Alignment.CenterVertically, content = nome
    ) else SegmentedListItem(
        onClick = aoTocar, shapes = formas, colors = cores, leadingContent = esquerda, trailingContent = direita,
        supportingContent = apoio, verticalAlignment = Alignment.CenterVertically, content = nome
    )
}

/** Etiqueta pequena, cheia na cor de destaque. */
@Composable
fun Chip(texto: String, modifier: Modifier = Modifier) = Surface(
    modifier, shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary
) {
    Text(
        texto, Modifier.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLarge,
        maxLines = 2, overflow = TextOverflow.Ellipsis
    )
}

/** Um item de escolha dentro de uma folha; o escolhido fica na cor do tema, com ✓. */
@Composable
fun ItemEscolha(texto: String, sel: Boolean, i: Int, total: Int, aoTocar: () -> Unit) {
    SegmentedListItem(
        selected = sel, onClick = aoTocar, shapes = formasDaLista(i, total), colors = coresDaLista(),
        trailingContent = if (sel) ({ Icone(R.drawable.ic_ok) }) else null
    ) { Text(texto, style = if (sel) MaterialTheme.typography.titleMediumEmphasized else MaterialTheme.typography.bodyLarge) }
}

@Composable
fun Seta() = Icone(R.drawable.ic_proximo, cor = Suave)

/** Título de um grupo de itens. */
@Composable
fun TituloGrupo(texto: String, c: Color = DestaqueTexto) = Text(
    texto, style = MaterialTheme.typography.titleMediumEmphasized, color = c,
    modifier = Modifier.padding(start = 8.dp, top = 24.dp, bottom = 10.dp)
)

// ---------- Cartões ----------

@Composable
fun CartaoM3(
    modifier: Modifier = Modifier, fundo: Color = Cartao, interno: PaddingValues = PaddingValues(18.dp),
    conteudo: @Composable ColumnScope.() -> Unit
) = Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = fundo) {
    Column(Modifier.animateContentSize().padding(interno), content = conteudo)
}

/** Cartão de um indicador, com título. */
@Composable
fun Secao(titulo: String, sub: String? = null, conteudo: @Composable ColumnScope.() -> Unit) {
    CartaoM3(Modifier.padding(bottom = 12.dp)) {
        Text(titulo, style = MaterialTheme.typography.titleLargeEmphasized)
        if (sub != null) Text(sub, style = MaterialTheme.typography.bodyMedium, color = Suave, modifier = Modifier.padding(top = 2.dp))
        Spacer(Modifier.height(14.dp))
        Lugar(titulo) { conteudo() }
    }
}

/** Valor grande com rótulo: o destaque da tela. */
@Composable
fun Destacado(rotulo: String, valor: Long, fundo: Color, tinta: Color, sub: String? = null, modifier: Modifier = Modifier) {
    val cheia by animateColorAsState(fundo, Ritmo.cor(), label = "destacado")
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLargeIncreased, color = cheia, contentColor = tinta) {
        Column(Modifier.padding(horizontal = 24.dp, vertical = 22.dp)) {
            Text(rotulo, style = MaterialTheme.typography.titleMedium)
            ValorQueCabe(Dinheiro.txt(contando(valor)), MaterialTheme.typography.displayMediumEmphasized, Modifier.padding(top = 2.dp))
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/** Texto de uma linha que diminui até caber na largura (valores grandes). */
@Composable
fun ValorQueCabe(
    texto: String, estilo: TextStyle, modifier: Modifier = Modifier, c: Color = LocalContentColor.current, minimo: TextUnit = 14.sp
) {
    BasicText(
        texto, modifier, style = estilo.copy(color = c), maxLines = 1,
        autoSize = TextAutoSize.StepBased(
            minFontSize = minimo,
            maxFontSize = estilo.fontSize
        )
    )
}

/** Indicador pequeno: rótulo e valor num bloco tonal. */
@Composable
fun Kpi(
    rotulo: String, valor: String, modifier: Modifier = Modifier, c: Color? = null, @DrawableRes icone: Int? = null,
    fundo: Color = Dentro, corRotulo: Color = Suave
) {
    Surface(modifier, shape = MaterialTheme.shapes.largeIncreased, color = fundo) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icone != null) {
                    Icone(icone, Modifier.size(18.dp), c ?: Suave)
                    Spacer(Modifier.width(6.dp))
                }
                Text(rotulo, style = MaterialTheme.typography.labelLarge, color = corRotulo)
            }
            ValorQueCabe(
                valor, MaterialTheme.typography.titleLargeEmphasized, Modifier.padding(top = 4.dp),
                c ?: MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

/** Um aviso pequeno dentro do [CartaoSaldo]. Com [aoTocar], mostra o lápis. */
class AvisoSaldo(val texto: String, @DrawableRes val icone: Int, val aoTocar: (() -> Unit)? = null)

/** O saldo num número só, na cor de destaque (vermelho se negativo), com o que já está somado nele. */
@Composable
fun CartaoSaldo(rotulo: String, valor: Long, avisos: List<AvisoSaldo>) {
    val tema = MaterialTheme.colorScheme
    val fundo by animateColorAsState(if (valor < 0) tema.errorContainer else tema.primaryContainer, Ritmo.cor(), label = "saldo")
    val tinta = if (valor < 0) tema.onErrorContainer else tema.onPrimaryContainer
    Surface(
        Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.largeIncreased,
        color = fundo, contentColor = tinta
    ) {
        Column(Modifier.padding(vertical = 14.dp)) {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icone(R.drawable.ic_valor, Modifier.size(18.dp), tinta)
                Text(rotulo, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelLarge)
            }
            ValorQueCabe(Dinheiro.txt(contando(valor)), MaterialTheme.typography.titleLargeEmphasized, Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp), tinta)
            if (avisos.isNotEmpty()) HorizontalDivider(Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 4.dp), color = tinta.copy(alpha = 0.2f))
            avisos.forEach { a ->
                Row(
                    Modifier.fillMaxWidth().then(if (a.aoTocar != null) Modifier.clickable(onClick = a.aoTocar) else Modifier)
                        .padding(horizontal = 16.dp, vertical = if (a.aoTocar != null) 8.dp else 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icone(a.icone, Modifier.size(16.dp), tinta)
                    Text(a.texto, Modifier.weight(1f).padding(horizontal = 6.dp), style = MaterialTheme.typography.bodyMedium)
                    if (a.aoTocar != null) Icone(R.drawable.ic_editar, Modifier.size(16.dp), tinta, "Mudar o saldo de 01/01")
                }
            }
        }
    }
}

@Composable
fun Vazio(texto: String) = Text(
    texto, style = MaterialTheme.typography.bodyMedium, color = Suave, textAlign = TextAlign.Center,
    modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(Dentro).padding(vertical = 20.dp, horizontal = 16.dp)
)

/** Faixa de aviso, com ação opcional. */
@Composable
fun Alerta(texto: String, acao: String? = null, aoAcao: () -> Unit = {}) {
    Surface(
        Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.largeIncreased,
        color = MaterialTheme.colorScheme.tertiaryContainer, contentColor = MaterialTheme.colorScheme.onTertiaryContainer
    ) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icone(R.drawable.ic_aviso, Modifier.size(22.dp))
            Text(texto, Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
            if (acao != null) TextButton(aoAcao) { Text(acao, color = MaterialTheme.colorScheme.onTertiaryContainer) }
        }
    }
}

// ---------- Botões e campos ----------

enum class Estilo { Principal, Tonal, Texto, Perigo }

/** Botão de largura cheia; ao apertar, os cantos mudam de forma. */
@Composable
fun Botao(
    texto: String, modifier: Modifier = Modifier, estilo: Estilo = Estilo.Principal,
    @DrawableRes icone: Int? = null, ativo: Boolean = true, aoTocar: () -> Unit
) {
    val altura = ButtonDefaults.MediumContainerHeight
    val m = modifier.fillMaxWidth().heightIn(min = altura)
    val formas = ButtonDefaults.shapesFor(altura)
    val dentro: @Composable RowScope.() -> Unit = {
        if (icone != null) {
            Icone(icone, Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(texto, style = MaterialTheme.typography.titleMediumEmphasized, textAlign = TextAlign.Center)
    }
    when (estilo) {
        Estilo.Principal -> Button(aoTocar, formas, m, enabled = ativo, content = dentro)
        Estilo.Tonal -> FilledTonalButton(aoTocar, formas, m, enabled = ativo, content = dentro)
        Estilo.Texto -> TextButton(
            aoTocar, formas, m, enabled = ativo, content = dentro, colors = ButtonDefaults.textButtonColors(contentColor = DestaqueTexto)
        )
        Estilo.Perigo -> Button(
            aoTocar, formas, m, enabled = ativo, content = dentro,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer
            )
        )
    }
}

@Composable
fun CampoTexto(
    valor: String, aoMudar: (String) -> Unit, rotulo: String, modifier: Modifier = Modifier, dica: String? = null,
    teclado: KeyboardOptions = KeyboardOptions.Default, fundo: Color = Dentro
) = TextField(
    value = valor, onValueChange = aoMudar, modifier = modifier.fillMaxWidth().campoDeTexto(), singleLine = true,
    label = { Text(rotulo) }, placeholder = dica?.let { { Text(it) } }, keyboardOptions = teclado,
    shape = MaterialTheme.shapes.large,
    colors = TextFieldDefaults.colors(
        focusedContainerColor = fundo, unfocusedContainerColor = fundo, focusedLabelColor = DestaqueTexto,
        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent
    )
)

/** O último toque começou num campo de texto? */
private var tocouNumCampo = false

/** Marca os campos em que tocar não fecha o teclado. */
fun Modifier.campoDeTexto() = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        tocouNumCampo = true
    }
}

/**
 * Tocar fora dos campos tira a seleção do campo e fecha o teclado. Vale também para botões e opções,
 * que continuam funcionando no mesmo toque. Arrastar para rolar não fecha.
 */
@Composable
fun Modifier.fechaTecladoAoTocarFora(): Modifier {
    val foco = LocalFocusManager.current
    return pointerInput(foco) {
        awaitEachGesture {
            // No passe inicial a tela vem antes dos campos, que marcam o toque deles em seguida.
            val inicio = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            tocouNumCampo = false
            var arrastou = false
            do {
                val evento = awaitPointerEvent(PointerEventPass.Final)
                if (evento.changes.any { (it.position - inicio.position).getDistance() > viewConfiguration.touchSlop }) arrastou = true
            } while (evento.changes.any { it.pressed })
            // Só ao soltar: se o teclado descesse antes, o botão sairia de baixo do dedo.
            if (!arrastou && !tocouNumCampo) foco.clearFocus()
        }
    }
}

// ---------- Folhas e diálogos ----------

/** Folha que sobe de baixo (listas de escolha e formulários curtos). */
@Composable
fun Folha(aoFechar: () -> Unit, titulo: String, sub: String? = null, conteudo: @Composable ColumnScope.() -> Unit) {
    val folha = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = aoFechar,
        sheetState = folha,
        containerColor = Fundo
    ) {
        Column(
            Modifier.fillMaxWidth().descendoAoSair(folha).fechaTecladoAoTocarFora().imePadding().verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 24.dp)
        ) {
            Text(titulo, style = MaterialTheme.typography.headlineSmallEmphasized, modifier = Modifier.padding(horizontal = 8.dp))
            if (sub != null) Text(sub, color = Suave, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 4.dp))
            Spacer(Modifier.height(16.dp))
            conteudo()
        }
    }
}

/** Os 12 meses de um dos [anos]; com um ano só, não há o que escolher além do mês. */
@Composable
fun FolhaMes(atual: YearMonth, anos: IntRange, aoFechar: () -> Unit, aoEscolher: (YearMonth) -> Unit) {
    var ano by remember { mutableStateOf(atual.year.coerceIn(anos)) }
    Folha(aoFechar, "Escolha o mês", if (anos.first < anos.last) null else "${anos.first}") {
        if (anos.first < anos.last) {
            EscolhaAno(ano, anos) { ano = it }
            Spacer(Modifier.height(12.dp))
        }
        GradeMeses(atual.monthValue.takeIf { ano == atual.year }) {
            aoEscolher(YearMonth.of(ano, it))
            aoFechar()
        }
    }
}

@Composable
fun GradeMeses(sel: Int?, aoEscolher: (Int) -> Unit) = (1..12).chunked(3).forEach { linha ->
    Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        linha.forEach { m ->
            ToggleButton(
                checked = m == sel, onCheckedChange = { aoEscolher(m) },
                modifier = Modifier.weight(1f).height(56.dp), contentPadding = PaddingValues(4.dp),
                colors = ToggleButtonDefaults.colors(containerColor = Cartao, contentColor = MaterialTheme.colorScheme.onSurface)
            ) { Text(MESES[m - 1], maxLines = 1) }
        }
    }
}

/** Pergunta antes de uma ação; em vermelho ([perigo]) quando ela não volta. */
@Composable
fun Confirmar(
    titulo: String, texto: String, acao: String, @DrawableRes icone: Int = R.drawable.ic_aviso,
    perigo: Boolean = true, aoFechar: () -> Unit, aoConfirmar: () -> Unit
) = AlertDialog(
    onDismissRequest = aoFechar,
    icon = { Icone(icone) },
    title = { Text(titulo, textAlign = TextAlign.Center) },
    text = { Text(texto) },
    dismissButton = { TextButton(aoFechar) { Text("Cancelar", color = DestaqueTexto) } },
    confirmButton = {
        Button(
            aoConfirmar,
            colors = if (!perigo) ButtonDefaults.buttonColors()
            else ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError)
        ) { Text(acao) }
    }
)

// ---------- Gráficos ----------

/** Barra de uma meta: quanto do teto já foi (ou quanto do mínimo já chegou). [qual] separa as barras de uma mesma seção. */
@Composable
fun BarraMeta(fracao: Double, c: Color, fundo: Color = Dentro, qual: Any = "") = Box(
    Modifier.fillMaxWidth().height(12.dp).clip(CircleShape).background(fundo).enchendo(fracao, c, qual)
)

/** Rosca com o total no meio e legenda embaixo (nome, valor e %). */
@Composable
fun Rosca(fatias: List<Fatia>, vazio: String, icones: Boolean = false, aoTocar: ((Fatia) -> Unit)? = null) {
    val partes = fatias.filter { it.valor > 0 }
    val total = partes.sumOf { it.valor }
    if (total <= 0L) return Vazio(vazio)
    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
        val anel = crescer()
        Canvas(Modifier.size(196.dp).then(anel.modifier)) {
            val grossura = 24.dp.toPx()
            val lado = size.minDimension - grossura
            // Um vão pequeno separa as fatias; as muito finas ficam só com o traço mínimo, sem mudar a proporção.
            val vao = if (partes.size > 1) 3f else 0f
            var inicio = -90f
            partes.forEach { f ->
                val arco = 360f * f.valor / total * anel.parte
                drawArc(
                    color = noGrafico(cor(f.cor)), startAngle = inicio + vao / 2, sweepAngle = maxOf(arco - vao, 1f), useCenter = false,
                    topLeft = Offset(grossura / 2, grossura / 2), size = Size(lado, lado), style = Stroke(grossura)
                )
                inicio += arco
            }
        }
        Column(Modifier.width(128.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Total", style = MaterialTheme.typography.labelLarge, color = Suave)
            ValorQueCabe(Dinheiro.txt(total), MaterialTheme.typography.titleLargeEmphasized, c = MaterialTheme.colorScheme.onSurface)
        }
    }
    Spacer(Modifier.height(12.dp))
    if (aoTocar != null) Lista {
        partes.forEachIndexed { i, f ->
            ItemLista(
                f.nome, i, partes.size, sub = pct(f.valor.toDouble() / total) + " do total", fundo = Dentro,
                esquerda = { Emblema(if (icones) iconeCategoria(f.nome) else R.drawable.ic_cartao, cor(f.cor)) },
                direita = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(Dinheiro.txt(f.valor), style = MaterialTheme.typography.titleSmallEmphasized, color = MaterialTheme.colorScheme.onSurface)
                        Seta()
                    }
                }
            ) { aoTocar(f) }
        }
    } else partes.forEach { f -> LinhaLegenda(f.nome, noGrafico(cor(f.cor)), f.valor, total) }
}

@Composable
fun LinhaLegenda(nome: String, c: Color, valor: Long, total: Long) {
    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Ponto(c, 12.dp)
        Text(nome, Modifier.weight(1f).padding(horizontal = 10.dp), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(Dinheiro.txt(valor), style = MaterialTheme.typography.titleSmallEmphasized)
        Text(
            pct(valor.toDouble() / total), style = MaterialTheme.typography.bodyMedium, color = Suave, textAlign = TextAlign.End,
            modifier = Modifier.width(48.dp)
        )
    }
}

/** Botão redondo da paleta; o escolhido muda de círculo para flor, com ✓. */
@Composable
fun BolinhaCor(c: Color, sel: Boolean, tam: Dp = 44.dp, aoTocar: () -> Unit) {
    Box(
        Modifier.size(tam).clip(if (sel) MaterialShapes.Cookie9Sided.toShape() else CircleShape).background(c).clickable(onClick = aoTocar),
        contentAlignment = Alignment.Center
    ) {
        val forca by animateFloatAsState(if (sel) 1f else 0f, Ritmo.lugar(), label = "cor escolhida")
        if (forca > 0f) Icone(R.drawable.ic_ok, Modifier.size(tam * 0.5f).graphicsLayer { scaleX = forca; scaleY = forca }, sobre(c))
    }
}

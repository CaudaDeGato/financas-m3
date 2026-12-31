@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.experimentoslcs.financas.basededados

import androidx.compose.animation.animateColorAsState
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

private val FRASES = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
private val NUMERO = KeyboardOptions(keyboardType = KeyboardType.Number)

/** Altura (dp) da área do formulário a partir da qual cabem os tamanhos maiores. */
private const val ALTURA_FOLGADA = 700f

@Composable
fun TelaLancar(editar: Lanc?, aoTerminar: () -> Unit) {
    val ctx = LocalContext.current
    val banco = App.banco ?: return
    val v = App.versao
    // Editando um lançamento de categoria, subcategoria ou forma já oculta, ela continua na lista.
    val catsGasto = remember(v) { banco.categorias("gasto", true) }
    val catsGanho = remember(v, editar) { banco.categorias("ganho", true).filter { it.ativa || it.id == editar?.categoriaId } }
    val subs = remember(v, editar) { banco.subcategorias(true).filter { it.ativa || it.id == editar?.subId } }
    val formas = remember(v, editar) { banco.itens("formas", true).filter { it.ativa || it.id == editar?.formaId } }

    var tipo by remember(editar) { mutableStateOf(editar?.tipo ?: "gasto") }
    var descricao by remember(editar) { mutableStateOf(editar?.descricao ?: "") }
    var valorTxt by remember(editar) { mutableStateOf(editar?.let { Dinheiro.editavel(it.valor) } ?: "") }
    var data by remember(editar) { mutableStateOf(editar?.data ?: dataSugerida()) }
    var subId by remember(editar) { mutableStateOf(editar?.subId) }
    var catGanho by remember(editar) { mutableStateOf(if (editar?.tipo == "ganho") editar.categoriaId else null) }
    var formaId by remember(editar) { mutableStateOf(editar?.formaId) }
    var parcela by remember(editar) { mutableStateOf(editar?.parcela?.toString() ?: "") }
    var de by remember(editar) { mutableStateOf(editar?.de?.toString() ?: "") }
    var obs by remember(editar) { mutableStateOf(editar?.obs ?: "") }
    var assinatura by remember(editar) { mutableStateOf(editar?.assinatura ?: false) }
    var fixo by remember(editar) { mutableStateOf(editar?.fixo ?: false) }
    var superfluo by remember(editar) { mutableStateOf(editar?.superfluo ?: false) }
    // O mês em que conta segue a data, até ser escolhido à mão.
    var mesEscolhido by remember(editar) { mutableStateOf(editar?.mes?.takeIf { it != YearMonth.from(editar.data) }) }
    var movimento by remember(editar) { mutableStateOf(editar?.movimento ?: "deposito") }
    val caixinhas = remember(v) { banco.caixinhas().map { it.id to it.nome } }
    // Editando um lançamento de caixinha já encerrada, ela continua na lista.
    val encerrada = remember(v, editar) { editar?.caixinhaId?.let { id -> banco.caixinhas(true).firstOrNull { it.id == id && !it.ativa } } }
    val opcoesCaixinha = if (encerrada == null) caixinhas else caixinhas + (encerrada.id to encerrada.nome)
    var caixinhaId by remember(editar) { mutableStateOf(editar?.caixinhaId ?: caixinhas.singleOrNull()?.first) }
    var escolherCaixinha by remember { mutableStateOf(false) }
    var escolherMes by remember { mutableStateOf(false) }
    var repetido by remember { mutableStateOf(false) }
    var salvo by remember { mutableStateOf<Salvo?>(null) }
    val mes = mesEscolhido ?: YearMonth.from(data)
    var escolherSub by remember { mutableStateOf(false) }
    var escolherData by remember { mutableStateOf(false) }
    var confirmarApagar by remember { mutableStateOf(false) }

    val valor = Dinheiro.ler(valorTxt)
    val pronto = descricao.isNotBlank() && valor != null && valor > 0 &&
        when (tipo) {
            "gasto" -> subs.any { it.id == subId } && formaId != null
            "ganho" -> catsGanho.any { it.id == catGanho }
            else -> opcoesCaixinha.any { it.first == caixinhaId }
        }

    fun salvar(mesmoRepetido: Boolean = false) {
        if (valor == null || valor <= 0) return aviso(ctx, "Digite um valor maior que zero.")
        if (descricao.isBlank()) return aviso(ctx, "Digite o nome.")
        listOf(data.year, mes.year).firstOrNull { it !in anosParaLancar(editar) }?.let { return aviso(ctx, textoAnoEscondido(it)) }
        val p = parcela.toIntOrNull()
        val d = de.toIntOrNull()
        if (tipo == "gasto") {
            if (subs.none { it.id == subId }) return aviso(ctx, "Escolha a subcategoria.")
            if (formaId == null) return aviso(ctx, "Escolha a forma de pagamento.")
            if ((p == null) != (d == null)) return aviso(ctx, "Preencha Parcela e De juntos (ou deixe os dois vazios).")
            if (p != null && d != null && (p < 1 || p > d)) return aviso(ctx, "A parcela precisa ficar entre 1 e o total.")
        } else if (tipo == "ganho") {
            if (catsGanho.none { it.id == catGanho }) return aviso(ctx, "Escolha a categoria do ganho.")
        } else if (opcoesCaixinha.none { it.first == caixinhaId }) return aviso(ctx, "Escolha a caixinha.")
        if (editar == null && !mesmoRepetido && banco.repetido(tipo, valor, data)) {
            repetido = true
            return
        }
        val l = Lanc(
            id = editar?.id ?: 0,
            tipo = tipo,
            data = data,
            descricao = descricao.trim(),
            valor = valor,
            categoriaId = when (tipo) {
                "gasto" -> subs.first { it.id == subId }.categoriaId
                "ganho" -> catGanho
                else -> null
            },
            subId = if (tipo == "gasto") subId else null,
            formaId = if (tipo == "gasto") formaId else null,
            parcela = if (tipo == "gasto") p else null,
            de = if (tipo == "gasto") d else null,
            obs = if (tipo != "gasto") obs.trim().ifEmpty { null } else editar?.obs,
            assinatura = tipo == "gasto" && assinatura,
            fixo = tipo == "gasto" && fixo,
            superfluo = tipo == "gasto" && superfluo,
            mes = mes,
            movimento = if (tipo == "investimento") movimento else null,
            caixinhaId = if (tipo == "investimento") caixinhaId else null
        )
        try {
            banco.salvar(l)
        } catch (e: Exception) {
            return aviso(ctx, "Não salvou: ${e.message}")
        }
        App.mudou()
        // Gasto novo com teto na categoria ou no mês: uma folha mostra quanto falta.
        val tetos = if (editar == null && tipo == "gasto") tetosDepoisDeSalvar(banco, l) else null
        if (tetos != null) salvo = tetos else aviso(ctx, "${nomeTipo(tipo)} salvo" + if (editar == null) "" else " (alterado)")
        if (editar != null) aoTerminar() else {
            descricao = ""; valorTxt = ""; parcela = ""; de = ""; obs = ""; subId = null
            assinatura = false; fixo = false; superfluo = false; mesEscolhido = null
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Tudo cabe na tela sem rolar. Conta a maior altura já vista, para o teclado não mudar os
        // tamanhos; a rolagem só entra em ação com o teclado aberto ou em telas muito pequenas.
        val alturas = remember { floatArrayOf(0f) }
        alturas[0] = maxOf(alturas[0], maxHeight.value)
        val folgado = alturas[0] >= ALTURA_FOLGADA
        Column(Modifier.fillMaxSize()) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(if (folgado) 12.dp else 6.dp)
            ) {
                if (editar == null) SeletorTipo(tipo, altura = if (folgado) 52.dp else 44.dp) { tipo = it }
                CampoValor(valorTxt, tipo, if (folgado) 64.dp else 52.dp) { valorTxt = it }
                CampoTexto(descricao, { descricao = it }, "Nome", teclado = FRASES, fundo = Cartao)
                Row(Modifier.height(if (folgado) 68.dp else 56.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CampoToque(
                        "Data", data.format(FmtData), Modifier.weight(if (tipo == "gasto") 0.45f else 0.5f),
                        emblema = { EmblemaTema(R.drawable.ic_calendario, 32.dp) }
                    ) { escolherData = true }
                    if (tipo == "gasto") {
                        val s = subs.firstOrNull { it.id == subId }
                        val c = catsGasto.firstOrNull { it.id == s?.categoriaId }
                        // A categoria já aparece em cima: "Outros (entretenimento)" vira só "Outros".
                        val nome = s?.nome?.let { if (it.startsWith("Outros (")) "Outros" else it }
                        CampoToque(
                            c?.nome ?: "Subcategoria", nome ?: "Escolher", Modifier.weight(0.55f),
                            emblema = {
                                if (c == null) EmblemaTema(R.drawable.ic_categorias, 32.dp)
                                else Emblema(iconeCategoria(c.nome), cor(c.cor), 32.dp)
                            }
                        ) { escolherSub = true }
                    } else CampoToque(
                        if (mesEscolhido == null) "Conta no mês" else "Conta em outro mês", nomeMes(mes), Modifier.weight(0.5f),
                        emblema = { EmblemaTema(R.drawable.ic_historico, 32.dp) }
                    ) { escolherMes = true }
                }
                Column(Modifier.deslizando(TIPOS.indexOf(tipo)), verticalArrangement = Arrangement.spacedBy(if (folgado) 12.dp else 6.dp)) {
                    if (tipo == "gasto") {
                        Bloco("Forma de pagamento", folgado) {
                            Fichas(folgado) { formas.forEach { f -> Ficha(f.nome, formaId == f.id, cor(f.cor), folga = folga(folgado), semIcone = !folgado) { formaId = f.id } } }
                        }
                        Bloco("Tipo de gasto", folgado) {
                            Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                                val altura = if (folgado) 48.dp else 36.dp
                                Marca("Assinatura", R.drawable.ic_assinatura, assinatura, 0, 1.2f, altura) { assinatura = it }
                                Marca("Fixo", R.drawable.ic_fixo, fixo, 1, 0.8f, altura) { fixo = it }
                                Marca("Supérfluo", R.drawable.ic_superfluo, superfluo, 2, 1.1f, altura) { superfluo = it }
                            }
                        }
                        Row(Modifier.height(56.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CampoTexto(
                                parcela, { parcela = it.filter(Char::isDigit).take(2) }, "Parcela", Modifier.weight(1f),
                                teclado = NUMERO, fundo = Cartao
                            )
                            CampoTexto(de, { de = it.filter(Char::isDigit).take(2) }, "De", Modifier.weight(0.7f), teclado = NUMERO, fundo = Cartao)
                            CampoToque(if (mesEscolhido == null) "Conta no mês" else "Conta em outro mês", if (mes.year == data.year) MESES[mes.monthValue - 1] else mesCurto(mes), Modifier.weight(1.3f)) {
                                escolherMes = true
                            }
                        }
                    } else if (tipo == "investimento") {
                        Seletor(
                            listOf(Opcao("deposito", "Depósito", R.drawable.ic_caixinha), Opcao("resgate", "Resgate", R.drawable.ic_valor)),
                            movimento, altura = if (folgado) 52.dp else 44.dp
                        ) { movimento = it }
                        Row(Modifier.height(if (folgado) 68.dp else 56.dp)) {
                            CampoToque(
                                "Caixinha", opcoesCaixinha.firstOrNull { it.first == caixinhaId }?.second ?: "Escolher", Modifier.fillMaxWidth(),
                                emblema = { Emblema(R.drawable.ic_caixinha, CorInvestimento, 32.dp) }
                            ) { escolherCaixinha = true }
                        }
                        CampoTexto(obs, { obs = it }, "Observação", teclado = FRASES, fundo = Cartao)
                    } else {
                        Bloco("Categoria", folgado) {
                            Fichas(folgado) { catsGanho.forEach { c -> Ficha(c.nome, catGanho == c.id, cor(c.cor), folga = folga(folgado)) { catGanho = c.id } } }
                        }
                        CampoTexto(obs, { obs = it }, "Observação", teclado = FRASES, fundo = Cartao)
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = if (folgado) 12.dp else 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                if (editar != null) FilledIconButton(
                    { confirmarApagar = true }, Modifier.size(56.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                ) { Icone(R.drawable.ic_apagar, descricao = "Apagar lançamento") }
                Botao(
                    if (editar == null) "Salvar ${nomeTipo(tipo).lowercase()}" else "Salvar alterações",
                    Modifier.weight(1f), icone = R.drawable.ic_ok, ativo = pronto
                ) { salvar() }
            }
        }
    }

    Enquanto(escolherMes) { FolhaMes(mes, anosParaLancar(editar), { escolherMes = false }) { mesEscolhido = it.takeIf { m -> m != YearMonth.from(data) } } }

    Enquanto(escolherCaixinha) { Folha({ escolherCaixinha = false }, "Caixinha", "Para criar outra, abra a aba Metas › Caixinhas.") {
        Lista {
            opcoesCaixinha.forEachIndexed { i, (id, nome) ->
                ItemEscolha(nome, id == caixinhaId, i, opcoesCaixinha.size) {
                    caixinhaId = id
                    escolherCaixinha = false
                }
            }
        }
    } }

    if (repetido) Confirmar(
        "Parece repetido", "Já existe um ${nomeTipo(tipo).lowercase()} de ${Dinheiro.txt(valor ?: 0)} em ${data.format(FmtData)}. Salvar mesmo assim?",
        "Salvar", perigo = false, aoFechar = { repetido = false }
    ) {
        repetido = false
        salvar(mesmoRepetido = true)
    }

    Enquanto(salvo) { s ->
        Folha({ salvo = null }, "Gasto salvo", "${s.nome} · ${Dinheiro.txt(s.valor)} · ${nomeMes(s.mes)}") {
            // Cada gasto salvo abre uma folha nova, com as barras dela.
            Lugar("salvo/${remember { System.nanoTime() }}") { s.linhas.forEach { CartaoDaMeta(it) } }
            Spacer(Modifier.height(8.dp))
            Botao("Novo lançamento", icone = R.drawable.ic_mais) { salvo = null }
        }
    }

    if (escolherData) EscolherData(data, anosParaLancar(editar), { escolherData = false }) { data = it }

    Enquanto(escolherSub) { FolhaSubcategoria(banco, subId, { escolherSub = false }, editar?.subId) {
        subId = it
        escolherSub = false
    } }

    if (confirmarApagar && editar != null) Confirmar(
        "Apagar lançamento?", "\"${editar.descricao}\" de ${Dinheiro.txt(editar.valor)} será apagado do banco.", "Apagar",
        R.drawable.ic_apagar, aoFechar = { confirmarApagar = false }
    ) {
        banco.apagar(editar.id)
        App.mudou()
        confirmarApagar = false
        aviso(ctx, "Lançamento apagado")
        aoTerminar()
    }
}

/** As subcategorias, separadas por categoria. A [oculta] do lançamento em edição também aparece. */
@Composable
fun FolhaSubcategoria(banco: Banco, sel: Long?, aoFechar: () -> Unit, oculta: Long? = null, aoEscolher: (Long) -> Unit) {
    val v = App.versao
    val cats = remember(v) { banco.categorias("gasto", true) }
    val subs = remember(v) {
        val ativas = cats.filter { it.ativa }.map { it.id }.toSet()
        banco.subcategorias(true).filter { (it.ativa && it.categoriaId in ativas) || it.id == oculta }
    }
    Folha(aoFechar, "Subcategoria") {
        cats.forEach { c ->
            val daCat = subs.filter { it.categoriaId == c.id }
            if (daCat.isNotEmpty()) {
                Row(Modifier.padding(start = 4.dp, top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Emblema(iconeCategoria(c.nome), cor(c.cor), 32.dp)
                    Text(
                        c.nome, style = MaterialTheme.typography.titleMediumEmphasized, color = comoTexto(cor(c.cor)),
                        modifier = Modifier.padding(start = 10.dp)
                    )
                }
                Lista { daCat.forEachIndexed { i, s -> ItemEscolha(s.nome, s.id == sel, i, daCat.size) { aoEscolher(s.id) } } }
            }
        }
    }
}

/** O que a folha mostra depois de salvar um gasto. */
private class Salvo(val nome: String, val valor: Long, val mes: YearMonth, val linhas: List<LinhaMeta>)

private fun tetosDepoisDeSalvar(banco: Banco, l: Lanc): Salvo? {
    val m = metasDoMes(banco, l.mes)
    val linhas = m.porTipo("categoria").filter { it.meta.categoriaId == l.categoriaId && it.alvo != null } + listOfNotNull(m.linhaDoMes())
    return if (linhas.isEmpty()) null else Salvo(l.descricao, l.valor, l.mes, linhas)
}

/** O valor numa linha só, num bloco na cor do tipo. */
@Composable
private fun CampoValor(texto: String, tipo: String, altura: Dp, aoMudar: (String) -> Unit) {
    val c by animateColorAsState(comoTexto(corTipo(tipo)), Ritmo.cor(), label = "valor")
    val fundo by animateColorAsState(comoFundo(corTipo(tipo)), Ritmo.cor(), label = "fundo do valor")
    val estilo = MaterialTheme.typography.headlineMediumEmphasized
    Surface(Modifier.fillMaxWidth().height(altura).campoDeTexto(), shape = MaterialTheme.shapes.large, color = fundo, contentColor = c) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("R$", style = MaterialTheme.typography.titleLargeEmphasized, modifier = Modifier.padding(end = 8.dp))
            BasicTextField(
                value = texto, onValueChange = aoMudar, singleLine = true,
                textStyle = estilo.copy(color = c), cursorBrush = SolidColor(c),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f).semantics { contentDescription = "Valor" },
                decorationBox = { campo ->
                    Box {
                        if (texto.isEmpty()) Text("0,00", style = estilo, color = c.copy(alpha = 0.4f))
                        campo()
                    }
                }
            )
            Text("Valor", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

/** Campo que abre uma escolha ao tocar (data, subcategoria); o texto diminui até caber. */
@Composable
private fun CampoToque(rotulo: String, valor: String, modifier: Modifier, emblema: @Composable (() -> Unit)? = null, aoTocar: () -> Unit) {
    Surface(aoTocar, modifier.fillMaxHeight(), shape = MaterialTheme.shapes.large, color = Cartao) {
        Row(Modifier.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            emblema?.invoke()
            Column(Modifier.padding(start = if (emblema == null) 4.dp else 8.dp)) {
                Text(rotulo, style = MaterialTheme.typography.labelMedium, color = Suave, maxLines = 1, overflow = TextOverflow.Ellipsis)
                ValorQueCabe(valor, MaterialTheme.typography.titleMedium, minimo = 11.sp)
            }
        }
    }
}

/** Um dos três tipos de gasto, num grupo conectado que ocupa a linha toda. */
@Composable
private fun RowScope.Marca(texto: String, @DrawableRes icone: Int, sel: Boolean, i: Int, peso: Float, altura: Dp, aoMudar: (Boolean) -> Unit) =
    ToggleButton(
        checked = sel, onCheckedChange = aoMudar, modifier = Modifier.weight(peso).height(altura),
        shapes = when (i) {
            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
            2 -> ButtonGroupDefaults.connectedTrailingButtonShapes()
            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
        },
        colors = ToggleButtonDefaults.colors(containerColor = Dentro, contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
        contentPadding = PaddingValues(horizontal = 4.dp)
    ) {
        Icone(if (sel) R.drawable.ic_ok else icone, Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(texto, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }

/** Cartão com título e opções para tocar. */
@Composable
private fun Bloco(titulo: String, folgado: Boolean, opcoes: @Composable () -> Unit) =
    CartaoM3(interno = PaddingValues(horizontal = if (folgado) 14.dp else 10.dp, vertical = if (folgado) 14.dp else 8.dp)) {
        Text(titulo, Modifier.padding(start = 4.dp), style = MaterialTheme.typography.titleSmallEmphasized, color = Suave)
        Spacer(Modifier.height(if (folgado) 6.dp else 4.dp))
        SemAlvoMinimo(opcoes)
    }

@Composable
private fun Fichas(folgado: Boolean, fichas: @Composable () -> Unit) = FlowRow(
    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(if (folgado) 8.dp else 6.dp)
) { fichas() }

/** Tira a altura mínima de 48 dp que o Material reserva em volta de cada botão, para o formulário caber na tela. */
@Composable
private fun SemAlvoMinimo(conteudo: @Composable () -> Unit) =
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp, content = conteudo)

private fun folga(folgado: Boolean) = if (folgado) 10.dp else 8.dp

/** Calendário do Material, só com os dias dos anos que já aceitam lançamentos. */
@Composable
private fun EscolherData(atual: LocalDate, anos: IntRange, aoFechar: () -> Unit, aoEscolher: (LocalDate) -> Unit) {
    val estado = rememberDatePickerState(
        initialSelectedDateMillis = atual.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        yearRange = anos
    )
    DatePickerDialog(
        onDismissRequest = aoFechar,
        dismissButton = { TextButton(aoFechar) { Text("Cancelar", color = DestaqueTexto) } },
        confirmButton = {
            TextButton({
                estado.selectedDateMillis?.let { aoEscolher(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                aoFechar()
            }) { Text("OK", color = DestaqueTexto) }
        }
    ) { DatePicker(estado, colors = DatePickerDefaults.colors(todayContentColor = DestaqueTexto)) }
}

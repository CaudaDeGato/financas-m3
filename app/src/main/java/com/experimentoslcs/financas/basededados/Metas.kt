@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.experimentoslcs.financas.basededados

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth

private val DECIMAL = KeyboardOptions(keyboardType = KeyboardType.Decimal)

/** Aba Metas: metas e tetos do mês, empréstimos de teto e caixinhas. */
@Composable
fun TelaMetas(mes: YearMonth, aoMudarMes: (YearMonth) -> Unit) {
    val banco = App.banco ?: return
    var parte by rememberSaveable { mutableStateOf("metas") }
    PaginaComAno(mes, aoMudarMes, mostrarAno = parte == "metas") {
        Seletor(
            listOf(Opcao("metas", "Metas", R.drawable.ic_metas), Opcao("caixinhas", "Caixinhas", R.drawable.ic_caixinha)), parte
        ) { parte = it }
        Spacer(Modifier.height(12.dp))
        Column(Modifier.deslizando(if (parte == "metas") 0 else 1)) { if (parte == "metas") Lugar("metas/$mes") { ParteMetas(banco, mes, aoMudarMes) } else Lugar("caixinhas") { ParteCaixinhas(banco) } }
    }
}

// ---------------- Peças das metas ----------------

@Composable
fun corEstado(e: Estado): Color = when (e) {
    Estado.Boa -> CorGanho
    Estado.Perto -> CorAtencao
    Estado.Ruim -> CorGasto
    Estado.SemDados -> MaterialTheme.colorScheme.outline
}

/** Nome, usado de quanto, barra e quanto falta. */
@Composable
fun ConteudoMeta(m: LinhaMeta) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            m.nome, Modifier.weight(1f).padding(end = 8.dp), style = MaterialTheme.typography.titleMedium, maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (m.alvo != null) Text(
            if (m.vezes) "${m.usado} de ${m.alvo}" else pct(m.fracao), style = MaterialTheme.typography.titleMediumEmphasized,
            color = comoTexto(corEstado(m.estado))
        )
    }
    Spacer(Modifier.height(8.dp))
    BarraMeta(m.fracao, corEstado(m.estado), MaterialTheme.colorScheme.surfaceContainerHighest, m.meta.id)
    Spacer(Modifier.height(6.dp))
    if (m.alvo != null && !m.vezes) Text(
        "${Dinheiro.txt(m.usado)} de ${Dinheiro.txt(m.alvo)}", style = MaterialTheme.typography.bodyMedium
    )
    val detalhes = listOfNotNull(
        m.texto(), "só neste mês".takeIf { m.ajustada },
        "recebeu ${Dinheiro.txt(m.emprestado)}".takeIf { m.emprestado > 0 },
        "emprestou ${Dinheiro.txt(-m.emprestado)}".takeIf { m.emprestado < 0 }
    )
    Text(
        detalhes.joinToString(" · "), style = MaterialTheme.typography.bodyMedium,
        color = if (m.estado == Estado.Ruim) CorRuim else Suave
    )
}

@Composable
fun CartaoDaMeta(m: LinhaMeta, fundo: Color = Cartao, aoTocar: (() -> Unit)? = null) {
    val dentro: @Composable () -> Unit = { Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) { ConteudoMeta(m) } }
    val modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
    if (aoTocar == null) Surface(modifier, shape = MaterialTheme.shapes.largeIncreased, color = fundo, content = dentro)
    else Surface(aoTocar, modifier, shape = MaterialTheme.shapes.largeIncreased, color = fundo, content = dentro)
}

/** Resumo do mês: metas cumpridas, teto do mês e quanto dá para gastar por dia. */
@Composable
fun TopoMetas(m: MetasDoMes, fundo: Color) {
    val hoje = hoje()
    val porDia = m.porDia(hoje)
    Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Kpi(
            "Metas cumpridas", if (m.totais.vazio) "Sem lançamentos" else "${m.cumpridas} de ${m.linhas.size}", Modifier.weight(1f),
            icone = R.drawable.ic_metas, fundo = fundo
        )
        if (porDia != null) Kpi("Pode gastar por dia", Dinheiro.txt(porDia), Modifier.weight(1f), icone = R.drawable.ic_calendario, fundo = fundo)
        else if (m.tetoDoMes != null && m.mes < YearMonth.from(hoje)) Kpi("Por dia", "Mês encerrado", Modifier.weight(1f), icone = R.drawable.ic_calendario, fundo = fundo)
    }
    m.linhaDoMes()?.let { CartaoDaMeta(it, fundo) }
}

val GRUPOS_METAS = listOf(
    "Tetos por categoria" to listOf("categoria"),
    "Tetos à parte" to METAS_A_PARTE.map { it.first },
    "Tetos por subcategoria" to listOf("subcategoria"),
    "Limite de vezes" to listOf("vezes")
)

// ---------------- Metas do mês ----------------

@Composable
private fun ParteMetas(banco: Banco, mes: YearMonth, aoMudarMes: (YearMonth) -> Unit) {
    val v = App.versao
    val m = remember(mes, v) { metasDoMes(banco, mes) }
    var escolherMes by remember { mutableStateOf(false) }
    var escolherTipo by remember { mutableStateOf(false) }
    var editando by remember { mutableStateOf<Meta?>(null) }
    var emprestimo by remember { mutableStateOf<Emprestimo?>(null) }

    AvisoDoAno(banco, mes.year)
    NavegaMes(mes, aoMudarMes) { escolherMes = true }
    Spacer(Modifier.height(12.dp))
    Column(Modifier.deslizando(mes)) {
        if (m.linhas.isEmpty()) CartaoM3 { Vazio("Nenhuma meta neste mês. Comece por um teto para a categoria em que você mais gasta.") }
        else TopoMetas(m, Cartao)

        GRUPOS_METAS.forEach { (titulo, tipos) ->
            val linhas = m.porTipo(*tipos.toTypedArray()).sortedBy { tipos.indexOf(it.meta.tipo) }
            if (linhas.isNotEmpty()) {
                TituloGrupo(titulo)
                linhas.forEach { l -> CartaoDaMeta(l) { editando = l.meta } }
            }
        }
        Spacer(Modifier.height(8.dp))
        MetasDoAnoNovo(banco, mes.year)
        Botao("Nova meta", icone = R.drawable.ic_mais) { escolherTipo = true }

        // Emprestar só faz sentido com dois tetos de categoria no mês.
        if (m.porTipo("categoria").size > 1 || m.emprestimos.isNotEmpty()) {
            TituloGrupo("Emprestar teto")
            Text(
                "O valor sai do teto de uma categoria e entra no de outra só neste mês. O teto do mês não muda.",
                style = MaterialTheme.typography.bodyMedium, color = Suave, modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 10.dp)
            )
            if (m.emprestimos.isNotEmpty()) Lista(Modifier.padding(bottom = 8.dp)) {
                m.emprestimos.forEachIndexed { i, e ->
                    ItemLista(
                        "${e.de} para ${e.para}", i, m.emprestimos.size, sub = e.aviso, linhas = 2,
                        esquerda = { Emblema(R.drawable.ic_troca, if (e.aviso == null) CorGanho else CorAtencao) },
                        direita = { Text(Dinheiro.txt(e.valeu), style = MaterialTheme.typography.titleMediumEmphasized, color = MaterialTheme.colorScheme.onSurface) }
                    ) { emprestimo = e.e }
                }
            }
            Botao("Emprestar teto", estilo = Estilo.Tonal, icone = R.drawable.ic_troca) { emprestimo = Emprestimo(0, mes, 0, 0, 0) }
        }
    }

    Enquanto(escolherMes) { FolhaMes(mes, anosDoApp(), { escolherMes = false }, aoMudarMes) }
    Enquanto(escolherTipo) {
        FolhaNovaMeta(banco, mes.year, { escolherTipo = false }) {
            escolherTipo = false
            editando = it
        }
    }
    Enquanto(editando) { EditorMeta(banco, it, mes) { editando = null } }
    Enquanto(emprestimo) { EditorEmprestimo(banco, it, m) { emprestimo = null } }
}

/** O que ainda não tem meta, para escolher. Uma meta que só vale em outro mês abre do jeito que está. */
@Composable
private fun FolhaNovaMeta(banco: Banco, ano: Int, aoFechar: () -> Unit, aoEscolher: (Meta) -> Unit) {
    val metas = remember { banco.metas(ano) }
    val cats = remember { banco.categorias("gasto") }
    Folha(aoFechar, "Nova meta", "Escolha o que você quer acompanhar. O que já tem meta em todo mês não aparece aqui.") {
        fun semMeta(tipo: String, cat: Long? = null): Meta? {
            val m = metas.firstOrNull { it.tipo == tipo && it.categoriaId == cat } ?: return Meta(tipo = tipo, categoriaId = cat, ano = ano)
            return m.takeIf { it.padrao == null }
        }
        val livres = cats.mapNotNull { c -> semMeta("categoria", c.id)?.let { Triple(c.nome, it, c) } }
        if (livres.isNotEmpty()) {
            TituloGrupo("Teto de uma categoria")
            Lista {
                livres.forEachIndexed { i, (nome, meta, c) ->
                    ItemLista(nome, i, livres.size, esquerda = { Emblema(iconeCategoria(nome), cor(c.cor)) }) { aoEscolher(meta) }
                }
            }
        }
        val aParte = METAS_A_PARTE.mapNotNull { (tipo, nome) -> semMeta(tipo)?.let { nome to it } }
        if (aParte.isNotEmpty()) {
            TituloGrupo("Teto à parte")
            Lista {
                aParte.forEachIndexed { i, (nome, meta) ->
                    ItemLista(nome, i, aParte.size, sub = explicaMeta(meta.tipo), esquerda = { EmblemaTema(iconeMeta(meta.tipo)) }) { aoEscolher(meta) }
                }
            }
        }
        TituloGrupo("Mais detalhada")
        Lista {
            ItemLista("Teto de uma subcategoria", 0, 2, esquerda = { EmblemaTema(R.drawable.ic_categorias) }) { aoEscolher(Meta(tipo = "subcategoria", ano = ano)) }
            ItemLista(
                "Limite de vezes no mês", 1, 2, sub = "Ex.: no máximo 4 vezes em Restaurante e Delivery",
                esquerda = { EmblemaTema(R.drawable.ic_recomecar) }
            ) { aoEscolher(Meta(tipo = "vezes", ano = ano)) }
        }
    }
}

@DrawableRes
private fun iconeMeta(tipo: String): Int = when (tipo) {
    "superfluos" -> R.drawable.ic_superfluo
    "assinaturas" -> R.drawable.ic_assinatura
    "fixos" -> R.drawable.ic_fixo
    "fatura" -> R.drawable.ic_cartao
    "parcelas" -> R.drawable.ic_calendario
    else -> R.drawable.ic_alimentacao
}

/** Centésimos de %: "12,5" vira 1250. */
private fun lerValorMeta(texto: String, vezes: Boolean): Long? = if (vezes) texto.trim().toLongOrNull() else Dinheiro.ler(texto)?.takeIf { it >= 0 }

private fun mostrarValorMeta(v: Long?, vezes: Boolean): String = when {
    v == null -> ""
    vezes -> v.toString()
    else -> Dinheiro.editavel(v).removeSuffix(",00")
}

@Composable
private fun EditorMeta(banco: Banco, m: Meta, mes: YearMonth, aoFechar: () -> Unit) {
    val ctx = LocalContext.current
    val vezes = m.tipo == "vezes"
    val porSub = m.tipo == "subcategoria" || vezes
    val subs = remember { banco.subcategorias(true).associateBy { it.id } }
    val cat = remember { banco.categorias("gasto", true).firstOrNull { it.id == m.categoriaId } }
    var pct by remember { mutableStateOf(m.pct) }
    var padrao by remember { mutableStateOf(mostrarValorMeta(m.padrao, vezes)) }
    var soMes by remember { mutableStateOf(mostrarValorMeta(m.meses[mes.monthValue], vezes)) }
    var sub1 by remember { mutableStateOf(m.sub1) }
    var sub2 by remember { mutableStateOf(m.sub2) }
    var escolhendo by remember { mutableStateOf(0) }
    val nomeDoMes = MESES[mes.monthValue - 1].lowercase()
    val titulo = when {
        cat != null -> "Teto de ${cat.nome}"
        vezes -> "Limite de vezes no mês"
        m.tipo == "subcategoria" -> "Teto de uma subcategoria"
        else -> METAS_A_PARTE.first { it.first == m.tipo }.second
    }
    val outros = m.meses.keys - mes.monthValue

    if (escolhendo > 0) {
        FolhaSubcategoria(banco, if (escolhendo == 1) sub1 else sub2, { escolhendo = 0 }) {
            if (escolhendo == 1) sub1 = it else sub2 = it
            escolhendo = 0
        }
        return
    }
    Folha(aoFechar, titulo, explicaMeta(m.tipo)) {
        if (porSub) {
            Lista(Modifier.padding(bottom = 12.dp)) {
                val total = if (vezes) 2 else 1
                ItemLista(subs[sub1]?.nome ?: "Escolher a subcategoria", 0, total, direita = { Seta() }) { escolhendo = 1 }
                if (vezes) ItemLista(
                    subs[sub2]?.nome ?: "Somar com outra (opcional)", 1, 2,
                    direita = {
                        if (sub2 == null) Seta() else IconButton({ sub2 = null }) { Icone(R.drawable.ic_fechar, descricao = "Tirar a segunda") }
                    }
                ) { escolhendo = 2 }
            }
        }
        if (!vezes) {
            Seletor(listOf(Opcao("valor", "R$"), Opcao("pct", "% da renda")), if (pct) "pct" else "valor") { pct = it == "pct" }
            Spacer(Modifier.height(12.dp))
        }
        val unidade = if (vezes) "vezes" else if (pct) "%" else "R$"
        val teclado = if (vezes) KeyboardOptions(keyboardType = KeyboardType.Number) else DECIMAL
        CampoTexto(padrao, { padrao = it }, "Todo mês ($unidade)", dica = "sem meta", teclado = teclado, fundo = Cartao)
        Spacer(Modifier.height(8.dp))
        CampoTexto(soMes, { soMes = it }, "Só em $nomeDoMes ($unidade)", dica = "usa o de todo mês", teclado = teclado, fundo = Cartao)
        if (outros.isNotEmpty()) Text(
            "Também há valor próprio em " + outros.sorted().joinToString(", ") { MESES[it - 1].lowercase() } + "." +
                if (pct != m.pct) " Ao trocar entre R$ e %, esses valores são apagados." else "",
            style = MaterialTheme.typography.bodyMedium, color = Suave, modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 10.dp)
        )
        Spacer(Modifier.height(16.dp))
        val vPadrao = lerValorMeta(padrao, vezes)
        val vMes = lerValorMeta(soMes, vezes)
        val ok = (padrao.isBlank() || vPadrao != null) && (soMes.isBlank() || vMes != null) && (vPadrao != null || vMes != null) &&
            (!porSub || sub1 != null)
        Botao("Salvar meta", icone = R.drawable.ic_ok, ativo = ok) {
            if (vezes && sub1 == sub2) return@Botao avisoPorCima(ctx, "Escolha duas subcategorias diferentes.")
            val meses = (if (pct == m.pct) m.meses else emptyMap()) - mes.monthValue + listOfNotNull(vMes?.let { mes.monthValue to it })
            try {
                banco.salvarMeta(m.copy(sub1 = sub1, sub2 = sub2, pct = pct, padrao = vPadrao, meses = meses))
                App.mudou()
                aoFechar()
                aviso(ctx, "Meta salva")
            } catch (e: Exception) {
                avisoPorCima(ctx, "Não salvou: ${e.message}")
            }
        }
        if (m.id != 0L) {
            Spacer(Modifier.height(8.dp))
            Botao("Tirar esta meta", estilo = Estilo.Perigo, icone = R.drawable.ic_apagar) {
                banco.apagarMeta(m.id)
                App.mudou()
                aoFechar()
                aviso(ctx, "Meta tirada")
            }
        }
    }
}

@Composable
private fun EditorEmprestimo(banco: Banco, e: Emprestimo, m: MetasDoMes, aoFechar: () -> Unit) {
    val ctx = LocalContext.current
    var de by remember { mutableStateOf(e.de) }
    var para by remember { mutableStateOf(e.para) }
    var valor by remember { mutableStateOf(if (e.valor > 0) Dinheiro.editavel(e.valor) else "") }
    // Só categorias com teto no mês (e as deste empréstimo, se perderam o teto).
    val opcoes = remember {
        val comTeto = m.porTipo("categoria").mapNotNull { it.meta.categoriaId }.toSet() + setOf(e.de, e.para)
        banco.categorias("gasto", true).filter { it.id in comTeto }
    }
    val centavos = Dinheiro.ler(valor)
    Folha(aoFechar, "Emprestar teto em ${MESES[e.mes.monthValue - 1].lowercase()}", "Se passar do que sobra na origem, vale só a parte que cabe.") {
        listOf("De" to de, "Para" to para).forEachIndexed { i, (rotulo, atual) ->
            CartaoM3(Modifier.padding(bottom = 8.dp)) {
                Text(rotulo, style = MaterialTheme.typography.titleSmallEmphasized, color = Suave)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    opcoes.forEach { c -> Ficha(c.nome, atual == c.id, cor(c.cor)) { if (i == 0) de = c.id else para = c.id } }
                }
            }
        }
        CampoTexto(valor, { valor = it }, "Valor (R$)", teclado = DECIMAL, fundo = Cartao)
        Spacer(Modifier.height(16.dp))
        Botao("Salvar empréstimo", icone = R.drawable.ic_ok, ativo = de != 0L && para != 0L && (centavos ?: 0) > 0) {
            if (de == para) return@Botao avisoPorCima(ctx, "De e Para precisam ser categorias diferentes.")
            try {
                banco.salvarEmprestimo(e.copy(de = de, para = para, valor = centavos!!))
                App.mudou()
                aoFechar()
            } catch (x: Exception) {
                avisoPorCima(ctx, "Não salvou: ${x.message}")
            }
        }
        if (e.id != 0L) {
            Spacer(Modifier.height(8.dp))
            Botao("Desfazer empréstimo", estilo = Estilo.Perigo, icone = R.drawable.ic_apagar) {
                banco.apagarEmprestimo(e.id)
                App.mudou()
                aoFechar()
            }
        }
    }
}

// ---------------- Caixinhas ----------------

@Composable
private fun ParteCaixinhas(banco: Banco) {
    val v = App.versao
    val r = remember(v) { resumoCaixinhas(banco) }
    var editando by remember { mutableStateOf<SaldoCaixinha?>(null) }
    var nova by remember { mutableStateOf(false) }
    val c = CorInvestimento
    Destacado(
        "Total nas caixinhas", r.total, comoFundo(c), comoTexto(c),
        "Saldo inicial mais depósitos, menos resgates, até ${MESES[r.ate.monthValue - 1].lowercase()}"
    )
    Spacer(Modifier.height(12.dp))
    r.ativas.forEach { s -> CartaoCaixinha(s) { editando = s } }
    Spacer(Modifier.height(4.dp))
    Botao("Nova caixinha", icone = R.drawable.ic_mais) { nova = true }
    val encerradas = r.lista.filter { !it.x.ativa }
    if (encerradas.isNotEmpty()) {
        TituloGrupo("Encerradas")
        Lista {
            encerradas.forEachIndexed { i, s ->
                ItemLista(
                    s.x.nome, i, encerradas.size, c = Suave, esquerda = { Emblema(R.drawable.ic_caixinha, cor(null)) },
                    direita = { Text(Dinheiro.txt(s.atual), style = MaterialTheme.typography.titleSmallEmphasized) }
                ) { editando = s }
            }
        }
    }
    Enquanto(nova) { EditorCaixinha(banco, Caixinha(nome = ""), r) { nova = false } }
    Enquanto(editando) { EditorCaixinha(banco, it.x, r) { editando = null } }
}

@Composable
private fun CartaoCaixinha(s: SaldoCaixinha, aoTocar: () -> Unit) {
    Surface(aoTocar, Modifier.fillMaxWidth().padding(bottom = 8.dp), shape = MaterialTheme.shapes.extraLarge, color = Cartao) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Emblema(R.drawable.ic_caixinha, CorInvestimento)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(s.x.nome, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    ValorQueCabe(Dinheiro.txt(s.atual), MaterialTheme.typography.titleLargeEmphasized)
                }
                Icone(R.drawable.ic_editar, Modifier.size(20.dp), Suave, "Editar")
            }
            AlvoDaCaixinha(s)
        }
    }
}

/** Barra do alvo, quanto depositar por mês e a previsão. */
@Composable
fun AlvoDaCaixinha(s: SaldoCaixinha) {
    val alvo = s.alvo
    if (alvo == null || alvo <= 0) {
        Text(
            if (s.x.reserva) "O alvo aparece quando houver um mês encerrado com gastos ou um teto do mês." else "Sem alvo",
            style = MaterialTheme.typography.bodyMedium, color = Suave, modifier = Modifier.padding(top = 10.dp)
        )
        return
    }
    val fracao = maxOf(0L, s.atual).toDouble() / alvo
    Spacer(Modifier.height(12.dp))
    BarraMeta(fracao, noGrafico(CorInvestimento), MaterialTheme.colorScheme.surfaceContainerHighest, "alvo ${s.x.id}")
    Spacer(Modifier.height(6.dp))
    Text("${pct(fracao)} de ${Dinheiro.txt(alvo)}", style = MaterialTheme.typography.bodyMedium)
    s.textoDoAlvo()?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = if (s.atingiu) CorBoa else Suave) }
}

@Composable
private fun EditorCaixinha(banco: Banco, x: Caixinha, r: ResumoCaixinhas, aoFechar: () -> Unit) {
    val ctx = LocalContext.current
    val nova = x.id == 0L
    val usos = remember { if (nova) 0 else banco.usos("caixinhas", x.id) }
    var nome by remember { mutableStateOf(x.nome) }
    var alvo by remember { mutableStateOf(x.alvo?.let(Dinheiro::editavel) ?: "") }
    var prazo by remember { mutableStateOf(x.prazo) }
    var inicial by remember { mutableStateOf(if (x.saldoInicial == 0L) "" else Dinheiro.editavel(x.saldoInicial)) }
    var real by remember { mutableStateOf(x.saldoReal?.let(Dinheiro::editavel) ?: "") }
    var meses by remember { mutableStateOf(x.mesesReserva) }
    var ativa by remember { mutableStateOf(x.ativa) }
    var escolherPrazo by remember { mutableStateOf(false) }
    var confirmar by remember { mutableStateOf(false) }

    if (escolherPrazo) {
        FolhaPrazo(prazo, { escolherPrazo = false }) {
            prazo = it
            escolherPrazo = false
        }
        return
    }
    val sub = when {
        nova -> null
        usos > 0 -> "Usada em $usos ${if (usos == 1) "lançamento" else "lançamentos"}."
        else -> "Ainda não tem lançamentos."
    }
    Folha(aoFechar, if (nova) "Nova caixinha" else "Editar caixinha", sub) {
        CampoTexto(nome, { nome = it }, "Nome", fundo = Cartao, teclado = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
        Spacer(Modifier.height(8.dp))
        if (x.reserva) CartaoM3 {
            Text("Alvo automático", style = MaterialTheme.typography.titleSmallEmphasized, color = Suave)
            Spacer(Modifier.height(8.dp))
            Seletor(listOf(Opcao("6", "6 meses"), Opcao("12", "12 meses")), meses.toString()) { meses = it.toInt() }
            Text(
                if (r.gastoMedio == null) "O alvo aparece quando houver um mês encerrado com gastos ou um teto do mês."
                else "Alvo: ${Dinheiro.txt(r.gastoMedio * meses)}. Base: ${r.baseDoAlvo}.",
                style = MaterialTheme.typography.bodyMedium, color = Suave, modifier = Modifier.padding(top = 10.dp)
            )
        } else CampoTexto(alvo, { alvo = it }, "Alvo (R$)", dica = "opcional", teclado = DECIMAL, fundo = Cartao)
        Spacer(Modifier.height(8.dp))
        Lista {
            ItemLista(
                prazo?.let { "Prazo: " + nomeMes(it) } ?: "Prazo (opcional)", 0, 1,
                direita = {
                    if (prazo == null) Seta() else IconButton({ prazo = null }) { Icone(R.drawable.ic_fechar, descricao = "Tirar o prazo") }
                }
            ) { escolherPrazo = true }
        }
        Spacer(Modifier.height(8.dp))
        CampoTexto(inicial, { inicial = it }, "Saldo em 01/01/$PRIMEIRO_ANO (R$)", dica = "0,00", teclado = DECIMAL, fundo = Cartao)
        Spacer(Modifier.height(8.dp))
        CampoTexto(real, { real = it }, "Saldo real hoje (R$)", dica = "opcional", teclado = DECIMAL, fundo = Cartao)
        Text(
            "Use o saldo real para incluir o rendimento. " +
                if (x.realEm != null) "O último foi informado em ${x.realEm.format(FmtData)}; os lançamentos com data depois dela somam nele."
                else "Os lançamentos com data depois de hoje somam nele.",
            style = MaterialTheme.typography.bodyMedium, color = Suave, modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 6.dp)
        )
        if (!nova && !x.reserva) {
            Spacer(Modifier.height(12.dp))
            Seletor(listOf(Opcao("ativa", "Ativa"), Opcao("encerrada", "Encerrada")), if (ativa) "ativa" else "encerrada") { ativa = it == "ativa" }
        }
        Spacer(Modifier.height(16.dp))
        fun invalido(t: String) = t.isNotBlank() && Dinheiro.ler(t) == null
        Botao("Salvar caixinha", icone = R.drawable.ic_ok, ativo = nome.isNotBlank() && !invalido(alvo) && !invalido(inicial) && !invalido(real)) {
            if (banco.caixinhas(true).any { it.id != x.id && it.nome.equals(nome.trim(), true) }) {
                return@Botao avisoPorCima(ctx, "Já existe uma caixinha com esse nome (talvez encerrada).")
            }
            val novoReal = Dinheiro.ler(real)
            try {
                banco.salvarCaixinha(
                    x.copy(
                        nome = nome.trim(), alvo = Dinheiro.ler(alvo)?.takeIf { it > 0 }, prazo = prazo, saldoInicial = Dinheiro.ler(inicial) ?: 0,
                        saldoReal = novoReal,
                        // A data só muda quando o valor muda.
                        realEm = if (novoReal == null) null else if (novoReal == x.saldoReal) x.realEm else hoje(),
                        mesesReserva = meses, ativa = ativa
                    )
                )
                App.mudou()
                aoFechar()
                aviso(ctx, "Caixinha salva")
            } catch (e: Exception) {
                avisoPorCima(ctx, "Não salvou: ${e.message}")
            }
        }
        if (!nova && !x.reserva && usos == 0) {
            Spacer(Modifier.height(8.dp))
            Botao(if (confirmar) "Toque de novo para apagar" else "Apagar", estilo = Estilo.Perigo, icone = R.drawable.ic_apagar) {
                if (!confirmar) confirmar = true else {
                    banco.apagarCadastro("caixinhas", x.id)
                    App.mudou()
                    aoFechar()
                }
            }
        }
    }
}

/** Mês e ano do prazo, que pode passar dos anos do app. */
@Composable
private fun FolhaPrazo(atual: YearMonth?, aoFechar: () -> Unit, aoEscolher: (YearMonth) -> Unit) {
    var ano by remember { mutableStateOf(atual?.year ?: mesPadrao().year) }
    Folha(aoFechar, "Prazo") {
        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            FilledTonalIconButton({ ano-- }, enabled = ano > PRIMEIRO_ANO) { Icone(R.drawable.ic_anterior, descricao = "Ano anterior") }
            Text("$ano", Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.titleLargeEmphasized)
            FilledTonalIconButton({ ano++ }, enabled = ano < mesPadrao().year + 40) { Icone(R.drawable.ic_proximo, descricao = "Próximo ano") }
        }
        GradeMeses(atual?.takeIf { it.year == ano }?.monthValue) { aoEscolher(YearMonth.of(ano, it)) }
    }
}

/** Quanto havia na conta em 01/01: o saldo de janeiro começa daí. */
@Composable
fun FolhaSaldoDaConta(banco: Banco, ano: Int, aoFechar: () -> Unit) {
    val ctx = LocalContext.current
    var texto by remember { mutableStateOf(banco.saldoDaConta(ano)?.let(Dinheiro::editavel) ?: "") }
    Folha(
        aoFechar, "Saldo em 01/01/$ano",
        explicaSaldoInicial(ano, "as caixinhas")
    ) {
        CampoTexto(texto, { texto = it }, "Saldo da conta (R$)", dica = "0,00", teclado = DECIMAL, fundo = Cartao)
        Spacer(Modifier.height(16.dp))
        Botao("Salvar saldo", icone = R.drawable.ic_ok, ativo = texto.isBlank() || Dinheiro.ler(texto) != null) {
            try {
                banco.salvarSaldoDaConta(ano, Dinheiro.ler(texto))
                App.mudou()
                aoFechar()
                aviso(ctx, "Saldo salvo")
            } catch (e: Exception) {
                avisoPorCima(ctx, "Não salvou: ${e.message}")
            }
        }
    }
}

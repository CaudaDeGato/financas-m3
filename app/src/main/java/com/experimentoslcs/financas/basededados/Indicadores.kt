@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.experimentoslcs.financas.basededados

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs

val CorFixo = Color(0xFF5B6BD6)
private val CorVariavel = Color(0xFF9CC5B5)
private val CorAssinatura = Color(0xFF00838F)
val CorSuperfluo = Color(0xFFF5B400)
private const val SEM_COR = "#78909C"
val INICIAIS = listOf("J", "F", "M", "A", "M", "J", "J", "A", "S", "O", "N", "D")
private val CURTOS = listOf("Jan", "Fev", "Mar", "Abr", "Mai", "Jun", "Jul", "Ago", "Set", "Out", "Nov", "Dez")

/**
 * Indicadores do mês e do ano; os de metas e caixinhas estão em IndicadoresMetas.kt.
 * Mês: resumo, metas, Fique de olho, categorias (tocar abre o detalhe), formas, assinaturas, fixos, supérfluos,
 * faturas e parceladas, ganhos, ganhos x gastos, investimentos.
 * Ano: resumo e projeção, evolução, custo fixo, categorias em cada mês, placar das metas, caixinhas.
 */
@Composable
fun TelaIndicadores(mes: YearMonth, aoMudarMes: (YearMonth) -> Unit, detalhe: Long?, aoDetalhe: (Long?) -> Unit) {
    val banco = App.banco ?: return
    val v = App.versao
    var aba by rememberSaveable { mutableStateOf("mes") }
    var escolherMes by remember { mutableStateOf(false) }
    val cats = remember(v) { banco.categorias("gasto", true).associateBy { it.id } }
    val formas = remember(v) { banco.itens("formas", true).associateBy { it.id } }
    PaginaComAno(mes, aoMudarMes, mostrarAno = detalhe == null) {
        if (detalhe != null) {
            Lugar("categoria/$detalhe/$mes") { DetalheCategoria(banco, mes, detalhe, cats, formas) }
        } else {
            Seletor(listOf(Opcao("mes", "Mês"), Opcao("ano", "Ano ${mes.year}")), aba) { aba = it }
            Spacer(Modifier.height(12.dp))
            AvisoDoAno(banco, mes.year)
            Column(Modifier.deslizando(if (aba == "mes") 0 else 1)) {
                if (aba == "mes") {
                    NavegaMes(mes, aoMudarMes) { escolherMes = true }
                    Spacer(Modifier.height(12.dp))
                    Column(Modifier.deslizando(mes)) { Lugar("indicadores/$mes") { AbaMes(banco, mes, cats, formas) { aoDetalhe(it) } } }
                } else {
                    Column(Modifier.deslizando(mes.year)) { Lugar("indicadores/${mes.year}") { AbaAno(banco, cats, mes.year) } }
                }
            }
        }
    }
    Enquanto(escolherMes) { FolhaMes(mes, anosDoApp(), { escolherMes = false }, aoMudarMes) }
}

/**
 * Resumo: o saldo num número só, com o que veio de antes e os saques em avisos dentro dele; o [alerta],
 * se houver; recebido e gasto; e o guardado, se houver. Em janeiro e no ano, tocar no aviso muda o saldo de 01/01.
 * O saldo em 01/01 pode ser ocultado nos Ajustes ([ItemIndicador.SALDO_INICIAL]), sem mudar o saldo.
 */
@Composable
private fun Resumo(banco: Banco, rotulo: String, mes: YearMonth, anterior: Long, saldo: Long, t: Totais, informado: Boolean, alerta: @Composable () -> Unit = {}) {
    val mostrarAntes = mes.monthValue != 1 || !informado || App.mostra(ItemIndicador.SALDO_INICIAL)
    var editar by remember { mutableStateOf(false) }
    CartaoSaldo(
        rotulo, saldo, listOfNotNull(
            (if (mostrarAntes) avisoDeAntes(mes, anterior, informado) else null)?.let { AvisoSaldo(it, R.drawable.ic_historico, if (mes.monthValue == 1) ({ editar = true }) else null) },
            avisoDoSaque(t)?.let { AvisoSaldo(it, R.drawable.ic_caixinha) }
        )
    )
    alerta()
    Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Kpi("Recebido", Dinheiro.txt(t.recebido), Modifier.weight(1f), CorBoa, R.drawable.ic_ganho, Cartao)
        Kpi("Gasto", Dinheiro.txt(t.gasto), Modifier.weight(1f), CorRuim, R.drawable.ic_gasto, Cartao)
    }
    if (t.depositado > 0) Kpi("Guardado", Dinheiro.txt(t.depositado), Modifier.fillMaxWidth().padding(bottom = 8.dp), comoTexto(CorInvestimento), R.drawable.ic_caixinha, Cartao)
    Enquanto(editar) { FolhaSaldoDaConta(banco, mes.year) { editar = false } }
}

/** Avisa que os gastos passaram do recebido e o mês só fecha por causa do saldo que veio de antes ou de um saque. */
@Composable
private fun AlertaDaAjuda(mes: YearMonth, a: Ajuda, informado: Boolean) {
    val (titulo, texto) = textoDaAjuda(mes, a, informado)
    Surface(
        Modifier.fillMaxWidth().padding(top = 8.dp), shape = MaterialTheme.shapes.largeIncreased, color = comoFundo(CorAtencao),
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icone(R.drawable.ic_sino, Modifier.size(24.dp), comoTexto(CorAtencao))
            Column(Modifier.padding(start = 14.dp)) {
                Text(titulo, style = MaterialTheme.typography.titleSmallEmphasized, color = comoTexto(CorAtencao))
                Text(texto, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

// ---------------- Aba Mês ----------------

@Composable
private fun AbaMes(banco: Banco, mes: YearMonth, cats: Map<Long, Categoria>, formas: Map<Long, Item>, aoAbrir: (Long) -> Unit) {
    val v = App.versao
    val lancs = remember(mes, v) { banco.lancamentos(mes) }
    val t = remember(lancs) { Totais(lancs) }
    val gastos = t.gastos
    val gasto = t.gasto
    val metas = remember(mes, v) { metasDoMes(banco, mes) }
    val caixinhas = remember(v) { resumoCaixinhas(banco) }
    val todas = remember(v) { cats + banco.categorias("ganho", true).associateBy { it.id } }

    val saldos = remember(mes.year, v) { saldosDoAno(banco, mes.year) }
    Resumo(
        banco, "Saldo do mês", mes, saldos.anterior(mes), saldos.saldo(mes), t, saldos.informado
    ) { saldos.ajuda(mes)?.let { AlertaDaAjuda(mes, it, saldos.informado) } }
    Spacer(Modifier.height(4.dp))
    MetasNosIndicadores(metas)

    FiqueDeOlho(banco, mes, saldos, cats)

    Secao("Gastos por categoria", if (gastos.isEmpty()) null else "Toque numa categoria para ver o detalhe.") {
        Rosca(porCategoria(gastos, cats), "Nenhum gasto neste mês ainda.", icones = true) { f -> aoAbrir(f.id) }
        val media = App.mostra(ItemIndicador.MEDIA_POR_DIA)
        val maior = App.mostra(ItemIndicador.MAIOR_GASTO)
        if (gastos.isNotEmpty() && (media || maior)) {
            // No mês corrente a média é pelos dias que já passaram.
            val hoje = hoje()
            val dias = if (YearMonth.from(hoje) == mes) hoje.dayOfMonth else mes.lengthOfMonth()
            Spacer(Modifier.height(12.dp))
            GradeKpis(
                listOfNotNull(
                    if (media) Triple("Média por dia", Dinheiro.txt(gasto / dias), null) else null,
                    if (maior) Triple("Maior gasto", Dinheiro.txt(gastos.maxOf { it.valor }), null) else null
                )
            )
        }
    }

    Secao("Formas de pagamento") {
        Rosca(porForma(gastos, formas), "Nenhum gasto neste mês ainda.")
    }

    Secao("Assinaturas x avulsos", "Pelo tipo de gasto Assinatura.") {
        val lista = gastos.filter { it.assinatura }
        val assinaturas = lista.sumOf { it.valor }
        Duas("Assinaturas", assinaturas, CorAssinatura, "Avulsos", gasto - assinaturas, CorVariavel)
        MetaDaSecao(metas, "assinaturas")
        DobraLancamentos(lista, cats)
    }

    Secao("Gastos fixos x variáveis", "Pelo tipo de gasto Fixo.") {
        val fixo = gastos.filter { it.fixo }.sumOf { it.valor }
        Duas("Fixos", fixo, CorFixo, "Variáveis", gasto - fixo, CorVariavel)
        MetaDaSecao(metas, "fixos")
        DobraLancamentos(gastos.filter { it.fixo }, cats)
    }

    Secao("Essenciais x supérfluos", "Pelo tipo de gasto Supérfluo.") {
        val sup = gastos.filter { it.superfluo }.sumOf { it.valor }
        Duas("Supérfluos", sup, CorSuperfluo, "Essenciais", gasto - sup, CorGanho)
        MetaDaSecao(metas, "superfluos")
        DobraLancamentos(gastos.filter { it.superfluo }, cats)
    }

    FaturasParceladas(mes, gastos, formas, metas)
    GanhosDoMes(t, todas)
    GanhosXGastos(mes, t, saldos, todas, formas)
    InvestimentosDoMes(mes, t, caixinhas)
}

/** A barra da meta ligada ao indicador, se ela existir no mês. */
@Composable
private fun MetaDaSecao(metas: MetasDoMes, vararg tipos: String) {
    val linhas = metas.porTipo(*tipos)
    if (linhas.isEmpty()) return
    Spacer(Modifier.height(10.dp))
    linhas.forEach { CartaoDaMeta(it, Dentro) }
}

@Composable
private fun FiqueDeOlho(banco: Banco, mes: YearMonth, saldos: Saldos, cats: Map<Long, Categoria>) {
    val v = App.versao
    if (mes <= YearMonth.of(PRIMEIRO_ANO, 1)) {
        Secao("Fique de olho") { Vazio("Janeiro não tem mês anterior em $PRIMEIRO_ANO para comparar.") }
        return
    }
    val antes = mes.minusMonths(1)
    val hoje = hoje()
    val c = remember(mes, v, hoje) { Comparacao(banco, mes, saldos, hoje) }
    val nomeAntes = MESES[antes.monthValue - 1].lowercase()
    val sub = if (c.corrente) "Até hoje, comparado com $nomeAntes até o mesmo dia." else "Comparado com $nomeAntes."
    Secao("Fique de olho", sub) {
        val agora = c.agora.gastos.groupBy { it.categoriaId }.mapValues { e -> e.value.sumOf { it.valor } }
        val antigo = c.anterior.gastos.groupBy { it.categoriaId }.mapValues { e -> e.value.sumOf { it.valor } }
        val difs = (agora.keys + antigo.keys).map { id ->
            Triple(id, agora[id] ?: 0L, antigo[id] ?: 0L)
        }.filter { it.second != it.third }
        val subiram = difs.filter { it.second > it.third }.sortedByDescending { it.second - it.third }.take(3)
        val cairam = difs.filter { it.second < it.third }.sortedByDescending { it.third - it.second }.take(2)
        val linhas = subiram + cairam
        Lista {
            val n = linhas.size + 3
            LinhaVariacao("Saldo", c.saldo, c.saldoAntes, 0, n, subirBom = true)
            LinhaVariacao("Recebido", c.agora.recebido, c.anterior.recebido, 1, n, subirBom = true)
            LinhaVariacao("Gasto total", c.agora.gasto, c.anterior.gasto, 2, n)
            linhas.forEachIndexed { i, (id, a, b) ->
                LinhaVariacao(id?.let { cats[it]?.nome } ?: "Sem categoria", a, b, i + 3, n)
            }
        }
        // O saque melhora o saldo sem ser ganho: sem o aviso, a comparação enganaria.
        avisoDoSaque(c.agora)?.let {
            Text("O saldo i${it.drop(1)}.", style = MaterialTheme.typography.bodyMedium, color = Suave, modifier = Modifier.padding(top = 8.dp))
        }
        if (linhas.isEmpty()) {
            Spacer(Modifier.height(8.dp))
            Vazio("Nenhuma categoria mudou em relação a $nomeAntes.")
        }
    }
}

/** Quanto mudou em relação ao mês anterior: nos gastos subir é vermelho; com [subirBom], verde. */
@Composable
private fun LinhaVariacao(nome: String, agora: Long, antes: Long, i: Int, total: Int, subirBom: Boolean = false) {
    val dif = agora - antes
    val c = when {
        dif != 0L -> if ((dif > 0) == subirBom) CorGanho else CorGasto
        else -> cor(SEM_COR)
    }
    // De zero ou de um valor negativo não há porcentagem que faça sentido.
    val p = if (antes <= 0L) (if (antes == 0L && agora > 0) "novo" else "") else pct(abs(dif).toDouble() / antes).let { (if (dif >= 0) "+" else "−") + it }
    ItemLista(
        nome, i, total, sub = "${if (dif >= 0) "+" else "−"}${Dinheiro.txt(abs(dif))}", fundo = Dentro,
        esquerda = { Emblema(if (dif > 0) R.drawable.ic_subiu else if (dif < 0) R.drawable.ic_caiu else R.drawable.ic_ok, c, forma = CircleShape) },
        direita = { Text(p, style = MaterialTheme.typography.titleMediumEmphasized, color = comoTexto(c)) }
    )
}

@Composable
private fun FaturasParceladas(mes: YearMonth, gastos: List<Lanc>, formas: Map<Long, Item>, metas: MetasDoMes) {
    val credito = gastos.filter { l -> l.formaId?.let { formas[it] }?.let { ehCredito(it.nome) } == true }.sumOf { it.valor }
    val parceladas = parceladas(gastos)
    val futuro = parcelasFuturas(gastos)
    Secao("Faturas e parceladas", "Parcelas que ainda vêm, pela Parcela/De dos gastos deste mês.") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Kpi("No crédito", Dinheiro.txt(credito), Modifier.weight(1f))
            Kpi("Ainda vêm", Dinheiro.txt(futuro), Modifier.weight(1f), if (futuro > 0) CorRuim else null)
        }
        MetaDaSecao(metas, "fatura", "parcelas")
        if (parceladas.isEmpty()) {
            Spacer(Modifier.height(8.dp))
            Vazio("Nenhuma compra parcelada neste mês.")
            return@Secao
        }
        // Quanto cai em cada mês seguinte.
        val porMes = sortedMapOf<YearMonth, Long>()
        parceladas.forEach { l ->
            for (k in 1..(l.de!! - l.parcela!!)) {
                val m = mes.plusMonths(k.toLong())
                porMes[m] = (porMes[m] ?: 0L) + l.valor
            }
        }
        Subtitulo("Nos próximos meses")
        // Mês a mês até o último ano que aparece no app; o que passa dele, somado.
        val ultimo = anosDoApp().last
        porMes.filterKeys { it.year <= ultimo }.forEach { (m, valor) -> LinhaValor(nomeMes(m), Dinheiro.txt(valor)) }
        val depois = porMes.filterKeys { it.year > ultimo }.values.sum()
        if (depois > 0) LinhaValor("Depois de $ultimo", Dinheiro.txt(depois))
        Subtitulo("Compras parceladas")
        Lista {
            parceladas.sortedByDescending { (it.de!! - it.parcela!!) * it.valor }.forEachIndexed { i, l ->
                val p = l.parcela!!
                val d = l.de!!
                ItemLista(
                    l.descricao, i, parceladas.size, sub = "$p de $d · ${Dinheiro.txt(l.valor)} por mês", fundo = Dentro,
                    esquerda = {
                        Box(contentAlignment = Alignment.Center) {
                            CircularWavyProgressIndicator(progress = { p.toFloat() / d }, modifier = Modifier.size(44.dp))
                            Text("$p/$d", style = MaterialTheme.typography.labelSmall)
                        }
                    },
                    direita = {
                        Column(horizontalAlignment = Alignment.End) {
                            Text(Dinheiro.txt((d - p) * l.valor), style = MaterialTheme.typography.titleSmallEmphasized, color = MaterialTheme.colorScheme.onSurface)
                            Text("faltam ${d - p}", style = MaterialTheme.typography.bodySmall, color = Suave)
                        }
                    }
                )
            }
        }
    }
}

// ---------------- Detalhe de uma categoria ----------------

@Composable
private fun DetalheCategoria(
    banco: Banco, mes: YearMonth, id: Long, cats: Map<Long, Categoria>, formas: Map<Long, Item>
) {
    val v = App.versao
    val todos = remember(mes, v) { banco.lancamentos(mes).filter { it.tipo == "gasto" } }
    val subs = remember(v) { banco.subcategorias(true).associateBy { it.id } }
    val lista = todos.filter { (it.categoriaId ?: -1L) == id }
    val c = cats[id]
    val total = lista.sumOf { it.valor }
    val doMes = todos.sumOf { it.valor }
    val base = cor(c?.cor)
    Destacado(
        nomeMes(mes), total, comoFundo(base), comoTexto(base),
        if (doMes > 0) pct(total.toDouble() / doMes) + " do gasto do mês" else null
    )
    Spacer(Modifier.height(12.dp))
    val metas = remember(mes, v) { metasDoMes(banco, mes).daCategoria(id, subs.values.filter { it.categoriaId == id }.map { it.id }.toSet()) }
    if (metas.isNotEmpty()) Secao("Metas") { metas.forEach { CartaoDaMeta(it, Dentro) } }
    if (lista.isNotEmpty()) Secao("Números do mês") {
        GradeKpis(listOf(Triple("Maior gasto", Dinheiro.txt(lista.maxOf { it.valor }), null), Triple("Média por lançamento", Dinheiro.txt(total / lista.size), null)))
    }
    Secao("Por subcategoria") {
        val ordem = subs.values.filter { it.categoriaId == id }.map { it.id }
        val fatias = lista.groupBy { it.subId }.map { (sid, ls) ->
            val i = ordem.indexOf(sid).let { if (it < 0) PALETA.size - 1 else it }
            Fatia(sid?.let { subs[it]?.nome } ?: "Sem subcategoria", PALETA[i % PALETA.size], ls.sumOf { it.valor })
        }.sortedByDescending { it.valor }
        Rosca(fatias, "Nenhum gasto nesta categoria no mês.")
    }
    Secao("Por forma de pagamento") {
        Rosca(porForma(lista, formas), "Nenhum gasto nesta categoria no mês.")
    }
    if (lista.isNotEmpty()) Secao("Perfil dos gastos") {
        listOf(
            Triple("Assinaturas", lista.filter { it.assinatura }, CorAssinatura), Triple("Fixos", lista.filter { it.fixo }, CorFixo),
            Triple("Supérfluos", lista.filter { it.superfluo }, CorSuperfluo)
        ).forEach { (nome, ls, c) ->
            val valor = ls.sumOf { it.valor }
            LinhaLegenda(nome, noGrafico(c), valor, total)
            BarraMeta(valor.toDouble() / total, noGrafico(c), MaterialTheme.colorScheme.surfaceContainerHighest, nome)
            Spacer(Modifier.height(8.dp))
        }
    }
    Secao("Lançamentos", if (lista.isEmpty()) null else "${lista.size} ${if (lista.size == 1) "lançamento" else "lançamentos"}") {
        if (lista.isEmpty()) Vazio("Nenhum gasto nesta categoria no mês.")
        else Lista { lista.forEachIndexed { i, l -> LinhaLanc(l, c?.nome ?: "", i, lista.size, Dentro) } }
    }
}

// ---------------- Aba Ano ----------------

@Composable
private fun AbaAno(banco: Banco, cats: Map<Long, Categoria>, qual: Int) {
    val v = App.versao
    val ano = remember(qual, v) { banco.lancamentosDoAno(qual) }
    val saldos = remember(qual, v) { saldosDoAno(banco, qual) }
    val porMes = saldos.meses
    val dezembro = YearMonth.of(qual, 12)
    val t = remember(ano) { Totais(ano) }
    val rec = LongArray(12) { porMes[it].recebido }
    val gas = LongArray(12) { porMes[it].gasto }
    val meses = (0 until 12).filter { !porMes[it].vazio }
    val caixinhas = remember(v) { resumoCaixinhas(banco) }
    val metas = remember(qual, v) {
        val c = Cadastros(banco, qual)
        (1..12).map { m -> YearMonth.of(qual, m).let { mes -> calcularMetas(c, mes, ano.filter { it.mes == mes }, banco.emprestimos(mes)) } }
    }

    val saldo = saldos.saldo(dezembro)
    Resumo(banco, "Saldo do ano", YearMonth.of(qual, 1), saldos.inicio, saldo, t, saldos.informado)
    if (meses.isNotEmpty()) {
        // Média dos meses com lançamento, aplicada aos meses que faltam depois do último.
        val faltam = 12 - (meses.last() + 1)
        val projetada = saldo + t.semSaques / meses.size * faltam
        CartaoM3 {
            Text("Saldo projetado até dezembro", style = MaterialTheme.typography.titleMedium, color = Suave)
            ValorQueCabe(
                Dinheiro.txt(projetada), MaterialTheme.typography.headlineMediumEmphasized, Modifier.padding(vertical = 2.dp),
                if (projetada < 0) CorRuim else CorBoa
            )
            Text(
                "Pela média do que cada mês somou ao saldo, em ${meses.size} ${if (meses.size == 1) "mês" else "meses"} com lançamentos" +
                    (if (t.resgatado > 0) ", sem contar os saques." else ".") +
                    if (t.depositado > 0) " No mesmo ritmo, você terá guardado ${Dinheiro.txt(t.depositado + t.depositado / meses.size * faltam)}" +
                        (if (t.recebido > 0) " (${pct(t.depositado.toDouble() / t.recebido)} do que recebe)." else ".") else "",
                style = MaterialTheme.typography.bodyMedium, color = Suave
            )
        }
    }
    Spacer(Modifier.height(12.dp))

    Secao("Evolução mês a mês") {
        if (meses.isEmpty()) {
            Vazio("Aparece quando houver meses com lançamentos.")
            return@Secao
        }
        val maximo = maxOf(rec.max(), gas.max(), 1L)
        val barras = crescer()
        Canvas(Modifier.fillMaxWidth().height(168.dp).then(barras.modifier)) {
            val grupo = size.width / 12f
            val barra = grupo * 0.36f
            val raio = CornerRadius(barra / 2)
            for (i in 0 until 12) {
                val x = grupo * i + grupo * 0.1f
                val hr = size.height * rec[i] / maximo * barras.parte
                val hg = size.height * gas[i] / maximo * barras.parte
                drawRoundRect(CorGanho, Offset(x, size.height - hr), Size(barra, hr), raio)
                drawRoundRect(CorGasto, Offset(x + barra + grupo * 0.08f, size.height - hg), Size(barra, hg), raio)
            }
        }
        RotulosMeses()
        Row(Modifier.padding(top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Ponto(CorGanho)
            Text("Recebido", Modifier.padding(start = 6.dp, end = 16.dp), style = MaterialTheme.typography.labelLarge, color = Suave)
            Ponto(CorGasto)
            Text("Gasto", Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelLarge, color = Suave)
        }
        LinhaTabela("Mês", "Recebido", "Gasto", "Saldo", cabecalho = true)
        meses.forEach { i ->
            val m = YearMonth.of(qual, i + 1)
            val s = saldos.saldo(m)
            LinhaTabela(
                CURTOS[i], numero(rec[i]), numero(gas[i]), numero(s), corSaldo = if (s < 0) CorRuim else CorBoa,
                alerta = saldos.ajuda(m) != null
            )
        }
        if (meses.any { saldos.ajuda(YearMonth.of(qual, it + 1)) != null }) Row(
            Modifier.padding(start = 12.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            Icone(R.drawable.ic_sino, Modifier.size(16.dp), comoTexto(CorAtencao))
            Text("Só fecha com a sobra do mês anterior ou um saque.", Modifier.padding(start = 6.dp), style = MaterialTheme.typography.bodyMedium, color = Suave)
        }
    }

    CustoFixoNoAno(porMes)
    CategoriasNoAno(t.gastos, cats)
    PlacarDasMetas(metas)
    CaixinhasNoAno(caixinhas, qual)
}

/** Valor sem o "R$", para a tabela caber na largura do celular. */
private fun numero(centavos: Long): String = String.format(LOCAL, "%,.2f", centavos / 100.0)

@Composable
private fun LinhaTabela(a: String, b: String, c: String, d: String, cabecalho: Boolean = false, corSaldo: Color = Color.Unspecified, alerta: Boolean = false) {
    val estilo = if (cabecalho) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyMedium
    val tinta = if (cabecalho) Suave else Color.Unspecified
    Row(
        Modifier.fillMaxWidth()
            .then(if (cabecalho || alerta) Modifier.clip(MaterialTheme.shapes.medium).background(if (alerta) comoFundo(CorAtencao) else Dentro) else Modifier)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(a, Modifier.width(34.dp), style = if (cabecalho) estilo else MaterialTheme.typography.titleSmallEmphasized, color = tinta)
        Box(Modifier.width(16.dp)) { if (alerta) Icone(R.drawable.ic_sino, Modifier.size(16.dp), comoTexto(CorAtencao)) }
        Text(b, Modifier.weight(1f), style = estilo, color = tinta, textAlign = TextAlign.End, maxLines = 1)
        Text(c, Modifier.weight(1f), style = estilo, color = tinta, textAlign = TextAlign.End, maxLines = 1)
        Text(
            d, Modifier.weight(1f), style = if (cabecalho) estilo else MaterialTheme.typography.titleSmallEmphasized,
            color = if (cabecalho) Suave else corSaldo, textAlign = TextAlign.End, maxLines = 1
        )
    }
}

@Composable
private fun CategoriasNoAno(gastos: List<Lanc>, cats: Map<Long, Categoria>) {
    var sel by rememberSaveable { mutableStateOf<Long?>(null) }
    var modo by rememberSaveable { mutableStateOf("barras") }
    Secao("Categorias em cada mês", if (gastos.isEmpty()) null else "Toque numa categoria para ver os 12 meses dela.") {
        if (gastos.isEmpty()) {
            Vazio("Aparece quando houver gastos lançados.")
            return@Secao
        }
        val chave = { l: Lanc -> l.categoriaId ?: -1L }
        val ordem = gastos.groupBy(chave).mapValues { e -> e.value.sumOf { it.valor } }.entries.sortedByDescending { it.value }
        Seletor(listOf(Opcao("barras", "Barras"), Opcao("mapa", "Mapa de calor")), modo, Modifier.padding(bottom = 14.dp), 48.dp) { modo = it }
        val porMes = Array<Map<Long, Long>>(12) { m -> gastos.filter { it.mes.monthValue == m + 1 }.groupBy(chave).mapValues { e -> e.value.sumOf { it.valor } } }
        val maximo = maxOf(porMes.maxOf { it.values.sum() }, 1L)
        val corDe = { id: Long -> cor(cats[id]?.cor ?: SEM_COR) }
        // Categoria escolhida em cor cheia; as outras quase somem.
        val apagada by animateColorAsState(if (sel == null) Color.Transparent else Cartao.copy(alpha = 0.82f), label = "apagada")
        if (modo == "mapa") MapaDeCalor(ordem.map { it.key }, porMes, { cats[it]?.nome ?: "Sem categoria" }, corDe, sel) { sel = if (sel == it) null else it }
        else {
            val barras = crescer()
            Canvas(Modifier.fillMaxWidth().height(180.dp).then(barras.modifier)) {
                val grupo = size.width / 12f
                val barra = grupo * 0.66f
                val raio = CornerRadius(4.dp.toPx())
                val vao = 2.dp.toPx()
                for (m in 0 until 12) {
                    var topo = size.height
                    ordem.forEach { (id, _) ->
                        val valor = porMes[m][id] ?: 0L
                        if (valor > 0) {
                            val h = size.height * valor / maximo * barras.parte
                            topo -= h
                            val canto = Offset(grupo * m + grupo * 0.17f, topo)
                            val tam = Size(barra, maxOf(h - vao, 1f))
                            drawRoundRect(noGrafico(corDe(id)), canto, tam, raio)
                            if (sel != id) drawRoundRect(apagada, canto, tam, raio)
                        }
                    }
                }
            }
            RotulosMeses()
        }
        Spacer(Modifier.height(14.dp))
        val total = ordem.sumOf { it.value }
        Lista {
            ordem.forEachIndexed { i, (id, valor) ->
                val ativo = sel == id
                val nome = cats[id]?.nome ?: "Sem categoria"
                ItemLista(
                    nome, i, ordem.size, sub = pct(valor.toDouble() / total) + " do total", fundo = Dentro,
                    esquerda = { Emblema(iconeCategoria(nome), corDe(id)) },
                    direita = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(Dinheiro.txt(valor), style = MaterialTheme.typography.titleSmallEmphasized, color = MaterialTheme.colorScheme.onSurface)
                            // Setinha: mostra que dá para tocar e abrir os 12 meses da categoria.
                            Icone(R.drawable.ic_abrir, Modifier.padding(start = 4.dp).rotate(animateFloatAsState(if (ativo) 180f else 0f, Ritmo.lugar(), label = "setinha").value), Suave)
                        }
                    }
                ) { sel = if (ativo) null else id }
                AnimatedVisibility(ativo) {
                    Column(Modifier.fillMaxWidth().padding(start = 72.dp, end = 16.dp, top = 4.dp, bottom = 12.dp)) {
                        for (m in 0 until 12) {
                            val x = porMes[m][id] ?: 0L
                            if (x > 0) LinhaValor(MESES[m], Dinheiro.txt(x))
                        }
                    }
                }
            }
        }
    }
}

// ---------------- Peças ----------------

fun porCategoria(gastos: List<Lanc>, cats: Map<Long, Categoria>): List<Fatia> =
    gastos.groupBy { it.categoriaId }.map { (id, ls) ->
        val c = id?.let { cats[it] }
        Fatia(c?.nome ?: "Sem categoria", c?.cor ?: SEM_COR, ls.sumOf { it.valor }, id ?: -1L)
    }.sortedByDescending { it.valor }

private fun porForma(gastos: List<Lanc>, formas: Map<Long, Item>): List<Fatia> =
    gastos.groupBy { it.formaId }.map { (id, ls) ->
        val f = id?.let { formas[it] }
        Fatia(f?.nome ?: "Sem forma", f?.cor ?: SEM_COR, ls.sumOf { it.valor }, id ?: -1L)
    }.sortedByDescending { it.valor }

/** Barra grossa dividida em dois lados, com um vão entre eles, e legenda (valor e %). */
@Composable
private fun Duas(rotA: String, a: Long, corA: Color, rotB: String, b: Long, corB: Color) {
    val total = a + b
    if (total <= 0L) return Vazio("Nenhum gasto neste mês ainda.")
    Row(Modifier.fillMaxWidth().height(28.dp).abrindo(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(a to corA, b to corB).filter { it.first > 0 }.forEach { (x, c) ->
            Box(Modifier.weight(x.toFloat()).widthIn(min = 8.dp).fillMaxHeight().clip(MaterialTheme.shapes.medium).background(c))
        }
    }
    Spacer(Modifier.height(10.dp))
    LinhaLegenda(rotA, corA, a, total)
    LinhaLegenda(rotB, corB, b, total)
}

@Composable
fun RotulosMeses() {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        INICIAIS.forEach { Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = Suave, textAlign = TextAlign.Center) }
    }
}

@Composable
private fun LinhaValor(rotulo: String, valor: String) {
    Row(Modifier.padding(vertical = 5.dp)) {
        Text(rotulo, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(valor, style = MaterialTheme.typography.titleSmallEmphasized)
    }
}

@Composable
private fun Subtitulo(texto: String) = Text(
    texto, style = MaterialTheme.typography.titleSmallEmphasized, color = DestaqueTexto,
    modifier = Modifier.padding(top = 18.dp, bottom = 6.dp)
)

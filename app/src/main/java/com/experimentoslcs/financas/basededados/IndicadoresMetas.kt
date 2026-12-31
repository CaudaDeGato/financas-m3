package com.experimentoslcs.financas.basededados

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs

// Indicadores de metas, custo fixo e caixinhas.

// ---------------- Mês ----------------

@Composable
fun MetasNosIndicadores(m: MetasDoMes) = Secao("Metas do mês") {
    if (m.linhas.isEmpty()) return@Secao Vazio("Nenhuma meta neste mês. Defina na aba Metas.")
    TopoMetas(m, Dentro)
    GRUPOS_METAS.forEach { (titulo, tipos) ->
        val linhas = m.porTipo(*tipos.toTypedArray())
        if (linhas.isNotEmpty()) Dobra("$titulo (${linhas.count { it.cumprida }} de ${linhas.size})") { linhas.forEach { CartaoDaMeta(it, Dentro) } }
    }
}

/** Parte que abre e fecha ao tocar. */
@Composable
fun Dobra(titulo: String, conteudo: @Composable ColumnScope.() -> Unit) {
    var aberta by rememberSaveable { mutableStateOf(false) }
    val giro by animateFloatAsState(if (aberta) 180f else 0f, Ritmo.lugar(), label = "setinha")
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp).clip(MaterialTheme.shapes.large).clickable { aberta = !aberta }.padding(horizontal = 4.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(titulo, Modifier.weight(1f), style = MaterialTheme.typography.titleSmallEmphasized, color = DestaqueTexto)
        Icone(R.drawable.ic_abrir, Modifier.rotate(giro), Suave)
    }
    AnimatedVisibility(aberta) { Column(content = conteudo) }
}

@Composable
fun DobraLancamentos(lista: List<Lanc>, cats: Map<Long, Categoria>) {
    if (lista.isEmpty()) return
    val n = lista.size
    Dobra("Ver $n ${if (n == 1) "lançamento" else "lançamentos"}") {
        Lista { lista.sortedByDescending { it.valor }.forEachIndexed { i, l -> LinhaLanc(l, cats[l.categoriaId]?.nome ?: "", i, n, Dentro) } }
    }
}

@Composable
fun GanhosDoMes(t: Totais, cats: Map<Long, Categoria>) = Secao("Ganhos do mês") {
    if (t.ganhos.isEmpty()) return@Secao Vazio("Nenhum ganho neste mês ainda.")
    val fatias = porCategoria(t.ganhos, cats)
    val beneficios = t.ganhos.filter { l -> cats[l.categoriaId]?.let { ehBeneficio(it.nome) } == true }.sumOf { it.valor }
    val fonte = App.mostra(ItemIndicador.FONTE_PRINCIPAL)
    val livre = App.mostra(ItemIndicador.RENDA_LIVRE)
    if (fonte || livre) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (fonte) Kpi("Fonte principal", fatias.first().nome, Modifier.weight(1f))
            if (livre) Kpi("Renda livre", Dinheiro.txt(t.recebido - beneficios), Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
    }
    Rosca(fatias, "")
    if (livre) Text("Renda livre: o recebido sem os Benefícios.", style = MaterialTheme.typography.bodyMedium, color = Suave, modifier = Modifier.padding(top = 6.dp))
}

@Composable
fun GanhosXGastos(mes: YearMonth, t: Totais, saldos: Saldos, cats: Map<Long, Categoria>, formas: Map<Long, Item>) = Secao(
    "Ganhos x gastos", "Para onde foi o dinheiro do mês: " + origemDoDinheiro(mes, t, saldos.anterior(mes), saldos.informado)
) {
    val saldo = saldos.saldo(mes)
    val anterior = saldos.anterior(mes)
    if (t.recebido <= 0) return@Secao Vazio("Aparece quando houver um ganho no mês.")
    val renda = t.recebido.toDouble()
    // Cada real entra numa parte só: guardado, fixo, supérfluo e o resto, nesta ordem.
    val g = t.gastos
    val fixos = g.filter { it.fixo }.sumOf { it.valor }
    val superfluos = g.filter { it.superfluo && !it.fixo }.sumOf { it.valor }
    val partes = listOf(
        Triple("Faltou antes", maxOf(0L, -anterior), CorGasto),
        Triple("Guardado", t.depositado, CorInvestimento),
        Triple("Fixos", fixos, CorFixo),
        Triple("Supérfluos", superfluos, CorSuperfluo),
        Triple("Outros gastos", t.gasto - fixos - superfluos, Color(0xFF78909C)),
        Triple("Saldo", maxOf(0L, saldo), CorGanho)
    ).filter { it.second > 0 }
    val total = partes.sumOf { it.second }
    Row(Modifier.fillMaxWidth().height(28.dp).abrindo(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        partes.forEach { (_, v, c) ->
            Box(Modifier.weight(v.toFloat()).widthIn(min = 6.dp).fillMaxHeight().clip(MaterialTheme.shapes.medium).background(noGrafico(c)))
        }
    }
    Spacer(Modifier.height(10.dp))
    partes.forEach { (nome, v, c) -> LinhaLegenda(nome, noGrafico(c), v, maxOf(total, t.recebido)) }
    if (saldo < 0) Text(
        "Faltou ${Dinheiro.txt(-saldo)}: saiu mais do que entrou.", style = MaterialTheme.typography.titleSmallEmphasized, color = CorRuim,
        modifier = Modifier.padding(top = 4.dp)
    )
    Spacer(Modifier.height(12.dp))
    val reembolsos = t.ganhos.filter { l -> cats[l.categoriaId]?.let { ehReembolso(it.nome) } == true }.sumOf { it.valor }
    val beneficios = t.ganhos.filter { l -> cats[l.categoriaId]?.let { ehBeneficio(it.nome) } == true }.sumOf { it.valor }
    val comida = g.filter { l -> cats[l.categoriaId]?.let { ehAlimentacao(it.nome) } == true }.sumOf { it.valor }
    val credito = g.filter { l -> formas[l.formaId]?.let { ehCredito(it.nome) } == true }.sumOf { it.valor }
    val comprometida = (t.gasto + t.depositado) / renda
    val numeros = listOfNotNull(
        Triple("Renda comprometida", pct(comprometida), if (comprometida > 1) CorRuim else null),
        Triple("Taxa de investimento", pct(t.depositado / renda), null),
        Triple("Fixos sobre a renda", pct(fixos / renda), null),
        Triple("Supérfluos sobre a renda", pct(g.filter { it.superfluo }.sumOf { it.valor } / renda), null),
        Triple("Peso da fatura", pct(credito / renda), null),
        Triple("Parcelas futuras", pct(parcelasFuturas(g) / renda), null),
        if (reembolsos > 0) Triple("Gasto menos reembolsos", Dinheiro.txt(t.gasto - reembolsos), null) else null,
        if (beneficios > 0 && comida > 0 && App.mostra(ItemIndicador.COMIDA_BENEFICIOS)) Triple("Comida paga pelos Benefícios", pct(minOf(1.0, beneficios.toDouble() / comida)), null) else null
    )
    GradeKpis(numeros)
}

/** Indicadores pequenos, dois por linha e da mesma altura. */
@Composable
fun GradeKpis(itens: List<Triple<String, String, Color?>>) = itens.chunked(2).forEach { par ->
    Row(Modifier.padding(bottom = 8.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        par.forEach { (rotulo, valor, c) -> Kpi(rotulo, valor, Modifier.weight(1f).fillMaxHeight(), c) }
        if (par.size == 1 && itens.size > 1) Spacer(Modifier.weight(1f))
    }
}

@Composable
fun InvestimentosDoMes(mes: YearMonth, t: Totais, r: ResumoCaixinhas) = Secao("Investimentos do mês") {
    if (t.investimentos.isEmpty()) return@Secao Vazio("Nenhum depósito ou resgate neste mês.")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Kpi("Depositado", Dinheiro.txt(t.depositado), Modifier.weight(1f), CorBoa)
        Kpi("Resgatado", Dinheiro.txt(t.resgatado), Modifier.weight(1f))
    }
    val doMes = r.lista.filter { it.depositado(mes) > 0 || it.resgatado(mes) > 0 }
    if (doMes.isNotEmpty()) {
        Spacer(Modifier.height(12.dp))
        Lista {
            doMes.forEachIndexed { i, s ->
                val liquido = s.depositado(mes) - s.resgatado(mes)
                ItemLista(
                    s.x.nome, i, doMes.size, sub = "Saldo no fim do mês: ${Dinheiro.txt(s.saldo(mes))}", fundo = Dentro,
                    esquerda = { Emblema(R.drawable.ic_caixinha, CorInvestimento) },
                    direita = {
                        // Vermelho só quando a Reserva diminui.
                        Text(
                            (if (liquido < 0) "−" else "+") + Dinheiro.txt(abs(liquido)), style = MaterialTheme.typography.titleMediumEmphasized,
                            color = if (liquido < 0 && s.x.reserva) CorRuim else MaterialTheme.colorScheme.onSurface
                        )
                    }
                )
            }
        }
    }
}

// ---------------- Ano ----------------

@Composable
fun CustoFixoNoAno(porMes: List<Totais>) = Secao("Custo fixo no ano", "Gastos do tipo Fixo em cada mês.") {
    val fixos = porMes.map { t -> t.gastos.filter { it.fixo }.sumOf { it.valor } }
    val meses = (0 until 12).filter { !porMes[it].vazio }
    if (meses.isEmpty() || fixos.sum() == 0L) return@Secao Vazio("Aparece quando houver gastos do tipo Fixo.")
    Linha(meses.map { it to fixos[it] }, CorFixo)
    RotulosMeses()
    val a = fixos[meses.first()]
    val b = fixos[meses.last()]
    if (meses.size > 1) {
        val dif = b - a
        Spacer(Modifier.height(12.dp))
        Kpi(
            "De ${MESES[meses.first()].lowercase()} a ${MESES[meses.last()].lowercase()}",
            when {
                dif == 0L -> "Ficou igual"
                else -> (if (dif > 0) "Subiu " else "Caiu ") + Dinheiro.txt(abs(dif)) + if (a > 0) " (${pct(abs(dif).toDouble() / a)})" else ""
            },
            Modifier.fillMaxWidth(), if (dif > 0) CorRuim else if (dif < 0) CorBoa else null
        )
    }
}

/** Linha com um ponto por mês, alinhada às iniciais dos 12 meses. */
@Composable
private fun Linha(pontos: List<Pair<Int, Long>>, base: Color, qual: Any = "") {
    val c = noGrafico(base)
    val fundo = Cartao
    Canvas(Modifier.fillMaxWidth().height(96.dp).abrindo(qual)) {
        val maximo = maxOf(pontos.maxOf { it.second }, 1L)
        val minimo = minOf(pontos.minOf { it.second }, 0L)
        val margem = 6.dp.toPx()
        val altura = size.height - 2 * margem
        val lugares = pontos.map { (m, v) ->
            Offset(size.width / 12f * (m + 0.5f), margem + altura * (1f - (v - minimo).toFloat() / (maximo - minimo)))
        }
        val caminho = Path().apply { lugares.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
        drawPath(caminho, c, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        lugares.forEach { drawCircle(fundo, 5.dp.toPx(), it); drawCircle(c, 4.dp.toPx(), it) }
    }
}

/** Uma linha por categoria e um quadrado por mês; quanto mais forte a cor, maior o gasto. */
@Composable
fun MapaDeCalor(ordem: List<Long>, porMes: Array<Map<Long, Long>>, nome: (Long) -> String, corDe: (Long) -> Color, sel: Long?, aoTocar: (Long) -> Unit) {
    val vazio = MaterialTheme.colorScheme.surfaceContainerHighest
    LinhaDeQuadros(null) { m ->
        Text(INICIAIS[m], Modifier.fillMaxWidth(), style = MaterialTheme.typography.labelMedium, color = Suave, textAlign = TextAlign.Center)
    }
    ordem.forEach { id ->
        val maximo = porMes.maxOf { it[id] ?: 0L }
        LinhaDeQuadros(nome(id), destacada = sel == id, aoTocar = { aoTocar(id) }) { m ->
            val v = porMes[m][id] ?: 0L
            Quadro(if (v <= 0) vazio else noGrafico(corDe(id)).copy(alpha = 0.15f + 0.85f * v / maximo))
        }
    }
    Text(
        "Quanto mais forte a cor, maior o gasto daquela categoria no mês.", style = MaterialTheme.typography.bodyMedium, color = Suave,
        modifier = Modifier.padding(top = 8.dp)
    )
}

@Composable
private fun LinhaDeQuadros(
    nome: String?, sub: String? = null, destacada: Boolean = false, aoTocar: (() -> Unit)? = null, quadro: @Composable (Int) -> Unit
) = Row(
    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).then(if (destacada) Modifier.background(Dentro) else Modifier)
        .then(if (aoTocar != null) Modifier.clickable(onClick = aoTocar) else Modifier).padding(vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically
) {
    Column(Modifier.width(112.dp).padding(horizontal = 4.dp)) {
        if (nome != null) Text(nome, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (sub != null) Text(sub, style = MaterialTheme.typography.labelSmall, color = Suave, maxLines = 1)
    }
    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(2.dp)) { for (m in 0 until 12) Box(Modifier.weight(1f)) { quadro(m) } }
}

@Composable
private fun Quadro(c: Color) = Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(4.dp)).background(c))

@Composable
fun PlacarDasMetas(meses: List<MetasDoMes>) = Secao("Placar das metas") {
    // Cada meta com a situação dela em cada mês; só entram meses com lançamentos.
    val metas = meses.flatMap { m -> m.linhas.map { it.meta.id to it } }.groupBy({ it.first }, { it.second })
    if (metas.isEmpty()) return@Secao Vazio("Nenhuma meta definida ainda.")
    LinhaDeQuadros(null) { m ->
        Text(INICIAIS[m], Modifier.fillMaxWidth(), style = MaterialTheme.typography.labelMedium, color = Suave, textAlign = TextAlign.Center)
    }
    val ordemTipos = GRUPOS_METAS.flatMap { it.second }
    metas.entries.sortedBy { ordemTipos.indexOf(it.value.first().meta.tipo) }.forEach { (id, linhas) ->
        val contam = linhas.filter { it.estado != Estado.SemDados }
        val sub = if (contam.isEmpty()) "sem dados" else pct(contam.count { it.cumprida }.toDouble() / contam.size) + " cumprida"
        LinhaDeQuadros(linhas.first().nome, sub) { m ->
            val l = meses[m].linhas.firstOrNull { it.meta.id == id }
            Quadro(if (l == null || l.estado == Estado.SemDados) MaterialTheme.colorScheme.surfaceContainerHighest else noGrafico(corEstado(l.estado)))
        }
    }
    Spacer(Modifier.height(10.dp))
    listOf(
        CorGanho to "Cumprida", CorAtencao to "Perto do teto (conta como cumprida)",
        CorGasto to "Estourou"
    ).forEach { (c, texto) ->
        Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Ponto(c)
            Text(texto, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodySmall, color = Suave)
        }
    }
}

@Composable
fun CaixinhasNoAno(r: ResumoCaixinhas, ano: Int) = Secao(
    "Caixinhas no ano", if (ano > r.ate.year) null else "Saldo no fim de cada mês, até ${MESES[(if (ano < r.ate.year) 12 else r.ate.monthValue) - 1].lowercase()}."
) {
    if (ano > r.ate.year) return@Secao Vazio("Aparece quando $ano começar.")
    // O ano que já acabou mostra os 12 meses e o saldo de dezembro; alvo e previsão são só do ano corrente.
    val corrente = ano == r.ate.year
    val ate = if (corrente) r.ate else YearMonth.of(ano, 12)
    val lista = r.lista.filter { it.x.ativa || it.usada }.filter { it.usada || it.alvo != null }
    if (lista.isEmpty()) return@Secao Vazio("Aparece quando houver depósitos numa caixinha.")
    lista.forEachIndexed { i, s ->
        if (i > 0) Spacer(Modifier.height(24.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Ponto(noGrafico(CorInvestimento), 12.dp)
            Text(s.x.nome, Modifier.weight(1f).padding(horizontal = 10.dp), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(Dinheiro.txt(s.saldo(ate)), style = MaterialTheme.typography.titleMediumEmphasized)
        }
        if (corrente && s.x.reserva && r.gastoMedio != null && r.gastoMedio > 0) Text(
            "Cobre ${String.format(LOCAL, "%.1f", maxOf(0L, s.atual).toDouble() / r.gastoMedio)} meses de gastos.",
            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp)
        )
        Spacer(Modifier.height(8.dp))
        Linha((1..ate.monthValue).map { m -> m - 1 to s.saldo(YearMonth.of(ano, m)) }, CorInvestimento, "linha ${s.x.id}")
        RotulosMeses()
        if (corrente && s.alvo != null) AlvoDaCaixinha(s)
        if (corrente) s.previsao()?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Suave) }
    }
}

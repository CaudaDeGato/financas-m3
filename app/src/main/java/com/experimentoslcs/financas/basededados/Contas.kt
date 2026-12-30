package com.experimentoslcs.financas.basededados

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.roundToLong

// Contas do mês, das metas e das caixinhas (só as regras). Nada de tela aqui.

/** Totais de um grupo de lançamentos (um mês ou o ano). */
class Totais(lancs: List<Lanc>) {
    val gastos = lancs.filter { it.tipo == "gasto" }
    val ganhos = lancs.filter { it.tipo == "ganho" }
    val investimentos = lancs.filter { it.tipo == "investimento" }

    val recebido = ganhos.sumOf { it.valor }
    val gasto = gastos.sumOf { it.valor }
    val depositado = investimentos.filter { it.movimento == "deposito" }.sumOf { it.valor }
    val resgatado = investimentos.filter { it.movimento == "resgate" }.sumOf { it.valor }

    /** Quanto o período somou ao saldo sem contar os saques das caixinhas: a base da projeção, que não os repete. */
    val semSaques = recebido - gasto - depositado
    /** Quanto o período somou ao saldo: guardar tira da conta, e sacar da caixinha devolve. */
    val resultado = semSaques + resgatado
    val vazio = lancs.isEmpty()
}

/**
 * O saldo da conta, que passa de um mês para o outro, mesmo negativo. O saldo que veio de antes e os
 * saques das caixinhas entram nele, mas não são ganhos. [inicio] é o saldo de onde janeiro começa: o de 01/01, se foi
 * [informado] (ou no primeiro ano do app), senão o de dezembro do ano anterior.
 */
class Saldos(val inicio: Long, ano: List<Lanc>, val informado: Boolean = true) {
    val meses = (1..12).map { m -> Totais(ano.filter { it.mes.monthValue == m }) }

    /** O saldo que veio do mês anterior (em janeiro, o [inicio]). */
    fun anterior(mes: YearMonth): Long = inicio + meses.take(mes.monthValue - 1).sumOf { it.resultado }
    /** O saldo no fim do mês. O do ano é o de dezembro, nunca a soma dos meses. */
    fun saldo(mes: YearMonth): Long = anterior(mes) + meses[mes.monthValue - 1].resultado

    /**
     * De onde veio a ajuda, quando os gastos passaram do recebido e mesmo assim o mês fecha; nulo se ele fecha sozinho ou
     * se nem a ajuda basta. Depósitos nas caixinhas não contam: guardar dinheiro não faz o mês ser ruim.
     */
    fun ajuda(mes: YearMonth): Ajuda? {
        val passou = meses[mes.monthValue - 1].let { it.gasto - it.recebido }
        return if (passou <= 0 || saldo(mes) < 0) null else Ajuda(passou, maxOf(0L, passou - anterior(mes)))
    }
}

/** Os gastos passaram do recebido em [passou]. Sem o saque da caixinha faltariam [falta]; 0 se o saldo anterior já cobre. */
data class Ajuda(val passou: Long, val falta: Long)

/**
 * Os dois lados do Fique de olho. No mês corrente os dois param no mesmo dia, para ser justo: o que tem data depois de
 * [hoje] fica de fora.
 */
class Comparacao(banco: Banco, mes: YearMonth, saldos: Saldos, hoje: LocalDate = hoje()) {
    private val antes = mes.minusMonths(1)
    val corrente = YearMonth.from(hoje) == mes
    val agora = Totais(banco.lancamentos(mes, if (corrente) hoje.plusDays(1) else null))
    val anterior = Totais(banco.lancamentos(antes, if (corrente) antes.atDay(minOf(hoje.dayOfMonth, antes.lengthOfMonth())).plusDays(1) else null))
    val saldo = saldos.anterior(mes) + agora.resultado
    // Em janeiro o mês anterior é dezembro, dos saldos do outro ano.
    val saldoAntes = (if (antes.year == mes.year) saldos else saldosDoAno(banco, antes.year)).anterior(antes) + anterior.resultado
}

/** O que mais some ao apagar um cadastro sem lançamentos; nulo se for só ele. */
fun avisoAoApagar(ligados: Pair<Int, Int>): String? {
    val (metas, emprestimos) = ligados
    val partes = listOfNotNull(
        if (metas == 0) null else if (metas == 1) "1 meta" else "$metas metas",
        if (emprestimos == 0) null else if (emprestimos == 1) "1 empréstimo de teto" else "$emprestimos empréstimos de teto"
    )
    return if (partes.isEmpty()) null else "Apagar também apaga ${partes.joinToString(" e ")}."
}

private fun mesAnterior(mes: YearMonth) = MESES[mes.minusMonths(1).monthValue - 1].lowercase()

/** Janeiro começa do saldo de 01/01 se ele foi [informado]; senão, como os outros meses, da sobra do mês anterior. */
private fun sobraAnterior(mes: YearMonth, informado: Boolean) =
    if (mes.monthValue == 1 && informado) "o saldo de 01/01" else "a sobra de ${mesAnterior(mes)}"

/** Título e explicação do alerta de [Saldos.ajuda]. */
fun textoDaAjuda(mes: YearMonth, a: Ajuda, informado: Boolean): Pair<String, String> {
    val fecha = if (mes < YearMonth.from(hoje())) "só fechou" else "só está fechando"
    val origem = if (a.falta > 0) "o saque da caixinha" else sobraAnterior(mes, informado)
    return "${MESES[mes.monthValue - 1]} $fecha com $origem" to "Os gastos passaram do recebido em ${Dinheiro.txt(a.passou)}. " +
        if (a.falta > 0) "Sem o saque, faltariam ${Dinheiro.txt(a.falta)}." else "Sem ${if (mes.monthValue == 1 && informado) "esse saldo" else "essa sobra"}, as contas não fechariam."
}

/** O aviso do que veio de antes, dentro do saldo de [mes]; nulo se não veio nada. Com o saldo de 01/01 [informado], janeiro sempre mostra ele. */
fun avisoDeAntes(mes: YearMonth, anterior: Long, informado: Boolean): String? = when {
    mes.monthValue == 1 && informado && anterior == 0L -> "Saldo em 01/01: ${Dinheiro.txt(0)}"
    mes.monthValue == 1 && informado -> if (anterior > 0) "Inclui ${Dinheiro.txt(anterior)} do saldo em 01/01" else "Desconta ${Dinheiro.txt(-anterior)} do saldo em 01/01"
    anterior > 0 -> "Inclui ${Dinheiro.txt(anterior)} da sobra de ${mesAnterior(mes)}"
    anterior < 0 -> "Desconta ${Dinheiro.txt(-anterior)} que faltaram em ${mesAnterior(mes)}"
    else -> null
}

/** O aviso dos saques dentro do saldo; nulo se não houve. */
fun avisoDoSaque(t: Totais): String? = if (t.resgatado > 0) "Inclui ${Dinheiro.txt(t.resgatado)} sacados da caixinha" else null

/** De onde veio o dinheiro do mês, para o indicador Ganhos x gastos. */
fun origemDoDinheiro(mes: YearMonth, t: Totais, anterior: Long, informado: Boolean): String {
    val partes = listOfNotNull("o recebido", sobraAnterior(mes, informado).takeIf { anterior > 0 }, "o saque da caixinha".takeIf { t.resgatado > 0 })
    val soma = if (partes.size == 1) partes[0] else partes.dropLast(1).joinToString(", ") + " e " + partes.last()
    return soma + if (anterior < 0) ", descontado o que faltou antes." else "."
}

/**
 * De onde o saldo de janeiro do [ano] começa: o de 01/01, se foi informado; senão o de dezembro do ano anterior, que passa
 * sozinho. A conta parte do último 01/01 informado e soma o que cada mês fez dali em diante.
 */
fun saldoInicial(banco: Banco, ano: Int): Long {
    val base = (ano downTo PRIMEIRO_ANO).firstOrNull { banco.saldoDaConta(it) != null } ?: PRIMEIRO_ANO
    val inicio = banco.saldoDaConta(base) ?: 0L
    return if (base >= ano) inicio else inicio + Totais(banco.lancamentosEntre(base, ano - 1)).resultado
}

/** O saldo de 01/01 foi digitado, em vez de vir de dezembro? O primeiro ano do app não tem dezembro antes dele. */
fun saldoInformado(banco: Banco, ano: Int) = ano <= PRIMEIRO_ANO || banco.saldoDaConta(ano) != null

fun saldosDoAno(banco: Banco, ano: Int) = Saldos(saldoInicial(banco, ano), banco.lancamentosDoAno(ano), saldoInformado(banco, ano))

/** Categorias especiais são reconhecidas pelo nome, como já acontece com a forma Crédito. */
fun ehCredito(nome: String) = semAcento(nome).contains("credito")
fun ehAlimentacao(nome: String) = semAcento(nome).contains("aliment")
fun ehBeneficio(nome: String) = semAcento(nome).contains("beneficio")
fun ehReembolso(nome: String) = semAcento(nome).contains("reembolso")

/** Parcelas que ainda vêm depois do mês, pela Parcela/De dos gastos. */
fun parceladas(gastos: List<Lanc>) = gastos.filter { (it.de ?: 0) > (it.parcela ?: Int.MAX_VALUE) }
fun parcelasFuturas(gastos: List<Lanc>) = parceladas(gastos).sumOf { (it.de!! - it.parcela!!) * it.valor }

// ---------- Metas ----------

/** Situação de uma meta no mês. */
enum class Estado { Boa, Perto, Ruim, SemDados }

/** Tipos que só podem ter uma meta cada, na ordem em que aparecem. */
val METAS_A_PARTE = listOf(
    "superfluos" to "Supérfluos", "assinaturas" to "Assinaturas", "fixos" to "Gastos fixos", "fatura" to "Fatura do cartão",
    "parcelas" to "Parcelas futuras", "bolso" to "Alimentação do bolso"
)

fun explicaMeta(tipo: String): String = when (tipo) {
    "categoria" -> "Entra na soma do teto do mês."
    "superfluos" -> "Soma dos gastos do tipo Supérfluo."
    "assinaturas" -> "Soma dos gastos do tipo Assinatura."
    "fixos" -> "Soma dos gastos do tipo Fixo."
    "fatura" -> "Soma dos gastos no crédito."
    "parcelas" -> "O que ainda falta pagar das compras parceladas."
    "bolso" -> "O que passar dos Benefícios recebidos no mês."
    "vezes" -> "Conta quantos lançamentos houve. Com duas subcategorias, as vezes somam juntas."
    else -> "Teto só desta subcategoria."
}

/** Uma meta com valor no mês. [alvo] nulo: é % da renda e ainda não há renda no mês. */
class LinhaMeta(
    val meta: Meta, val nome: String, val alvo: Long?, val usado: Long, val estado: Estado, val ajustada: Boolean,
    /** Quanto entrou ou saiu do teto por empréstimo. */
    val emprestado: Long = 0
) {
    val vezes = meta.tipo == "vezes"
    val fracao: Double get() = when {
        alvo == null -> 0.0
        alvo <= 0L -> if (usado > 0) 1.0 else 0.0
        else -> (usado.toDouble() / alvo).coerceAtLeast(0.0)
    }
    val cumprida get() = estado == Estado.Boa || estado == Estado.Perto

    fun valor(v: Long) = if (vezes) "$v ${if (v == 1L) "vez" else "vezes"}" else Dinheiro.txt(v)
    fun texto(): String {
        val a = alvo ?: return "Espera a renda do mês para calcular a %."
        return when {
            usado > a -> "Passou ${valor(usado - a)}"
            usado == a -> "Chegou no limite"
            else -> "Faltam ${valor(a - usado)}"
        }
    }
}

class LinhaEmprestimo(val e: Emprestimo, val de: String, val para: String, val valeu: Long, val aviso: String?)

class MetasDoMes(
    val mes: YearMonth, val linhas: List<LinhaMeta>, val emprestimos: List<LinhaEmprestimo>, val totais: Totais,
    /** Soma dos tetos de categoria; nulo se nenhuma tem teto. */
    val tetoDoMes: Long?
) {
    val gasto get() = totais.gasto
    val cumpridas = linhas.count { it.cumprida }
    fun porTipo(vararg tipos: String) = linhas.filter { it.meta.tipo in tipos }
    /** O teto do mês no formato das outras metas. */
    fun linhaDoMes(): LinhaMeta? = tetoDoMes?.let {
        LinhaMeta(Meta(tipo = "mes"), "Teto de ${MESES[mes.monthValue - 1].lowercase()}", it, gasto, if (totais.vazio) Estado.SemDados else estadoDoTeto(gasto, it), false)
    }
    fun daCategoria(id: Long, subs: Set<Long>) = linhas.filter {
        (it.meta.tipo == "categoria" && it.meta.categoriaId == id) || it.meta.sub1 in subs || it.meta.sub2 in subs
    }

    /** Quanto ainda dá para gastar por dia, só no mês corrente. */
    fun porDia(hoje: LocalDate): Long? {
        val teto = tetoDoMes ?: return null
        if (YearMonth.from(hoje) != mes) return null
        return maxOf(0L, teto - gasto) / (mes.lengthOfMonth() - hoje.dayOfMonth + 1)
    }
}

fun estadoDoTeto(usado: Long, teto: Long): Estado = when {
    usado > teto -> Estado.Ruim
    usado * 10 >= teto * 8 && usado > 0 -> Estado.Perto
    else -> Estado.Boa
}

/** Tudo o que as contas de metas precisam do banco, lido uma vez para vários meses do mesmo [ano]. */
class Cadastros(banco: Banco, ano: Int) {
    val metas = banco.metas(ano)
    val cats = (banco.categorias("gasto", true) + banco.categorias("ganho", true)).associateBy { it.id }
    val subs = banco.subcategorias(true).associateBy { it.id }
    val formas = banco.itens("formas", true).associateBy { it.id }
}

fun calcularMetas(
    c: Cadastros, mes: YearMonth, lancs: List<Lanc>, emprestimos: List<Emprestimo>
): MetasDoMes {
    val t = Totais(lancs)
    val gastos = t.gastos
    fun alvoDe(m: Meta): Long? {
        val v = m.meses[mes.monthValue] ?: m.padrao ?: return null
        return if (!m.pct) v else if (t.recebido <= 0) null else (t.recebido * (v / 10000.0)).roundToLong()
    }
    fun temValor(m: Meta) = (m.meses[mes.monthValue] ?: m.padrao) != null
    fun usadoDe(m: Meta): Long = when (m.tipo) {
        "categoria" -> gastos.filter { it.categoriaId == m.categoriaId }.sumOf { it.valor }
        "subcategoria" -> gastos.filter { it.subId == m.sub1 }.sumOf { it.valor }
        "vezes" -> gastos.count { it.subId != null && (it.subId == m.sub1 || it.subId == m.sub2) }.toLong()
        "superfluos" -> gastos.filter { it.superfluo }.sumOf { it.valor }
        "assinaturas" -> gastos.filter { it.assinatura }.sumOf { it.valor }
        "fixos" -> gastos.filter { it.fixo }.sumOf { it.valor }
        "fatura" -> gastos.filter { l -> c.formas[l.formaId]?.let { ehCredito(it.nome) } == true }.sumOf { it.valor }
        "parcelas" -> parcelasFuturas(gastos)
        "bolso" -> doBolso(gastos, t.ganhos, c.cats)
        else -> 0L
    }
    fun nomeDe(m: Meta): String = when (m.tipo) {
        "categoria" -> c.cats[m.categoriaId]?.nome ?: "Categoria"
        "subcategoria", "vezes" -> listOfNotNull(m.sub1, m.sub2).mapNotNull { c.subs[it]?.nome }.joinToString(" + ")
        else -> METAS_A_PARTE.firstOrNull { it.first == m.tipo }?.second ?: m.tipo
    }

    val valendo = c.metas.filter(::temValor)
    // Empréstimos, na ordem em que foram feitos: vale só o que cabe na sobra da origem.
    val tetos = valendo.filter { it.tipo == "categoria" }.mapNotNull { m -> alvoDe(m)?.let { m.categoriaId!! to it } }.toMap()
    val livre = tetos.mapValues { (id, teto) -> maxOf(0L, teto - gastos.filter { it.categoriaId == id }.sumOf { it.valor }) }.toMutableMap()
    val ajuste = HashMap<Long, Long>()
    val emp = emprestimos.map { e ->
        val de = c.cats[e.de]?.nome ?: "?"
        val para = c.cats[e.para]?.nome ?: "?"
        val valeu = if (e.de !in tetos || e.para !in tetos) 0L else minOf(e.valor, livre[e.de] ?: 0L)
        if (valeu > 0) {
            livre[e.de] = livre.getValue(e.de) - valeu
            ajuste[e.de] = (ajuste[e.de] ?: 0L) - valeu
            ajuste[e.para] = (ajuste[e.para] ?: 0L) + valeu
        }
        val aviso = when {
            e.de !in tetos -> "$de não tem teto neste mês, então nada foi emprestado."
            e.para !in tetos -> "$para não tem teto neste mês, então nada foi emprestado."
            valeu < e.valor -> "Valeu ${Dinheiro.txt(valeu)} de ${Dinheiro.txt(e.valor)}: é o que sobra em $de."
            else -> null
        }
        LinhaEmprestimo(e, de, para, valeu, aviso)
    }

    val linhas = valendo.map { m ->
        val extra = if (m.tipo == "categoria") ajuste[m.categoriaId] ?: 0L else 0L
        val alvo = alvoDe(m)?.plus(extra)
        val usado = usadoDe(m)
        val estado = if (alvo == null || t.vazio) Estado.SemDados else estadoDoTeto(usado, alvo)
        LinhaMeta(m, nomeDe(m), alvo, usado, estado, mes.monthValue in m.meses, extra)
    }
    return MetasDoMes(mes, linhas, emp, t, tetos.values.sum().takeIf { tetos.isNotEmpty() })
}

/** Quanto da Alimentação saiu do bolso, depois dos Benefícios recebidos no mês. */
fun doBolso(gastos: List<Lanc>, ganhos: List<Lanc>, cats: Map<Long, Categoria>): Long {
    val comida = gastos.filter { l -> cats[l.categoriaId]?.let { ehAlimentacao(it.nome) } == true }.sumOf { it.valor }
    val beneficios = ganhos.filter { l -> cats[l.categoriaId]?.let { ehBeneficio(it.nome) } == true }.sumOf { it.valor }
    return maxOf(0L, comida - beneficios)
}

fun metasDoMes(banco: Banco, mes: YearMonth): MetasDoMes =
    calcularMetas(Cadastros(banco, mes.year), mes, banco.lancamentos(mes), banco.emprestimos(mes))

// ---------- Caixinhas ----------

/** Saldo de uma caixinha, com alvo e previsão. [lancs] são os de todos os anos: o saldo não recomeça na virada. */
class SaldoCaixinha(val x: Caixinha, lancs: List<Lanc>, val alvo: Long?, private val ate: YearMonth) {
    private val movimentos = lancs.filter { it.caixinhaId == x.id }
    fun depositado(mes: YearMonth) = movimentos.filter { it.mes == mes && it.movimento == "deposito" }.sumOf { it.valor }
    fun resgatado(mes: YearMonth) = movimentos.filter { it.mes == mes && it.movimento == "resgate" }.sumOf { it.valor }

    /** Saldo no fim do mês. O saldo real, a partir da data dele, substitui a conta feita até ali. */
    fun saldo(mes: YearMonth): Long {
        val real = x.saldoReal?.takeIf { x.realEm != null && YearMonth.from(x.realEm) <= mes }
        val contam = movimentos.filter { it.mes <= mes && (real == null || it.data > x.realEm!!) }
        return (real ?: x.saldoInicial) + contam.sumOf { if (it.movimento == "resgate") -it.valor else it.valor }
    }

    val atual get() = saldo(ate)
    val atingiu get() = alvo != null && atual >= alvo
    val usada get() = movimentos.isNotEmpty() || atual != 0L

    /**
     * Quanto depositar por mês para chegar ao alvo no prazo, ou como a meta terminou. O valor parte do saldo no começo do
     * mês, para não mudar a cada depósito.
     */
    fun textoDoAlvo(): String? {
        val a = alvo ?: return null
        val falta = a - atual
        val prazo = x.prazo
        return when {
            falta <= 0 -> "Alvo atingido"
            prazo == null -> "Faltam ${Dinheiro.txt(falta)}"
            prazo < ate -> "Prazo encerrado, faltaram ${Dinheiro.txt(falta)}"
            else -> {
                val meses = ChronoUnit.MONTHS.between(ate.atDay(1), prazo.atDay(1)) + 1
                val noComeco = (falta + depositado(ate) - resgatado(ate)).takeIf { it > 0 } ?: falta
                "Deposite ${Dinheiro.txt((noComeco + meses - 1) / meses)} por mês até ${mesCurto(prazo)}"
            }
        }
    }

    /** No ritmo dos últimos 12 meses (ou desde janeiro de 2027, se faz menos tempo), quando chega ao alvo. */
    fun previsao(): String? {
        val a = alvo ?: return null
        if (atingiu) return null
        val quantos = minOf(12L, ChronoUnit.MONTHS.between(YearMonth.of(PRIMEIRO_ANO, 1), ate) + 1)
        val ritmo = movimentos.filter { it.mes <= ate && it.mes > ate.minusMonths(quantos) }
            .sumOf { if (it.movimento == "resgate") -it.valor else it.valor } / quantos
        if (ritmo <= 0) return "Sem previsão: ainda não há depósitos suficientes."
        val meses = (a - atual + ritmo - 1) / ritmo
        if (meses > 600) return "No ritmo atual, leva mais de 50 anos."
        val chega = ate.plusMonths(meses)
        val atraso = x.prazo != null && chega > x.prazo
        return "No ritmo atual, chega em ${mesCurto(chega)}" + if (atraso) ", depois do prazo." else "."
    }
}

class ResumoCaixinhas(val lista: List<SaldoCaixinha>, val ate: YearMonth, val gastoMedio: Long?, val baseDoAlvo: String?) {
    val ativas = lista.filter { it.x.ativa }
    val total = lista.sumOf { it.atual }
    val reserva = lista.firstOrNull { it.x.reserva }
}

/**
 * Situação das caixinhas até o último mês com lançamento (ou o mês atual, se for depois). O alvo da Reserva é
 * 6 ou 12 vezes a média de gastos dos últimos 12 meses encerrados, mesmo os do ano anterior; antes de
 * haver um, o teto do mês.
 */
fun resumoCaixinhas(banco: Banco, hoje: LocalDate = hoje()): ResumoCaixinhas {
    val lancs = banco.todosOsLancamentos()
    val corrente = YearMonth.from(hoje)
    val atual = maxOf(corrente, YearMonth.of(PRIMEIRO_ANO, 1))
    val ate = maxOf(atual, lancs.filter { it.tipo == "investimento" }.maxOfOrNull { it.mes } ?: atual)
    val porMes = lancs.filter { it.tipo == "gasto" && it.mes < corrente && it.mes >= corrente.minusMonths(12) }.groupBy { it.mes }
    val media = if (porMes.isEmpty()) null else porMes.values.sumOf { ls -> ls.sumOf { it.valor } } / porMes.size
    val base = media ?: metasDoMes(banco, atual).tetoDoMes
    val texto = when {
        media != null -> "média de ${porMes.size} ${if (porMes.size == 1) "mês encerrado" else "meses encerrados"}"
        base != null -> "teto de ${MESES[atual.monthValue - 1].lowercase()}"
        else -> null
    }
    return ResumoCaixinhas(
        banco.caixinhas(true).map { SaldoCaixinha(it, lancs, if (it.reserva) base?.times(it.mesesReserva) else it.alvo, ate) },
        ate, base, texto
    )
}

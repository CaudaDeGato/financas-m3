package com.experimentoslcs.financas.basededados

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.LocalDate
import java.time.YearMonth

// Os anos do app: começa em 2027, e o ano seguinte ao atual fica
// escondido até o mês de liberação; daí em diante aparece, com um aviso, e pode ser configurado e receber lançamentos.
// Nada de tela aqui.

const val PRIMEIRO_ANO = 2027

/** O dia de hoje; os testes trocam o relógio para conferir a virada do ano. */
var relogio: () -> LocalDate = LocalDate::now
fun hoje(): LocalDate = relogio()

/** O ano seguinte ao atual, que aparece a partir do mês de liberação. */
fun proximoAno(): Int = maxOf(hoje().year, PRIMEIRO_ANO) + 1

/** Os anos que aparecem no app e aceitam lançamentos. */
fun anosDoApp(): IntRange = PRIMEIRO_ANO..proximoAno().let { if (Anos.liberado(it)) it else it - 1 }

/** Os anos que um lançamento pode ter; editando um que já está num ano escondido, o dele continua valendo. */
fun anosParaLancar(editar: Lanc?): IntRange =
    PRIMEIRO_ANO..maxOf(anosDoApp().last, editar?.data?.year ?: PRIMEIRO_ANO, editar?.mes?.year ?: PRIMEIRO_ANO)

fun textoAnoEscondido(ano: Int) = when {
    ano < PRIMEIRO_ANO -> "A data precisa ser de $PRIMEIRO_ANO em diante."
    ano > proximoAno() -> "A data precisa ser de, no máximo, ${proximoAno()}."
    else -> "Lançamentos de $ano são liberados em ${nomeMesDe(Anos.liberacao(ano))}. Você pode mudar isso nos Ajustes."
}

/** Momento do aviso de um ano novo: já liberado, ou começado. */
enum class Momento { Liberado, Comecou }

/** O que o usuário escolheu sobre os anos, guardado no celular. */
object Anos {
    /** Mês de liberação de cada ano, quando não é o padrão. */
    private var liberacoes by mutableStateOf(emptyMap<Int, YearMonth>())
    /** Para cada ano, o momento em que o aviso foi fechado: quando o momento muda, ele abre de novo. */
    private var fechados by mutableStateOf(emptyMap<Int, String>())
    /** Anos com o aviso dispensado, e os que começaram sem metas de propósito. */
    private var dispensados by mutableStateOf(emptySet<Int>())
    private var zerados by mutableStateOf(emptySet<Int>())

    fun carregar(ctx: Context) {
        fun ler(chave: String) = App.prefs(ctx).getStringSet(chave, null).orEmpty()
        fun pares(chave: String) = ler(chave).mapNotNull { t -> t.split("=").takeIf { it.size == 2 }?.let { (it[0].toIntOrNull() ?: return@let null) to it[1] } }.toMap()
        liberacoes = pares("anosLiberacao").mapNotNull { (a, m) -> runCatching { a to YearMonth.parse(m) }.getOrNull() }.toMap()
        fechados = pares("anosFechados")
        dispensados = ler("anosDispensados").mapNotNull { it.toIntOrNull() }.toSet()
        zerados = ler("anosZerados").mapNotNull { it.toIntOrNull() }.toSet()
    }

    private fun gravar(ctx: Context) {
        App.prefs(ctx).edit()
            .putStringSet("anosLiberacao", liberacoes.map { "${it.key}=${it.value}" }.toSet())
            .putStringSet("anosFechados", fechados.map { "${it.key}=${it.value}" }.toSet())
            .putStringSet("anosDispensados", dispensados.map { "$it" }.toSet())
            .putStringSet("anosZerados", zerados.map { "$it" }.toSet())
            .apply()
    }

    /** Dezembro do ano anterior, ou outro mês dele escolhido nos Ajustes. */
    fun liberacao(ano: Int): YearMonth = liberacoes[ano] ?: YearMonth.of(ano - 1, 12)
    fun mudarLiberacao(ctx: Context, ano: Int, mes: YearMonth) {
        liberacoes = liberacoes + (ano to mes)
        gravar(ctx)
    }

    /** O ano já aparece, para configurar e lançar nele? */
    fun liberado(ano: Int): Boolean = ano < proximoAno() || YearMonth.from(hoje()) >= liberacao(ano)

    /** O momento do aviso; nulo se o ano não tem aviso: o primeiro do app, os escondidos, os que já passaram e os dispensados. */
    fun momento(ano: Int): Momento? = when {
        ano <= PRIMEIRO_ANO || ano < hoje().year -> null
        ano > hoje().year -> Momento.Liberado.takeIf { liberado(ano) }
        ano in dispensados -> null
        else -> Momento.Comecou
    }

    fun aberto(ano: Int): Boolean = momento(ano)?.let { fechados[ano] != it.name } ?: false
    fun abrir(ctx: Context, ano: Int, sim: Boolean) {
        fechados = if (sim) fechados - ano else fechados + (ano to (momento(ano)?.name ?: return))
        gravar(ctx)
    }

    fun dispensar(ctx: Context, ano: Int) {
        dispensados = dispensados + ano
        gravar(ctx)
    }

    /** "Começar do zero": o ano fica sem metas até o usuário criar as dele. */
    fun zerado(ano: Int) = ano in zerados
    fun zerar(ctx: Context, ano: Int) {
        zerados = zerados + ano
        gravar(ctx)
    }
}

// ---------------- Textos do aviso ----------------

fun tituloDoAviso(ano: Int, m: Momento) = if (m == Momento.Comecou) "$ano começou" else "$ano ainda não começou"

fun aberturaDoAviso(ano: Int, m: Momento): String = when (m) {
    Momento.Liberado -> "$ano já pode ser configurado."
    Momento.Comecou -> "Confira o que ainda falta configurar."
}

/** "dezembro de 2027". */
fun nomeMesDe(m: YearMonth) = "${MESES[m.monthValue - 1].lowercase()} de ${m.year}"

/** O que não precisa ser configurado, mas vale saber. */
fun bomTerEmMente(ano: Int) = listOf(
    "O saldo de dezembro de ${ano - 1} passa sozinho para janeiro.",
    "Mudar um lançamento de ${ano - 1} também muda o saldo de $ano, a não ser que você já tenha corrigido o saldo de 01/01/$ano.",
    "Mudar ou zerar metas em $ano não altera as de ${ano - 1}.",
    "As caixinhas continuam com o saldo que tinham. Não é preciso cadastrar de novo.",
    "O alvo da Reserva de emergência acompanha os gastos dos últimos 12 meses.",
    "Compras parceladas em ${ano - 1} continuam em $ano: lance cada parcela no mês dela, como hoje."
)

/** O saldo com que janeiro começa, e de onde ele vem. */
fun textoDoSaldoInicial(banco: Banco, ano: Int): String {
    val valor = Dinheiro.txt(saldoInicial(banco, ano))
    return when {
        banco.saldoDaConta(ano) != null -> valor
        ano <= PRIMEIRO_ANO -> "Não informado: janeiro começa em R$ 0,00"
        else -> "$valor, pela sobra de dezembro"
    }
}

fun explicaSaldoInicial(ano: Int, caixinhas: String) =
    "Quanto você tinha na conta nesse dia, sem contar $caixinhas. O saldo de janeiro começa daí. " +
        if (ano <= PRIMEIRO_ANO) "Vazio vale R$ 0,00." else "Vazio vale a sobra de dezembro de ${ano - 1}."

/** O que o aviso diz sobre as metas do ano, conforme o que já foi escolhido. */
fun textoDasMetas(banco: Banco, ano: Int): String {
    val quantas = banco.metas(ano).size
    return when {
        quantas > 0 -> "$ano já tem $quantas ${if (quantas == 1) "meta" else "metas"}. Para mudar, use a aba Metas."
        banco.metasParaCopiar(ano).isEmpty() -> "${ano - 1} não tem metas de todo mês para copiar. Crie as de $ano na aba Metas."
        Anos.zerado(ano) -> metasZeradas(ano)
        else -> "Escolha como começar. Até lá, $ano fica sem metas."
    }
}

fun metasZeradas(ano: Int) = "$ano está sem metas. Configure tudo na aba Metas quando quiser."

/** Dá para copiar as metas do ano anterior? Só enquanto o ano não tem nenhuma. */
fun podeCopiarMetas(banco: Banco, ano: Int) = ano > PRIMEIRO_ANO && banco.metas(ano).isEmpty() && banco.metasParaCopiar(ano).isNotEmpty()

/** O botão "Usar as mesmas de 2027". */
fun usarAsMesmasMetas(ctx: Context, banco: Banco, ano: Int) = try {
    banco.copiarMetas(ano)
    App.mudou()
    aviso(ctx, "Metas de ${ano - 1} copiadas. Se quiser, mude só algumas na aba Metas.")
} catch (e: Exception) {
    aviso(ctx, "Não copiou: ${e.message}")
}

/** O botão "Começar do zero". */
fun comecarMetasDoZero(ctx: Context, ano: Int) {
    Anos.zerar(ctx, ano)
    aviso(ctx, metasZeradas(ano))
}

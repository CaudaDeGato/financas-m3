package com.experimentoslcs.financas.basededados

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.Normalizer
import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

// Constantes, formatos e contas que não são tela.

/** Cor de destaque escolhida nos Ajustes: topo, botões, títulos e tudo sem cor própria. */
class CorDestaque(val nome: String, base: Long, escuro: Long, textoNoClaro: Long, textoNoEscuro: Long) {
    val base = Color(base)
    val escuro = Color(escuro)
    /** A cor usada em textos: um tom mais escuro nos fundos claros e um mais claro nos escuros, para dar leitura. */
    val textoNoClaro = Color(textoNoClaro)
    val textoNoEscuro = Color(textoNoEscuro)
    /** Texto por cima da base: branco, ou escuro se o branco tiver contraste menor que 3:1 (só no Amarelo). */
    val sobre = if (this.base.luminance() > 0.3f) Color(0xFF1C1B1F) else Color.White
}

// As 10 cores de destaque, na ordem em que aparecem nos Ajustes.
val DESTAQUES = listOf(
    CorDestaque("Azul", 0xFF1A73E9, 0xFF004493, 0xFF006ADF, 0xFF80ABFF),
    CorDestaque("Ciano", 0xFF0097B2, 0xFF004E5D, 0xFF00778D, 0xFF45B9D5),
    CorDestaque("Turquesa", 0xFF00887A, 0xFF005047, 0xFF007B6F, 0xFF53BCAC),
    CorDestaque("Verde", 0xFF2D9E44, 0xFF00531A, 0xFF00802D, 0xFF53C162),
    CorDestaque("Lima", 0xFF799A01, 0xFF3B4D00, 0xFF5C7600, 0xFF95B82B),
    CorDestaque("Amarelo", 0xFFD6A000, 0xFF5C4300, 0xFF8C6700, 0xFFD9A206),
    CorDestaque("Laranja", 0xFFEF6C1A, 0xFF7A3000, 0xFFB94D00, 0xFFFF8D50),
    CorDestaque("Vermelho", 0xFFDC3546, 0xFF920020, 0xFFD02B3E, 0xFFFF888A),
    CorDestaque("Rosa", 0xFFD63384, 0xFF8D0051, 0xFFCA287B, 0xFFFF83B5),
    CorDestaque("Violeta", 0xFF7C4DFF, 0xFF4F00D0, 0xFF7848FB, 0xFFB39CFF)
)
val DESTAQUE_PADRAO = DESTAQUES.first { it.nome == "Verde" }

/**
 * Cores que saíram em 25/12/2026 e a que entra no lugar. Os atalhos do ícone delas continuam no manifesto: quem atualiza
 * com um deles ligado ficaria sem ícone na tela inicial. O app desliga o antigo ao ser aberto e fechado uma vez.
 */
val DESTAQUES_ANTIGOS = mapOf("Roxo" to "Violeta", "Marrom" to "Verde", "Grafite" to "Verde")

/** A cor guardada no celular; a que não existe mais vira a que entrou no lugar dela. */
fun destaqueSalvo(nome: String?): CorDestaque =
    DESTAQUES.firstOrNull { it.nome == (DESTAQUES_ANTIGOS[nome] ?: nome) } ?: DESTAQUE_PADRAO

val MESES = listOf(
    "Janeiro", "Fevereiro", "Março", "Abril", "Maio", "Junho",
    "Julho", "Agosto", "Setembro", "Outubro", "Novembro", "Dezembro"
)

fun nomeMes(m: YearMonth) = "${MESES[m.monthValue - 1]} ${m.year}"

/** Mês que abre por padrão: o de hoje (até o fim de 2026, janeiro de 2027). */
fun mesPadrao(): YearMonth = maxOf(YearMonth.from(hoje()), YearMonth.of(PRIMEIRO_ANO, 1))

// Cores que podem ser escolhidas nos cadastros.
val PALETA = listOf(
    "#FF6B1A", "#1E88E5", "#8E44EC", "#E91E63", "#F5B400", "#00BFA5", "#1A2A80", "#A0522D",
    "#8DC21F", "#78909C", "#00897B", "#B58500", "#3F51B5", "#7B1E57", "#0B4F3C", "#1E8A69",
    "#6CC2A1", "#45A685", "#156B54", "#D32F2F", "#C55408", "#0369A1", "#5C6B62", "#C2185B"
)

val LOCAL = Locale("pt", "BR")
val FmtData: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")
val FmtDiaMes: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM")

fun cor(hex: String?): Color = try {
    Color(android.graphics.Color.parseColor(hex ?: "#78909C"))
} catch (e: Exception) {
    Color(0xFF78909C)
}

/** Na ordem em que aparecem nos seletores. */
val TIPOS = listOf("gasto", "ganho", "investimento")

fun nomeTipo(tipo: String): String = when (tipo) {
    "gasto" -> "Gasto"
    "ganho" -> "Ganho"
    else -> "Investimento"
}

fun nomeMovimento(m: String): String = if (m == "resgate") "Resgate" else "Depósito"

object Dinheiro {
    private val fmt: NumberFormat = NumberFormat.getCurrencyInstance(LOCAL)

    fun txt(centavos: Long): String = fmt.format(centavos / 100.0).replace('\u00A0', ' ')

    fun editavel(centavos: Long): String = String.format(LOCAL, "%.2f", centavos / 100.0)

    /** Pontos que só podem ser de milhar: "1.500" é mil e quinhentos, e não um e cinquenta. */
    private val MILHAR = Regex("-?[1-9]\\d{0,2}(\\.\\d{3})+")

    /** Lê "12,50", "12.50", "1.500", "1.234,56" ou "R$ 12" e devolve centavos. */
    fun ler(texto: String): Long? {
        var s = texto.replace("R$", "").replace(" ", "").trim()
        if (s.isEmpty()) return null
        s = if (s.contains(',')) s.replace(".", "").replace(',', '.') else if (MILHAR.matches(s)) s.replace(".", "") else s
        return try {
            BigDecimal(s).setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact()
        } catch (e: Exception) {
            null
        }
    }
}

/** Itens dos Indicadores que podem ser ocultados nos Ajustes. [chave] é o nome guardado no celular. */
enum class ItemIndicador(val chave: String, val nome: String, val onde: String) {
    SALDO_INICIAL("saldo-inicial", "Saldo em 01/01", "No saldo de janeiro e no resumo do ano"),
    MEDIA_POR_DIA("media-por-dia", "Média por dia", "Em Gastos por categoria"),
    MAIOR_GASTO("maior-gasto", "Maior gasto", "Em Gastos por categoria"),
    FONTE_PRINCIPAL("fonte-principal", "Fonte principal", "Em Ganhos do mês"),
    RENDA_LIVRE("renda-livre", "Renda livre", "Em Ganhos do mês"),
    COMIDA_BENEFICIOS("comida-beneficios", "Comida paga pelos Benefícios", "Em Ganhos x gastos")
}

/** Nome curto de mês e ano: "ago/2027". */
fun mesCurto(m: YearMonth) = MESES[m.monthValue - 1].take(3).lowercase() + "/" + m.year

/** O mês em que um lançamento conta, com o ano só quando não é o da data: "janeiro de 2028". */
fun mesDaConta(l: Lanc) = if (l.mes.year == l.data.year) MESES[l.mes.monthValue - 1].lowercase() else nomeMesDe(l.mes)

/** Sem acentos e em minúsculas, para reconhecer cadastros pelo nome. */
fun semAcento(t: String): String = Normalizer.normalize(t, Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").lowercase()

fun pct(d: Double): String = String.format(LOCAL, "%.0f%%", d * 100)

/** Data sugerida para um lançamento novo: hoje (até o fim de 2026, 01/01/2027). */
fun dataSugerida(): LocalDate = maxOf(hoje(), LocalDate.of(PRIMEIRO_ANO, 1, 1))

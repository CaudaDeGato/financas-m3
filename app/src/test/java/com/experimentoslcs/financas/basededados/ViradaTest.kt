package com.experimentoslcs.financas.basededados

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

/** A virada do ano: saldo, metas, caixinhas, aviso e liberação do ano novo. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ViradaTest {
    private lateinit var arquivo: File
    private lateinit var b: Banco
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val dez = YearMonth.of(2027, 12)
    private val jan = YearMonth.of(2028, 1)

    @Before
    fun abrir() {
        arquivo = File.createTempFile("virada", ".db").also { it.delete() }
        b = Banco(arquivo)
        Anos.carregar(ctx)
    }

    @After
    fun fechar() {
        b.fechar()
        arquivo.delete()
        relogio = LocalDate::now
    }

    private fun em(ano: Int, mes: Int, dia: Int) { relogio = { LocalDate.of(ano, mes, dia) } }
    private fun ganho(valor: Long, mes: YearMonth) =
        b.salvar(Lanc(tipo = "ganho", data = mes.atDay(5), descricao = "g", valor = valor, categoriaId = b.categorias("ganho").first().id))
    private fun gasto(valor: Long, mes: YearMonth) = b.subcategorias().first().let { s ->
        b.salvar(
            Lanc(tipo = "gasto", data = mes.atDay(10), descricao = "x", valor = valor, categoriaId = s.categoriaId, subId = s.id, formaId = b.itens("formas").first().id)
        )
    }
    private fun inicio(ano: Int) = saldosDoAno(b, ano).anterior(YearMonth.of(ano, 1))

    @Test
    fun saldoDeDezembroPassaParaJaneiro() {
        b.salvarSaldoDaConta(2027, 10000)
        ganho(500000, YearMonth.of(2027, 3))
        gasto(200000, dez)
        assertEquals(310000L, saldosDoAno(b, 2027).saldo(dez))
        assertEquals(310000L, inicio(2028))
        // Sem o ano do meio informado, passa por ele inteiro.
        gasto(10000, jan)
        assertEquals(300000L, inicio(2029))
        assertEquals("Inclui R$ 3.100,00 da sobra de dezembro", avisoDeAntes(jan, 310000, saldosDoAno(b, 2028).informado))
        // Mudar 2027 muda 2028.
        gasto(100000, dez)
        assertEquals(210000L, inicio(2028))
    }

    @Test
    fun saldoCorrigidoSeparaOsAnos() {
        ganho(500000, dez)
        b.salvarSaldoDaConta(2028, 450000)
        assertEquals(450000L, inicio(2028))
        assertEquals(500000L, saldosDoAno(b, 2027).saldo(dez))
        assertEquals("Inclui R$ 4.500,00 do saldo em 01/01", avisoDeAntes(jan, 450000, saldosDoAno(b, 2028).informado))
        gasto(100000, dez)
        assertEquals(450000L, inicio(2028))
        assertEquals(450000L, inicio(2029))
        // Vazio volta ao automático.
        b.salvarSaldoDaConta(2028, null)
        assertEquals(400000L, inicio(2028))
    }

    @Test
    fun metasDeCadaAnoSaoSeparadas() {
        val (c1, c2, c3) = b.categorias("gasto")
        b.salvarMeta(Meta(tipo = "categoria", categoriaId = c1.id, padrao = 90000, meses = mapOf(12 to 150000L)))
        b.salvarMeta(Meta(tipo = "categoria", categoriaId = c2.id, padrao = 30000))
        b.salvarMeta(Meta(tipo = "categoria", categoriaId = c3.id, meses = mapOf(5 to 70000L)))
        b.salvarEmprestimo(Emprestimo(0, dez, c1.id, c2.id, 1000))
        val antes = b.metas(2027)
        assertTrue(b.metas(2028).isEmpty())
        assertNull(metasDoMes(b, jan).tetoDoMes)
        // Só o valor de todo mês passa: nem o ajuste de dezembro, nem a meta só de maio, nem o empréstimo.
        assertEquals(2, b.copiarMetas(2028))
        assertEquals(listOf(90000L, 30000L), b.metas(2028).map { it.padrao })
        assertTrue(b.metas(2028).all { it.meses.isEmpty() && it.ano == 2028 })
        assertTrue(b.emprestimos(jan).isEmpty())
        // De novo não duplica; mudar e apagar em 2028 não mexe em 2027.
        assertEquals(0, b.copiarMetas(2028))
        val (m1, m2) = b.metas(2028)
        b.salvarMeta(m1.copy(padrao = 1))
        b.apagarMeta(m2.id)
        assertEquals(antes, b.metas(2027))
        assertEquals(150000L + 30000L, metasDoMes(b, dez).tetoDoMes)
        assertEquals(1L, metasDoMes(b, jan).tetoDoMes)
    }

    @Test
    fun zerarNaoMexeNasMetasEDeixaCopiarDepois() {
        em(2027, 12, 1)
        b.salvarMeta(Meta(tipo = "fixos", padrao = 30000))
        assertEquals("Escolha como começar. Até lá, 2028 fica sem metas.", textoDasMetas(b, 2028))
        comecarMetasDoZero(ctx, 2028)
        assertEquals(metasZeradas(2028), textoDasMetas(b, 2028))
        assertEquals(1, b.metas(2027).size)
        assertTrue(podeCopiarMetas(b, 2028))
        b.salvarMeta(Meta(tipo = "superfluos", padrao = 5, ano = 2028))
        assertFalse(podeCopiarMetas(b, 2028))
    }

    @Test
    fun caixinhaContinuaComOSaldo() {
        val id = b.salvarCaixinha(Caixinha(nome = "Viagem", saldoInicial = 5000, alvo = 1000000))
        fun mover(valor: Long, mes: YearMonth) =
            b.salvar(Lanc(tipo = "investimento", data = mes.atDay(6), descricao = "i", valor = valor, movimento = "deposito", caixinhaId = id))
        mover(120000, YearMonth.of(2027, 2))
        mover(120000, dez)
        fun situacao(dia: LocalDate) = resumoCaixinhas(b, dia).lista.first { it.x.id == id }
        assertEquals(245000L, situacao(LocalDate.of(2027, 12, 31)).atual)
        assertEquals(245000L, situacao(LocalDate.of(2028, 1, 1)).atual)
        assertEquals(245000L, situacao(LocalDate.of(2028, 1, 1)).saldo(dez))
        // O ritmo é o dos últimos 12 meses: 200 por mês, e em março só entra o depósito de dezembro: 100 por mês.
        assertEquals("No ritmo atual, chega em fev/2031.", situacao(LocalDate.of(2027, 12, 31)).previsao())
        assertEquals("No ritmo atual, chega em jul/2034.", situacao(LocalDate.of(2028, 3, 1)).previsao())
    }

    @Test
    fun alvoDaReservaSegueOsUltimos12Meses() {
        (1..12).forEach { gasto(it * 1000L, YearMonth.of(2027, it)) }
        fun media(dia: LocalDate) = resumoCaixinhas(b, dia).gastoMedio
        assertEquals(6500L, media(LocalDate.of(2028, 1, 1)))
        gasto(13000, jan)
        // Janeiro de 2027 sai da conta e o de 2028 entra.
        assertEquals(7500L, media(LocalDate.of(2028, 2, 10)))
    }

    @Test
    fun janeiroSeComparaComDezembro() {
        ganho(100000, dez)
        gasto(30000, dez)
        gasto(5000, jan)
        val c = Comparacao(b, jan, saldosDoAno(b, 2028), LocalDate.of(2028, 3, 1))
        assertEquals(65000L, c.saldo)
        assertEquals(70000L, c.saldoAntes)
        assertEquals(30000L, c.anterior.gasto)
    }

    @Test
    fun avisoELiberacaoMudamNaDataCerta() {
        em(2026, 12, 24)
        assertEquals(2027..2027, anosDoApp())
        assertEquals(YearMonth.of(2027, 1), mesPadrao())
        assertNull(Anos.momento(2027))
        assertNull(Anos.momento(2028))
        assertEquals(2027..2027, anosParaLancar(null))
        em(2027, 11, 30)
        assertNull(Anos.momento(2028))
        assertEquals(2027..2027, anosDoApp())
        em(2027, 12, 1)
        assertEquals(Momento.Liberado, Anos.momento(2028))
        assertEquals(2027..2028, anosDoApp())
        assertEquals(2027..2028, anosParaLancar(null))
        assertEquals("2028 ainda não começou", tituloDoAviso(2028, Momento.Liberado))
        em(2027, 12, 31)
        assertEquals(Momento.Liberado, Anos.momento(2028))
        // 2028 começa: o aviso muda, e 2029 fica escondido até dezembro.
        em(2028, 1, 1)
        assertEquals(Momento.Comecou, Anos.momento(2028))
        assertEquals("2028 começou", tituloDoAviso(2028, Momento.Comecou))
        assertEquals(2027..2028, anosDoApp())
        assertNull(Anos.momento(2029))
        assertEquals(YearMonth.of(2028, 12), Anos.liberacao(2029))
        assertEquals(2027..2028, anosParaLancar(null))
        assertEquals(jan, mesPadrao())
        em(2028, 12, 1)
        assertEquals(2027..2029, anosDoApp())
    }

    @Test
    fun liberarAntesFecharEDispensar() {
        em(2027, 8, 10)
        Anos.mudarLiberacao(ctx, 2028, YearMonth.of(2027, 9))
        assertFalse(Anos.liberado(2028))
        em(2027, 9, 1)
        // O que foi escolhido fica guardado no celular, e o aviso reabre quando muda de momento.
        Anos.carregar(ctx)
        assertTrue(Anos.liberado(2028))
        assertTrue(Anos.aberto(2028))
        Anos.abrir(ctx, 2028, false)
        assertFalse(Anos.aberto(2028))
        em(2028, 2, 1)
        assertTrue(Anos.aberto(2028))
        Anos.dispensar(ctx, 2028)
        Anos.carregar(ctx)
        assertNull(Anos.momento(2028))
        assertNull(Anos.momento(2029))
    }

    @Test
    fun lancamentoDoAnoEscondidoContinuaEditavel() {
        em(2027, 5, 1)
        val l = Lanc(tipo = "ganho", data = dez.atDay(30), mes = jan, descricao = "g", valor = 1)
        assertEquals(2027..2028, anosParaLancar(l))
        assertEquals("janeiro de 2028", mesDaConta(l))
        assertEquals("Lançamentos de 2028 são liberados em dezembro de 2027. Você pode mudar isso nos Ajustes.", textoAnoEscondido(2028))
    }
}

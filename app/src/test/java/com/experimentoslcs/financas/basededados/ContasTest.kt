package com.experimentoslcs.financas.basededados

import org.junit.After
import org.junit.Assert.assertEquals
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

/** Confere as contas do saldo, das metas e das caixinhas num banco vazio, e a conversão de um banco do Finanças. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ContasTest {
    private lateinit var arquivo: File
    private lateinit var b: Banco
    private val jan = YearMonth.of(PRIMEIRO_ANO, 1)
    private val fev = YearMonth.of(PRIMEIRO_ANO, 2)

    @Before
    fun abrir() {
        arquivo = File.createTempFile("contas", ".db").also { it.delete() }
        b = Banco(arquivo)
    }

    @After
    fun fechar() {
        b.fechar()
        arquivo.delete()
    }

    private fun cat(nome: String, tipo: String = "gasto") = b.categorias(tipo).first { it.nome == nome }.id
    private fun sub(nome: String) = b.subcategorias().first { it.nome == nome }
    private fun forma(nome: String) = b.itens("formas").first { it.nome == nome }.id
    private fun ganho(valor: Long, categoria: String = "Salário", mes: YearMonth = jan) =
        b.salvar(Lanc(tipo = "ganho", data = mes.atDay(5), descricao = "g", valor = valor, categoriaId = cat(categoria, "ganho")))
    private fun gasto(valor: Long, subcategoria: String, forma: String = "Pix", dia: LocalDate = jan.atDay(10), mes: YearMonth = YearMonth.from(dia)) =
        b.salvar(
            Lanc(
                tipo = "gasto", data = dia, mes = mes, descricao = "x", valor = valor, categoriaId = sub(subcategoria).categoriaId,
                subId = sub(subcategoria).id, formaId = forma(forma)
            )
        )
    private fun mover(movimento: String, valor: Long, caixinha: Long, dia: LocalDate = jan.atDay(6)) =
        b.salvar(Lanc(tipo = "investimento", data = dia, descricao = "i", valor = valor, movimento = movimento, caixinhaId = caixinha))
    private val reserva get() = b.caixinhas().first { it.reserva }

    @Test
    fun saqueSomaNoSaldoSemSerGanho() {
        ganho(500000)
        gasto(300000, "Supermercado")
        mover("deposito", 50000, reserva.id)
        mover("resgate", 20000, reserva.id)
        gasto(20000, "Farmácia")
        val t = Totais(b.lancamentos(jan))
        assertEquals(500000L, t.recebido)
        assertEquals(320000L, t.gasto)
        assertEquals(150000L, t.resultado)
        assertEquals(130000L, t.semSaques)
    }

    @Test
    fun saldoPassaDeMesENaoContaDuasVezes() {
        val mar = YearMonth.of(PRIMEIRO_ANO, 3)
        // Guarda em janeiro, saca em fevereiro e gasta em março: o ganho conta uma vez só.
        ganho(100000)
        mover("deposito", 30000, reserva.id)
        mover("resgate", 30000, reserva.id, fev.atDay(3))
        gasto(40000, "Supermercado", dia = mar.atDay(3))
        var s = saldosDoAno(b, PRIMEIRO_ANO)
        assertEquals(listOf(70000L, 100000L, 60000L), listOf(jan, fev, mar).map(s::saldo))
        // O saldo do ano é o do último mês, não a soma dos meses.
        assertEquals(60000L, s.saldo(YearMonth.of(PRIMEIRO_ANO, 12)))
        assertEquals(100000L, Totais(b.lancamentosDoAno(PRIMEIRO_ANO)).recebido)
        // O saldo de 01/01 e uma correção em janeiro reajustam os meses seguintes; o negativo também passa.
        b.salvarSaldoDaConta(PRIMEIRO_ANO, 10000)
        gasto(120000, "Supermercado")
        s = saldosDoAno(b, PRIMEIRO_ANO)
        assertEquals(10000L, s.anterior(jan))
        assertEquals(-40000L, s.anterior(fev))
        assertEquals(listOf(-40000L, -10000L, -50000L), listOf(jan, fev, mar).map(s::saldo))
        assertEquals(0L, s.meses[1].recebido)
    }

    @Test
    fun alertaDizSeFoiOSaldoAnteriorOuOSaque() {
        ganho(100000)
        gasto(60000, "Supermercado")
        ganho(50000, mes = fev)
        gasto(40000, "Supermercado", dia = fev.atDay(3))
        // Guardar o saldo de janeiro não é gastar além do recebido.
        mover("deposito", 30000, reserva.id, fev.atDay(4))
        assertNull(saldosDoAno(b, PRIMEIRO_ANO).ajuda(fev))
        gasto(15000, "Farmácia", dia = fev.atDay(5))
        assertEquals(Ajuda(5000, 0), saldosDoAno(b, PRIMEIRO_ANO).ajuda(fev))
        // Passou do recebido em 55.000 e só havia 40.000 de janeiro: sem ajuda, fica negativo.
        gasto(50000, "Farmácia", dia = fev.atDay(6))
        assertNull(saldosDoAno(b, PRIMEIRO_ANO).ajuda(fev))
        mover("resgate", 60000, reserva.id, fev.atDay(7))
        val a = saldosDoAno(b, PRIMEIRO_ANO).ajuda(fev)!!
        assertEquals(Ajuda(55000, 15000), a)
        assertTrue(textoDaAjuda(fev, a, true).first.endsWith("com o saque da caixinha"))
        assertTrue(textoDaAjuda(fev, a, true).second.endsWith("Sem o saque, faltariam R$ 150,00."))
        assertNull(saldosDoAno(b, PRIMEIRO_ANO).ajuda(jan))
    }

    @Test
    fun avisosDentroDoSaldo() {
        assertEquals("Saldo em 01/01: R$ 0,00", avisoDeAntes(jan, 0, true))
        assertEquals("Inclui R$ 15,00 do saldo em 01/01", avisoDeAntes(jan, 1500, true))
        assertEquals("Inclui R$ 15,00 da sobra de janeiro", avisoDeAntes(fev, 1500, true))
        assertEquals("Desconta R$ 15,00 que faltaram em janeiro", avisoDeAntes(fev, -1500, true))
        assertNull(avisoDeAntes(fev, 0, true))
        assertNull(avisoDoSaque(Totais(emptyList())))
        mover("resgate", 50000, reserva.id)
        val t = Totais(b.lancamentos(jan))
        assertEquals("Inclui R$ 500,00 sacados da caixinha", avisoDoSaque(t))
        assertEquals("o recebido, a sobra de janeiro e o saque da caixinha.", origemDoDinheiro(fev, t, 100, true))
        assertEquals("o recebido e o saque da caixinha, descontado o que faltou antes.", origemDoDinheiro(fev, t, -100, true))
    }

    @Test
    fun metasMinimasSaemAoAbrirOBanco() {
        b.salvarMeta(Meta(tipo = "guardado", padrao = 100000, meses = mapOf(2 to 50000L)))
        b.salvarMeta(Meta(tipo = "aporte", padrao = 30000))
        b.salvarMeta(Meta(tipo = "fixos", padrao = 30000))
        b.fechar()
        b = Banco(arquivo)
        assertEquals(listOf("fixos"), b.metas(PRIMEIRO_ANO).map { it.tipo })
        b.db.rawQuery("SELECT COUNT(*) FROM metas_mes", null).use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
    }

    @Test
    fun formaEspecialSaiEOsGastosDelaFicam() {
        assertNull(b.saldoDaConta(PRIMEIRO_ANO))
        // Banco da versão 4, com a forma especial nunca usada: ela some.
        fun voltar(versao: Int, forma: String) {
            b.db.execSQL("INSERT INTO formas(nome,cor,caixinha) VALUES('$forma','#7B1E57',1)")
            b.db.execSQL("ALTER TABLE metas DROP COLUMN ano")
            b.db.version = versao
        }
        fun reabrir() {
            b.fechar()
            b = Banco(arquivo)
        }
        val formas = b.itens("formas", true).size
        voltar(4, "Cofrinho")
        b.db.execSQL("DROP TABLE conta")
        reabrir()
        assertEquals(formas, b.itens("formas", true).size)
        assertNull(b.saldoDaConta(PRIMEIRO_ANO))
        b.salvarSaldoDaConta(PRIMEIRO_ANO, -1234)
        b.salvarSaldoDaConta(PRIMEIRO_ANO, 5678)
        assertTrue(b.temDados())
        // Já usada: fica oculta, e o gasto conta como os outros.
        voltar(5, "Saldo de resgate da caixinha")
        gasto(9000, "Supermercado", "Saldo de resgate da caixinha")
        reabrir()
        assertEquals(formas, b.itens("formas").size)
        val antiga = b.itens("formas", true).single { !it.ativa }
        assertEquals(Banco.FORMA_ANTIGA, antiga.nome)
        assertEquals(antiga.id, b.lancamentos(jan).single().formaId)
        assertEquals(-9000L, Totais(b.lancamentos(jan)).resultado)
        assertEquals(5678L, b.saldoDaConta(PRIMEIRO_ANO))
        b.salvarSaldoDaConta(PRIMEIRO_ANO, null)
        assertNull(b.saldoDaConta(PRIMEIRO_ANO))
        b.db.rawQuery("PRAGMA foreign_key_check", null).use { assertEquals(0, it.count) }
    }

    @Test
    fun contaNoMesEscolhido() {
        gasto(1000, "Supermercado", dia = LocalDate.of(PRIMEIRO_ANO, 1, 30), mes = fev)
        assertTrue(b.lancamentos(jan).isEmpty())
        assertEquals(LocalDate.of(PRIMEIRO_ANO, 1, 30), b.lancamentos(fev).single().data)
    }

    @Test
    fun tetosComPorcentagemEAjuste() {
        ganho(400000)
        gasto(50000, "Supermercado")
        b.salvarMeta(Meta(tipo = "categoria", categoriaId = cat("Alimentação"), pct = true, padrao = 1250, meses = mapOf(2 to 2000L)))
        val m = metasDoMes(b, jan).linhas.single()
        assertEquals(50000L, m.alvo)
        assertEquals(50000L, m.usado)
        assertEquals(Estado.Perto, m.estado)
        assertTrue(m.cumprida)
        // Fevereiro não tem renda: a % espera.
        assertNull(metasDoMes(b, fev).linhas.single().alvo)
    }

    @Test
    fun emprestimoValeSoOQueCabe() {
        listOf("Alimentação" to 50000L, "Transporte" to 30000L).forEach { (n, v) -> b.salvarMeta(Meta(tipo = "categoria", categoriaId = cat(n), padrao = v)) }
        gasto(30000, "Supermercado")
        b.salvarEmprestimo(Emprestimo(0, jan, cat("Alimentação"), cat("Transporte"), 25000))
        val m = metasDoMes(b, jan)
        assertEquals(20000L, m.emprestimos.single().valeu)
        assertEquals(listOf(30000L, 50000L), m.linhas.map { it.alvo })
        assertEquals(80000L, m.tetoDoMes)
    }

    @Test
    fun vezesSomaDuasSubcategoriasEBolsoDescontaBeneficios() {
        ganho(20000, "Benefícios")
        gasto(15000, "Restaurante")
        gasto(12000, "Delivery")
        b.salvarMeta(Meta(tipo = "vezes", sub1 = sub("Restaurante").id, sub2 = sub("Delivery").id, padrao = 1))
        b.salvarMeta(Meta(tipo = "bolso", padrao = 10000))
        val (vezes, bolso) = metasDoMes(b, jan).linhas
        assertEquals(2L, vezes.usado)
        assertEquals(Estado.Ruim, vezes.estado)
        assertEquals(7000L, bolso.usado)
    }

    @Test
    fun saldoRealSubstituiAContaAteADataDele() {
        val id = b.salvarCaixinha(Caixinha(nome = "Turbo", saldoInicial = 10000, saldoReal = 26000, realEm = LocalDate.of(PRIMEIRO_ANO, 2, 10)))
        mover("deposito", 15000, id, LocalDate.of(PRIMEIRO_ANO, 1, 6))
        mover("deposito", 5000, id, LocalDate.of(PRIMEIRO_ANO, 2, 20))
        val s = SaldoCaixinha(b.caixinhas().first { it.id == id }, b.lancamentosDoAno(PRIMEIRO_ANO), null, fev)
        assertEquals(25000L, s.saldo(jan))
        assertEquals(31000L, s.saldo(fev))
    }

    @Test
    fun depositoPorMesNaoMudaComOsDepositosDoMes() {
        val prazo = YearMonth.of(PRIMEIRO_ANO, 6)
        val id = b.salvarCaixinha(Caixinha(nome = "Viagem", alvo = 600000, prazo = prazo))
        fun texto() = resumoCaixinhas(b).ativas.first { it.x.id == id }.textoDoAlvo()
        mover("deposito", 60000, id)
        mover("deposito", 90000, id, fev.atDay(5))
        // Fevereiro começou faltando 5.400 para 5 meses.
        assertEquals("Deposite R$ 1.080,00 por mês até ${mesCurto(prazo)}", texto())
        mover("deposito", 18000, id, fev.atDay(8))
        assertEquals("Deposite R$ 1.080,00 por mês até ${mesCurto(prazo)}", texto())
        mover("deposito", 432000, id, fev.atDay(9))
        assertEquals("Alvo atingido", texto())
    }

    @Test
    fun alvoDaReservaUsaMediaDosMesesEncerrados() {
        gasto(100000, "Supermercado")
        gasto(200000, "Supermercado", dia = fev.atDay(3))
        gasto(900000, "Supermercado", dia = LocalDate.of(PRIMEIRO_ANO, 3, 3))
        val r = resumoCaixinhas(b, LocalDate.of(PRIMEIRO_ANO, 3, 15))
        assertEquals(150000L * 6, r.reserva!!.alvo)
    }

    @Test
    fun converteBancoDoFinancas() {
        b.fechar()
        ContasTest::class.java.getResourceAsStream("/teste.db")!!.use { e -> arquivo.outputStream().use { e.copyTo(it) } }
        b = Banco(arquivo)
        assertEquals(361, b.contarLancamentos())
        assertEquals(361, b.lancamentosDoAno(PRIMEIRO_ANO).size)
        assertTrue(b.lancamentosDoAno(PRIMEIRO_ANO).all { it.mes == YearMonth.from(it.data) })
        assertEquals(5, b.itens("formas", true).size)
        assertEquals("Reserva de emergência", b.caixinhas().single().nome)
        b.db.rawQuery("PRAGMA foreign_key_check", null).use { assertEquals(0, it.count) }
    }

    @Test
    fun valorComPontoDeMilhar() {
        mapOf(
            "1.500" to 150000L, "12.500" to 1250000L, "1.234.567" to 123456700L, "R$ 1.500" to 150000L, "-1.500" to -150000L,
            "1500" to 150000L, "1.500,00" to 150000L, "12.50" to 1250L, "12,5" to 1250L, "0.500" to 50L, "1.5" to 150L
        ).forEach { (texto, centavos) -> assertEquals(texto, centavos, Dinheiro.ler(texto)) }
        assertNull(Dinheiro.ler("abc"))
    }

    @Test
    fun comparacaoDoMesCorrenteParaNoMesmoDia() {
        gasto(1000, "Supermercado", dia = jan.atDay(10))
        gasto(2000, "Supermercado", dia = jan.atDay(11))
        gasto(300, "Supermercado", dia = fev.atDay(10))
        gasto(400, "Supermercado", dia = fev.atDay(11))
        val c = Comparacao(b, fev, saldosDoAno(b, PRIMEIRO_ANO), fev.atDay(10))
        assertTrue(c.corrente)
        assertEquals(listOf(300L, 1000L), listOf(c.agora.gasto, c.anterior.gasto))
        assertEquals(listOf(-3300L, -1000L), listOf(c.saldo, c.saldoAntes))
        // Um mês já encerrado compara inteiro.
        val fim = Comparacao(b, fev, saldosDoAno(b, PRIMEIRO_ANO), LocalDate.of(PRIMEIRO_ANO, 3, 5))
        assertEquals(listOf(700L, 3000L), listOf(fim.agora.gasto, fim.anterior.gasto))
        assertEquals(listOf(-3700L, -3000L), listOf(fim.saldo, fim.saldoAntes))
    }

    @Test
    fun avisaQueApagarLevaAsMetas() {
        val viagem = cat("Viagem")
        assertNull(avisoAoApagar(b.ligadosA("categorias", viagem)))
        b.salvarMeta(Meta(tipo = "categoria", categoriaId = viagem, padrao = 100))
        b.salvarMeta(Meta(tipo = "subcategoria", sub1 = sub("Passagens").id, padrao = 100))
        b.salvarEmprestimo(Emprestimo(0, jan, viagem, cat("Transporte"), 100))
        assertEquals("Apagar também apaga 1 meta.", avisoAoApagar(b.ligadosA("subcategorias", sub("Passagens").id)))
        val ligados = b.ligadosA("categorias", viagem)
        assertEquals("Apagar também apaga 2 metas e 1 empréstimo de teto.", avisoAoApagar(ligados))
        // O aviso diz exatamente o que some.
        val antes = b.metas(PRIMEIRO_ANO).size
        b.apagarCadastro("categorias", viagem)
        assertEquals(ligados.first, antes - b.metas(PRIMEIRO_ANO).size)
        assertTrue(b.emprestimos(jan).isEmpty())
    }

    @Test
    fun formaAntigaDoOutroAppMudaDeNome() {
        b.db.execSQL("INSERT INTO formas(nome,cor,ativa) VALUES('Cofrinho','#7B1E57',0)")
        b.fechar()
        b = Banco(arquivo)
        assertEquals(Banco.FORMA_ANTIGA, b.itens("formas", true).single { !it.ativa }.nome)
    }
}

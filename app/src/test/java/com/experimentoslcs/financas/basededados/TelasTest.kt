package com.experimentoslcs.financas.basededados

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.documentfile.provider.DocumentFile
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

/** Percorre as telas com um banco de exemplo, confere os fluxos principais e guarda uma imagem de cada tela. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "pt-rBR-w411dp-h914dp-420dpi")
class TelasTest {
    // Nos testes o WorkManager (lembrete de backup) não se inicia sozinho; precisa estar pronto antes da tela.
    @get:Rule(order = 0)
    val lembretes = object : ExternalResource() {
        override fun before() {
            // O dia fica parado, para as telas não mudarem com a data do teste.
            relogio = { LocalDate.of(2026, 12, 24) }
            if (!WorkManager.isInitialized()) WorkManager.initialize(ApplicationProvider.getApplicationContext<Context>(), Configuration.Builder().build())
        }

        override fun after() {
            relogio = LocalDate::now
        }
    }

    @get:Rule(order = 1)
    val tela = createAndroidComposeRule<MainActivity>()

    private fun foto(nome: String) {
        tela.waitForIdle()
        captureScreenRoboImage("build/telas/$nome.png")
    }

    private fun abrir(aba: String, escuro: Boolean = false, destaque: String = "Verde", amoled: Boolean = false, exemplo: Boolean = false) {
        val atv = tela.activity
        val arquivo = File(atv.filesDir, Banco.NOME_ARQUIVO)
        TelasTest::class.java.getResourceAsStream("/teste.db")!!.use { e -> arquivo.outputStream().use { e.copyTo(it) } }
        App.prefs(atv).edit().putBoolean("pediuNotificacao", true).apply()
        tela.runOnUiThread {
            App.banco = Banco(arquivo).also { if (exemplo) metasECaixinhas(it) }
            App.escuro = escuro || amoled
            App.amoled = amoled
            App.destaque = DESTAQUES.first { it.nome == destaque }
            atv.setContent {
                Tema {
                    MostrarAvisos()
                    TelaPrincipal(aba)
                }
            }
        }
        tela.waitForIdle()
    }

    /** Metas, empréstimo, depósitos, um resgate e um gasto pago com ele, para as telas novas. */
    private fun metasECaixinhas(b: Banco) {
        val cats = b.categorias("gasto").associate { it.nome to it.id }
        val subs = b.subcategorias().associate { it.nome to it.id }
        listOf("Alimentação" to 90000L, "Transporte" to 30000L, "Casa e contas" to 230000L, "Entretenimento" to 10000L).forEach { (n, v) ->
            b.salvarMeta(Meta(tipo = "categoria", categoriaId = cats[n], padrao = v, meses = if (n == "Transporte") mapOf(2 to 50000L) else emptyMap()))
        }
        b.salvarMeta(Meta(tipo = "superfluos", pct = true, padrao = 1000))
        b.salvarMeta(Meta(tipo = "fixos", padrao = 200000))
        b.salvarMeta(Meta(tipo = "vezes", sub1 = subs["Restaurante"], sub2 = subs["Delivery"], padrao = 4))
        b.salvarEmprestimo(Emprestimo(0, YearMonth.of(PRIMEIRO_ANO, 2), cats.getValue("Transporte"), cats.getValue("Entretenimento"), 999900))
        val reserva = b.caixinhas().first { it.reserva }
        b.salvarCaixinha(reserva.copy(saldoInicial = 350000))
        val viagem = b.salvarCaixinha(Caixinha(nome = "Viagem", alvo = 600000, prazo = YearMonth.of(PRIMEIRO_ANO, 11)))
        (1..4).forEach { m ->
            val dia = LocalDate.of(PRIMEIRO_ANO, m, 6)
            b.salvar(Lanc(tipo = "investimento", data = dia, descricao = "Depósito mensal", valor = 40000, movimento = "deposito", caixinhaId = reserva.id))
            b.salvar(Lanc(tipo = "investimento", data = dia, descricao = "Passagens", valor = 30000L + m * 5000, movimento = "deposito", caixinhaId = viagem))
        }
        b.salvar(Lanc(tipo = "investimento", data = LocalDate.of(PRIMEIRO_ANO, 2, 20), descricao = "Hotel", valor = 20000, movimento = "resgate", caixinhaId = viagem))
        b.salvar(
            Lanc(
                tipo = "gasto", data = LocalDate.of(PRIMEIRO_ANO, 2, 21), descricao = "Hotel da viagem", valor = 20000, categoriaId = cats["Viagem"],
                subId = subs["Hospedagem"], formaId = b.itens("formas").first { it.nome == "Débito" }.id
            )
        )
    }

    private fun tocar(texto: String) = tela.onAllNodesWithText(texto).onLast().performClick()
    private fun rolarAte(texto: String) = tela.onAllNodesWithText(texto).onFirst().performScrollTo()

    /** O formulário precisa caber inteiro na tela. */
    private fun semRolar() {
        tela.waitForIdle()
        val rolagem = tela.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).fetchSemanticsNode()
        assertEquals("sobra para rolar", 0f, rolagem.config[SemanticsProperties.VerticalScrollAxisRange].maxValue(), 0f)
    }

    @Test
    fun pasta() = foto("00-pasta")

    @Test
    fun lancarGasto() {
        abrir("form")
        foto("01-lancar-vazio")
        semRolar()
        val antes = App.banco!!.contarLancamentos()
        tela.onNodeWithContentDescription("Valor").performTextInput("1234,56")
        tela.onNodeWithText("Nome").performTextInput("Compra de teste")
        tocar("Subcategoria")
        foto("02-subcategoria")
        tocar("Supermercado")
        tela.waitForIdle()
        rolarAte("Crédito").performClick()
        rolarAte("Fixo").performClick()
        foto("03-lancar-preenchido")
        tocar("Salvar gasto")
        tela.waitForIdle()
        assertEquals(antes + 1, App.banco!!.contarLancamentos())
        val novo = App.banco!!.lancamentos(YearMonth.from(dataSugerida())).first { it.descricao == "Compra de teste" }
        assertEquals(123456L, novo.valor)
        assertTrue(novo.fixo)
    }

    @Test
    fun lancarGanho() {
        abrir("form", destaque = "Violeta")
        tocar("Ganho")
        rolarAte("Salário").performClick()
        foto("04-ganho-roxo")
        semRolar()
    }

    /** Tela pequena (360 dp de largura), já descontadas as barras do Android, e com o aviso de backup. */
    @Test
    @Config(qualifiers = "w360dp-h700dp-480dpi")
    fun lancarTelaPequena() {
        val semanas = System.currentTimeMillis() - 20L * 24 * 60 * 60 * 1000
        App.prefs(tela.activity).edit().putLong("primeiroUso", semanas).putLong("ultimoBackup", semanas).commit()
        abrir("form")
        foto("26-pequena-gasto")
        semRolar()
        tela.onNodeWithText("Backup").performClick()
        tela.onNodeWithText("Último backup há 20 dias.").assertExists()
        tocar("Depois")
        tocar("Subcategoria")
        rolarAte("Outros (entretenimento)").performClick()
        tocar("Assinatura")
        tocar("Supérfluo")
        foto("27-pequena-preenchida")
        semRolar()
        tocar("Ganho")
        foto("28-pequena-ganho")
        semRolar()
        tocar("Investimento")
        foto("29-pequena-investimento")
        semRolar()
    }

    @Test
    fun lancarInvestimento() {
        abrir("form", exemplo = true)
        tocar("Investimento")
        tela.onNodeWithContentDescription("Valor").performTextInput("150")
        tela.onNodeWithText("Nome").performTextInput("Depósito de teste")
        tocar("Escolher")
        foto("30-caixinha")
        tocar("Viagem")
        tocar(nomeMes(YearMonth.from(dataSugerida())))
        tocar("Março")
        foto("31-investimento")
        semRolar()
        tocar("Salvar investimento")
        tela.waitForIdle()
        val novo = App.banco!!.lancamentos(YearMonth.of(PRIMEIRO_ANO, 3)).first { it.descricao == "Depósito de teste" }
        assertEquals("deposito", novo.movimento)
        assertEquals(dataSugerida(), novo.data)
    }

    @Test
    fun avisosAoSalvar() {
        abrir("form", exemplo = true)
        repeat(2) { vez ->
            tela.onNodeWithContentDescription("Valor").performTextInput("45,90")
            tela.onNodeWithText("Nome").performTextInput("Pizza de teste")
            tocar("Subcategoria")
            rolarAte("Delivery").performClick()
            rolarAte("Pix").performClick()
            tocar("Salvar gasto")
            tela.waitForIdle()
            if (vez == 1) {
                foto("33-repetido")
                tocar("Salvar")
                tela.waitForIdle()
            }
            tela.onNodeWithText("Gasto salvo").assertExists()
            if (vez == 0) foto("32-tetos-ao-salvar")
            tocar("Novo lançamento")
            tela.waitForIdle()
            // Nos testes não há pasta, e esse aviso cobriria o botão de salvar.
            tela.runOnUiThread { Avisos.host.currentSnackbarData?.dismiss() }
            tela.waitForIdle()
        }
        assertEquals(2, App.banco!!.lancamentos(YearMonth.from(dataSugerida())).count { it.descricao == "Pizza de teste" })
    }

    /** Os avisos aparecem acima do teclado, e não atrás dele. */
    @Test
    fun avisoAcimaDoTeclado() {
        abrir("form")
        val raiz = tela.activity.window.decorView
        val teclado = raiz.height * 2 / 5
        tela.runOnUiThread {
            val margens = WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, teclado))
                .setVisible(WindowInsetsCompat.Type.ime(), true).build()
            ViewCompat.dispatchApplyWindowInsets(raiz, margens)
            aviso(tela.activity, "Ganho salvo")
        }
        foto("58-aviso-com-teclado")
        val embaixo = tela.onNodeWithText("Ganho salvo").fetchSemanticsNode().boundsInRoot.bottom
        assertTrue("aviso termina em $embaixo, teclado começa em ${raiz.height - teclado}", embaixo <= raiz.height - teclado)
    }

    /** Tocar em qualquer outro lugar tira a seleção do campo, e com isso o teclado fecha. */
    @Test
    fun tocarForaFechaOTeclado() {
        abrir("form")
        val nome = tela.onNodeWithText("Nome")
        // Trocar de campo não fecha; uma opção, um botão que abre folha, a barra de abas e um espaço vazio fecham.
        val foras = listOf<Pair<String, () -> Unit>>(
            "opção" to { tela.onNodeWithText("Pix").performClick() },
            "título" to { tela.onNodeWithText("Novo lançamento").performClick() },
            "aba" to { tocar("Lançamentos") },
            "subcategoria" to { tocar("Subcategoria") }
        )
        foras.forEach { (onde, tocarFora) ->
            nome.performClick().assertIsFocused()
            tela.onNodeWithContentDescription("Valor").performClick().assertIsFocused()
            tocarFora()
            tela.waitForIdle()
            assertEquals(onde, 0, tela.onAllNodes(isFocused() and hasSetTextAction()).fetchSemanticsNodes().size)
        }
        tela.onNodeWithText("Supermercado").assertExists()
    }

    @Test
    fun metas() {
        abrir("metas", exemplo = true)
        tela.onNodeWithContentDescription("Próximo mês").performClick()
        foto("34-metas")
        rolarAte("Transporte para Entretenimento")
        foto("35-metas-fim")
        tocar("Nova meta")
        foto("36-nova-meta")
        rolarAte("Saúde").performClick()
        tela.onNodeWithText("Todo mês (R$)").performTextInput("250")
        foto("37-editar-meta")
        tocar("Salvar meta")
        tela.waitForIdle()
        val saude = App.banco!!.categorias("gasto").first { it.nome == "Saúde" }.id
        assertEquals(25000L, App.banco!!.metas(PRIMEIRO_ANO).first { it.categoriaId == saude }.padrao)
        rolarAte("Emprestar teto")
        tocar("Emprestar teto")
        foto("38-emprestar")
    }

    @Test
    fun metasVazias() {
        abrir("metas")
        foto("39-metas-vazias")
    }

    @Test
    fun caixinhas() {
        abrir("metas", exemplo = true)
        tocar("Caixinhas")
        foto("40-caixinhas")
        tocar("Reserva de emergência")
        foto("41-editar-reserva")
        rolarAte("Salvar caixinha").performClick()
        tela.waitForIdle()
        rolarAte("Nova caixinha").performClick()
        tela.onNodeWithText("Nome").performTextInput("Carro")
        tocar("Prazo (opcional)")
        foto("42-prazo")
        tocar("Dezembro")
        rolarAte("Salvar caixinha").performClick()
        tela.waitForIdle()
        assertEquals(YearMonth.of(PRIMEIRO_ANO, 12), App.banco!!.caixinhas().first { it.nome == "Carro" }.prazo)
    }

    @Test
    fun indicadoresNovosDoMes() {
        abrir("ind", exemplo = true)
        tela.onNodeWithContentDescription("Próximo mês").performClick()
        foto("43-ind-metas")
        listOf(
            "Fique de olho" to "44-ind-olho", "Gastos fixos x variáveis" to "45-ind-assinaturas", "Ganhos x gastos" to "46-ind-ganhos",
            "Investimentos do mês" to "47-ind-ganhos-gastos"
        ).forEach { (texto, nome) -> rolarAte(texto); foto(nome) }
        rolarAte("Saldo no fim do mês: R$ 3.900,00".replace("3.900", "4.300"))
        foto("48-ind-investimentos")
    }

    /** Cada interruptor dos Ajustes tira só o seu item dos Indicadores, e a escolha fica guardada. */
    @Test
    fun ocultarNosIndicadores() {
        abrir("ind", exemplo = true)
        val b = App.banco!!
        b.salvarSaldoDaConta(PRIMEIRO_ANO, 150000)
        tela.runOnUiThread { App.versao++ }
        val saldo = saldosDoAno(b, PRIMEIRO_ANO).saldo(YearMonth.of(PRIMEIRO_ANO, 1))
        val textos = mapOf(
            ItemIndicador.SALDO_INICIAL to "Inclui R$ 1.500,00 do saldo em 01/01", ItemIndicador.MEDIA_POR_DIA to "Média por dia",
            ItemIndicador.MAIOR_GASTO to "Maior gasto", ItemIndicador.FONTE_PRINCIPAL to "Fonte principal", ItemIndicador.RENDA_LIVRE to "Renda livre",
            ItemIndicador.COMIDA_BENEFICIOS to "Comida paga pelos Benefícios"
        )
        textos.values.forEach { tela.onNodeWithText(it).assertExists() }
        textos.forEach { (item, texto) ->
            tocar("Ajustes")
            rolarAte(item.nome)
            tocar(item.nome)
            tela.waitForIdle()
            assertEquals(setOf(item), App.ocultos)
            if (item == ItemIndicador.MEDIA_POR_DIA) {
                rolarAte("Comida paga pelos Benefícios")
                foto("80-ajustes-indicadores")
            }
            tocar("Indicadores")
            tela.waitForIdle()
            textos.forEach { (outro, t) -> tela.onAllNodesWithText(t).assertCountEquals(if (outro == item) 0 else 1) }
            if (item == ItemIndicador.MEDIA_POR_DIA) {
                rolarAte("Formas de pagamento")
                foto("81-ind-sem-media")
            }
            tocar("Ajustes")
            rolarAte(item.nome)
            tocar(item.nome)
            tela.waitForIdle()
            assertTrue(App.ocultos.isEmpty())
            tocar("Indicadores")
        }
        tela.runOnUiThread {
            ItemIndicador.entries.forEach { App.mostrar(tela.activity, it, false) }
            App.carregarOcultos(tela.activity)
        }
        tela.waitForIdle()
        assertEquals(ItemIndicador.entries.toSet(), App.ocultos)
        textos.values.forEach { tela.onNodeWithText(it).assertDoesNotExist() }
        tela.onNodeWithText("Renda livre: o recebido sem os Benefícios.").assertDoesNotExist()
        assertEquals(saldo, saldosDoAno(b, PRIMEIRO_ANO).saldo(YearMonth.of(PRIMEIRO_ANO, 1)))
        foto("82-ind-tudo-oculto")
        rolarAte("Ganhos x gastos")
        foto("83-ind-ganhos-oculto")
        // O saldo em 01/01 some também do resumo do ano, e volta ao ligar.
        rolarAte("Ano $PRIMEIRO_ANO").performClick()
        tela.onNodeWithText("Saldo do ano").assertExists()
        tela.onNodeWithText("Inclui R$ 1.500,00 do saldo em 01/01").assertDoesNotExist()
        foto("84-ano-sem-saldo-inicial")
        tela.runOnUiThread { App.mostrar(tela.activity, ItemIndicador.SALDO_INICIAL, true) }
        tela.onNodeWithText("Inclui R$ 1.500,00 do saldo em 01/01").assertExists()
    }

    /** O saldo num número só, com os avisos dentro dele, e o alerta. */
    @Test
    fun saldoUnico() {
        abrir("ind", exemplo = true)
        val b = App.banco!!
        gastarAlem(b, 3, 20000)
        tela.runOnUiThread { App.mudou() }
        foto("60-saldo-janeiro")
        tocar("Saldo em 01/01: R$ 0,00")
        tela.onNodeWithText("Saldo da conta (R$)").performTextInput("1500")
        foto("61-saldo-da-conta")
        tocar("Salvar saldo")
        tela.waitForIdle()
        assertEquals(150000L, b.saldoDaConta(PRIMEIRO_ANO))
        tela.onNodeWithText("Inclui R$ 1.500,00 do saldo em 01/01").assertExists()
        tela.onNodeWithContentDescription("Próximo mês").performClick()
        tela.onNodeWithText("Inclui R$ 200,00 sacados da caixinha").assertExists()
        foto("62-saldo-com-saque")
        rolarAte("O saldo inclui R$ 200,00 sacados da caixinha.")
        foto("63-olho-com-saque")
        rolarAte("Mês")
        tela.onNodeWithContentDescription("Próximo mês").performScrollTo().performClick()
        tela.onNodeWithText("Março só está fechando com a sobra de fevereiro").assertExists()
        foto("64-saldo-alerta")
        rolarAte("Renda comprometida")
        foto("65-ganhos-x-gastos")
        rolarAte("Ano 2027").performClick()
        foto("66-ano-saldo")
        rolarAte("Só fecha com a sobra do mês anterior ou um saque.")
        foto("67-ano-tabela")
    }

    /** Faz os gastos do mês passarem do recebido em [quanto]. */
    private fun gastarAlem(b: Banco, m: Int, quanto: Long) {
        val s = b.subcategorias().first { it.nome == "Consultas" }
        val valor = Totais(b.lancamentos(YearMonth.of(PRIMEIRO_ANO, m))).let { it.recebido - it.gasto } + quanto
        b.salvar(
            Lanc(
                tipo = "gasto", data = LocalDate.of(PRIMEIRO_ANO, m, 9), descricao = "Cirurgia", valor = valor, categoriaId = s.categoriaId, subId = s.id,
                formaId = b.itens("formas").first { it.nome == "Pix" }.id
            )
        )
    }

    @Test
    @Config(qualifiers = "w360dp-h700dp-480dpi")
    fun saldoEscuroTelaPequena() {
        abrir("ind", escuro = true, exemplo = true)
        val b = App.banco!!
        val viagem = b.caixinhas().first { it.nome == "Viagem" }.id
        // Janeiro só fecha com um saque; fevereiro fica negativo.
        gastarAlem(b, 1, 30000)
        b.salvar(Lanc(tipo = "investimento", data = LocalDate.of(PRIMEIRO_ANO, 1, 20), descricao = "Aperto", valor = 150000, movimento = "resgate", caixinhaId = viagem))
        gastarAlem(b, 2, 90000)
        tela.runOnUiThread { App.mudou() }
        tela.onNodeWithText("Janeiro só está fechando com o saque da caixinha").assertExists()
        foto("68-saldo-escuro-saque")
        tela.onNodeWithContentDescription("Próximo mês").performClick()
        foto("69-saldo-escuro-negativo")
    }

    @Test
    fun indicadoresNovosDoAno() {
        abrir("ind", exemplo = true)
        tocar("Ano 2027")
        rolarAte("Custo fixo no ano")
        foto("49-ano-custo-fixo")
        rolarAte("Mapa de calor").performClick()
        rolarAte("Placar das metas")
        foto("50-ano-mapa")
        rolarAte("Caixinhas no ano")
        foto("51-ano-placar")
        rolarAte("Viagem")
        tela.onAllNodesWithText("Viagem").onLast().performScrollTo()
        foto("52-ano-caixinhas")
    }

    @Test
    fun detalheComMetas() {
        abrir("ind", exemplo = true)
        rolarAte("Alimentação").performClick()
        foto("53-detalhe-metas")
    }

    @Test
    fun amoled() {
        abrir("metas", amoled = true, exemplo = true)
        foto("54-metas-amoled")
        tocar("Ajustes")
        foto("55-ajustes-amoled")
        tocar("Lançamentos")
        foto("56-lancar-amoled")
        tocar("Lista")
        tocar("Investimentos")
        foto("57-lista-investimentos")
    }

    @Test
    fun calendario() {
        abrir("form")
        tocar(dataSugerida().format(FmtData))
        foto("05-calendario")
        tocar("OK")
    }

    @Test
    fun lista() {
        abrir("lista")
        foto("06-lista")
        tela.onNodeWithContentDescription("Próximo mês").performClick()
        tela.onNodeWithText("Fevereiro 2027").performClick()
        foto("07-meses")
    }

    /** O cadastro oculto continua nos lançamentos antigos, que podem ser editados sem trocar de categoria. */
    @Test
    fun editarComCadastroOculto() {
        abrir("lista")
        val b = App.banco!!
        val g = b.lancamentos(mesPadrao()).first { it.tipo == "gasto" }
        val nome = b.subcategorias().first { it.id == g.subId }.nome
        b.atualizar("subcategorias", g.subId!!, nome, null, false)
        // Primeiro uso há dez dias, sem nenhum backup.
        App.prefs(tela.activity).edit().putLong("primeiroUso", System.currentTimeMillis() - 10L * 24 * 60 * 60 * 1000).apply()
        rolarAte(g.descricao).performClick()
        tela.waitForIdle()
        foto("34-editar-oculta")
        // O aviso de backup atrasado também aparece ao editar.
        tela.onNodeWithText("Backup").assertExists()
        tela.onNode(hasText("Salvar alterações") and hasClickAction()).assertIsEnabled().performClick()
        tela.waitForIdle()
        assertEquals(g.subId, b.lancamentos(mesPadrao()).first { it.id == g.id }.subId)
        assertEquals(g.categoriaId, b.lancamentos(mesPadrao()).first { it.id == g.id }.categoriaId)
    }

    @Test
    fun editarEApagar() {
        abrir("lista")
        val antes = App.banco!!.contarLancamentos()
        val primeiro = App.banco!!.lancamentos(mesPadrao()).first { it.tipo == "gasto" }
        rolarAte(primeiro.descricao).performClick()
        foto("08-editar")
        semRolar()
        tela.onNodeWithContentDescription("Apagar lançamento").performClick()
        foto("09-apagar")
        tocar("Apagar")
        tela.waitForIdle()
        assertEquals(antes - 1, App.banco!!.contarLancamentos())
    }

    @Test
    fun indicadoresDoMes() {
        abrir("ind")
        tela.onNodeWithContentDescription("Próximo mês").performClick()
        foto("10-indicadores")
        rolarAte("Formas de pagamento")
        foto("11-indicadores-categorias")
        rolarAte("Compras parceladas")
        foto("12-indicadores-parceladas")
    }

    @Test
    fun indicadoresDoAno() {
        abrir("ind", destaque = "Azul")
        tocar("Ano 2027")
        foto("13-ano-azul")
        rolarAte("Saldo")
        foto("14-ano-evolucao")
        rolarAte("Presentes/doações")
        foto("15-ano-categorias")
    }

    @Test
    fun detalheDaCategoria() {
        abrir("ind", escuro = true)
        rolarAte("Casa e contas").performClick()
        foto("16-detalhe-escuro")
    }

    @Test
    fun etiquetaDoBackup() {
        val atv = tela.activity
        val doc = DocumentFile.fromFile(atv.filesDir)
        fun item(nome: String, dia: Int, etiqueta: String?) =
            ItemBackup(doc, nome, LocalDate.of(PRIMEIRO_ANO, 1, dia).atTime(9, 30), 94208, etiqueta, 42)
        val backups = listOf(
            item("financas-x.db", 20, "antes da limpeza de dezembro"), item("automatico-x.db", 19, null),
            item("antes-do-reset-x.db", 18, null)
        )
        tela.runOnUiThread {
            atv.setContent {
                Column {
                    listOf("Verde" to false, "Azul" to false, "Verde" to true).forEach { (cor, escuro) ->
                        MaterialTheme(colorScheme = esquema(cor, escuro, false)) {
                            Surface(color = MaterialTheme.colorScheme.background) { Column(Modifier.padding(12.dp)) { ListaBackups(backups) {} } }
                        }
                    }
                }
            }
        }
        foto("59-etiqueta-backup")
        tela.onAllNodesWithText("antes da limpeza de dezembro", useUnmergedTree = true).onFirst().assertExists()
    }

    @Test
    fun ajustes() {
        abrir("ajustes")
        foto("17-ajustes")
        rolarAte("Fazer backup agora")
        foto("18-ajustes-backup")
        rolarAte("RESET").performClick()
        foto("19-reset")
    }

    @Test
    fun cadastros() {
        abrir("cad:catGasto")
        foto("20-categorias")
        tocar("Alimentação")
        foto("21-editar-categoria")
    }

    @Test
    fun escuro() {
        abrir("form", escuro = true)
        foto("22-lancar-escuro")
        tocar("Lista")
        foto("23-lista-escuro")
        tocar("Indicadores")
        foto("24-indicadores-escuro")
        tocar("Ajustes")
        foto("25-ajustes-escuro")
    }

    @Test
    fun backupDeVersaoMaisNova() {
        abrir("ajustes")
        val atv = tela.activity
        val arquivo = File(atv.cacheDir, "novo.db").also { it.delete() }
        fun pedir() {
            tela.runOnUiThread { atv.setContent { Tema { RestaurarBackup(Uri.fromFile(arquivo)) {} } } }
            tela.waitForIdle()
        }
        val b = Banco(arquivo)
        b.db.version = Banco.VERSAO + 1
        b.fechar()
        val antes = App.banco!!.contarLancamentos()
        pedir()
        tela.onNodeWithText("Backup de uma versão mais nova").assertExists()
        foto("37-backup-mais-novo")
        val erro = runCatching { Backup.restaurar(atv, Uri.fromFile(arquivo)) }.exceptionOrNull()
        assertEquals(Backup.MAIS_NOVO, erro?.message)
        assertEquals(antes, App.banco!!.contarLancamentos())
        // Da mesma versão ou de uma anterior, segue para a confirmação de sempre.
        listOf(Banco.VERSAO, Banco.VERSAO - 1).forEach { versao ->
            arquivo.delete()
            Banco(arquivo).also { it.db.version = versao }.fechar()
            tela.runOnUiThread { atv.setContent {} }
            tela.waitForIdle()
            pedir()
            tela.onNodeWithText("Restaurar este backup?").assertExists()
        }
    }

    private val rolavel = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)

    /** Quanto a tela aberta está rolada. */
    private fun rolagem(): Float {
        tela.waitForIdle()
        return tela.onAllNodes(rolavel).onFirst().fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
    }

    /** Arrasta com o dedo e devolve onde parou. */
    private fun arrastar(): Float {
        tela.onAllNodes(rolavel).onFirst().performTouchInput { swipeUp() }
        return rolagem().also { assertTrue("não rolou", it > 0f) }
    }

    /** Trocar de aba, ou voltar de uma tela de dentro, mantém a posição de cada aba. */
    @Test
    fun manterARolagem() {
        abrir("ind", exemplo = true)
        // A parte escolhida e o que foi aberto também ficam: sem eles a posição cairia em outro conteúdo.
        tocar("Ano $PRIMEIRO_ANO")
        val ind = arrastar()
        foto("90-rolagem-antes")
        val abas = listOf("Lista", "Metas", "Ajustes")
        val posicoes = abas.associateWith { tocar(it); assertEquals(it, 0f, rolagem()); arrastar() }
        abas.reversed().forEach { tocar(it); assertEquals(it, posicoes.getValue(it), rolagem()) }
        tocar("Indicadores")
        assertEquals(ind, rolagem())
        foto("91-rolagem-depois")
        tocar("Lançamentos")
        tocar("Indicadores")
        assertEquals(ind, rolagem())
    }

    /** A edição e os cadastros abrem no topo, e a tela de trás volta onde estava. */
    @Test
    @Config(qualifiers = "w360dp-h700dp-480dpi")
    fun voltarOndeEstava() {
        abrir("lista")
        val primeiro = App.banco!!.lancamentos(mesPadrao()).last { it.tipo == "gasto" }
        rolarAte(primeiro.descricao)
        val lista = rolagem()
        assertTrue(lista > 0f)
        tela.onAllNodesWithText(primeiro.descricao).onFirst().performClick()
        assertEquals(0f, rolagem())
        tela.runOnUiThread { tela.activity.onBackPressedDispatcher.onBackPressed() }
        assertEquals(lista, rolagem())
        tocar("Ajustes")
        rolarAte(tituloCadastro("formas"))
        val ajustes = rolagem()
        assertTrue(ajustes > 0f)
        tocar(tituloCadastro("formas"))
        assertEquals(0f, rolagem())
        tela.runOnUiThread { tela.activity.onBackPressedDispatcher.onBackPressed() }
        assertEquals(ajustes, rolagem())
    }

    /** 2028 fica escondido até o mês de liberação; mudando o mês nos Ajustes, aparece ou some na hora. */
    @Test
    fun anoNovoEscondido() {
        relogio = { LocalDate.of(2027, 8, 10) }
        abrir("ind", exemplo = true)
        tela.onNodeWithText("Agosto 2027").assertExists()
        tela.onNodeWithText("2028").assertDoesNotExist()
        foto("80-2028-escondido")
        repeat(4) { tela.onNodeWithContentDescription("Próximo mês").performClick() }
        tela.onNodeWithText("Dezembro 2027").assertExists()
        tela.onNodeWithContentDescription("Próximo mês").assertIsNotEnabled()
        listOf("Lista", "Metas").forEach {
            tocar(it)
            tela.onNodeWithText("2028").assertDoesNotExist()
        }
        tocar("Ajustes")
        rolarAte("Liberar a configuração de 2028")
        foto("84-ajustes-liberacao")
        // Liberando antes, 2028 aparece.
        tocar("Liberar a configuração de 2028")
        foto("85-liberacao-mes")
        tocar("Agosto")
        tocar("Indicadores")
        tela.onNodeWithContentDescription("Próximo mês").performClick()
        tela.onNodeWithText("Janeiro 2028").assertExists()
        rolarAte("2028 ainda não começou").performClick()
        tela.onNodeWithText("Para configurar").assertDoesNotExist()
        foto("82-2028-aviso-fechado")
        rolarAte("2028 ainda não começou").performClick()
        tocar("Metas")
        rolarAte("Usar as mesmas de 2027").performClick()
        val b = App.banco!!
        assertEquals(b.metas(2027).count { it.padrao != null }, b.metas(2028).size)
        tela.waitForIdle()
        tela.onNodeWithText("Usar as mesmas de 2027").assertDoesNotExist()
        foto("86-2028-metas-copiadas")
        // Adiando de novo, 2028 some e a tela passa para 2027, no mesmo mês.
        tocar("Ajustes")
        // O aviso das metas copiadas ainda cobre o fim da tela.
        tela.runOnUiThread { Avisos.host.currentSnackbarData?.dismiss() }
        tela.waitForIdle()
        rolarAte("Liberar a configuração de 2028")
        tocar("Liberar a configuração de 2028")
        tocar("Dezembro")
        tocar("Indicadores")
        tela.onNodeWithText("2028").assertDoesNotExist()
        tela.onNodeWithText("Janeiro 2027").assertExists()
    }

    @Test
    fun anoNovoLiberado() {
        relogio = { LocalDate.of(2027, 12, 5) }
        abrir("metas", exemplo = true)
        tocar("2028")
        foto("87-2028-liberado")
        // Trocar o ano mantém o mês.
        tela.onNodeWithText("Dezembro 2028").performScrollTo().assertExists()
        rolarAte("Começar do zero").performClick()
        tela.onNodeWithText("Começar do zero").assertDoesNotExist()
        rolarAte("Usar as mesmas de 2027").assertIsEnabled()
        assertTrue(App.banco!!.metas(2028).isEmpty())
        rolarAte("Corrigir saldo").performClick()
        foto("88-2028-saldo")
    }

    @Test
    fun anoNovoComecou() {
        relogio = { LocalDate.of(2028, 1, 3) }
        abrir("ind", exemplo = true)
        tela.onNodeWithText("Janeiro 2028").assertExists()
        foto("89-2028-comecou")
        rolarAte("Entendi, não mostrar mais").performClick()
        tela.onNodeWithText("2028 começou", substring = true).assertDoesNotExist()
        foto("90-2028-janeiro")
        rolarAte("Fique de olho")
        foto("91-2028-fique-de-olho")
        rolarAte("Ano 2028").performClick()
        foto("92-ano-2028")
        // 2029 fica escondido até dezembro.
        tela.onNodeWithText("2029").assertDoesNotExist()
    }

    @Test
    fun anoNovoFechadoNoEscuro() {
        relogio = { LocalDate.of(2028, 1, 3) }
        abrir("ind", escuro = true, exemplo = true)
        rolarAte("2028 começou").performClick()
        tela.onNodeWithText("Para configurar").assertDoesNotExist()
        foto("93-2028-fechado-escuro")
    }

    /** Antes da liberação, o campo Mês só tem 2027; depois, dá para escolher o ano. */
    @Test
    fun lancarNoAnoNovo() {
        relogio = { LocalDate.of(2027, 11, 5) }
        abrir("form", exemplo = true)
        tocar("Novembro")
        tela.onNodeWithText("2028").assertDoesNotExist()
        tocar("Novembro")
        relogio = { LocalDate.of(2027, 12, 5) }
        tocar("Ajustes")
        tocar("Lançamentos")
        tocar("Dezembro")
        tocar("2028")
        foto("94-lancar-2028")
        tocar("Janeiro")
        tela.onNodeWithText("jan/2028").assertExists()
        foto("95-form-2028")
    }

    @Test
    fun coresDeDestaque() {
        DESTAQUES.forEach { c ->
            abrir("ajustes", destaque = c.nome)
            foto("70-cor-${c.nome}")
        }
        listOf("Verde", "Amarelo").forEach { n ->
            abrir("ajustes", destaque = n, escuro = true)
            foto("72-escuro-$n")
            abrir("ajustes", destaque = n, amoled = true)
            foto("73-amoled-$n")
        }
        // Escuro e AMOLED: fundos em cinza puro, sem puxar para o destaque.
        DESTAQUES.forEach { c ->
            listOf(false, true).forEach { amoled ->
                val e = esquema(c.nome, escuro = true, amoled = amoled)
                listOf(
                    e.background, e.surface, e.surfaceVariant, e.surfaceDim, e.surfaceBright, e.surfaceContainerLowest,
                    e.surfaceContainerLow, e.surfaceContainer, e.surfaceContainerHigh, e.surfaceContainerHighest
                ).forEach { assertTrue(c.nome, it.red == it.green && it.green == it.blue) }
            }
        }
    }

    /** Quem usava uma cor que saiu cai na que entrou no lugar, e o ícone nunca some: sempre há exatamente um atalho ligado. */
    @Test
    fun coresQueSairam() {
        val atv = tela.activity
        val pm = atv.packageManager
        fun atalho(nome: String) = ComponentName(atv.packageName, "com.experimentoslcs.financas.basededados.Icone$nome")
        fun ligados() = (DESTAQUES.map { it.nome } + DESTAQUES_ANTIGOS.keys).filter {
            when (pm.getComponentEnabledSetting(atalho(it))) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> it == "Verde"
                else -> false
            }
        }
        // Todo atalho citado existe no manifesto, com ícone e abertura próprios.
        (DESTAQUES.map { it.nome } + DESTAQUES_ANTIGOS.keys).forEach { pm.getActivityInfo(atalho(it), PackageManager.MATCH_DISABLED_COMPONENTS) }
        DESTAQUES.forEach {
            assertTrue(it.nome, atv.resources.getIdentifier("Abertura" + it.nome, "style", atv.packageName) != 0)
            assertEquals(it.nome, it.base.toArgb(), atv.getColor(atv.resources.getIdentifier("icone_" + it.nome.lowercase(), "color", atv.packageName)))
        }
        DESTAQUES_ANTIGOS.forEach { (antiga, nova) ->
            App.prefs(atv).edit().putString("destaque", antiga).apply()
            DESTAQUES.forEach { pm.setComponentEnabledSetting(atalho(it.nome), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP) }
            pm.setComponentEnabledSetting(atalho(antiga), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
            tela.runOnUiThread { App.carregarTema(atv) }
            assertEquals(nova, App.destaque.nome)
            assertEquals(listOf(antiga), ligados())
            App.acertarIcone(atv)
            assertEquals(listOf(nova), ligados())
        }
        assertEquals("Verde", destaqueSalvo(null).nome)
        assertEquals("Rosa", destaqueSalvo("Rosa").nome)
    }
}

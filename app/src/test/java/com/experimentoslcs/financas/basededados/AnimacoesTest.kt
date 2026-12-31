package com.experimentoslcs.financas.basededados

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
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
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicInteger

/** Uma pasta do Android de mentira, que conta as perguntas feitas pela linha principal (as que travariam a tela). */
class PastaDeTeste : ContentProvider() {
    companion object {
        const val AUTORIDADE = "pasta.de.teste"
        lateinit var raiz: File
        var recusa: String? = null
        val naTela = AtomicInteger()
        val total = AtomicInteger()
    }

    private fun arquivo(id: String) = if (id == "raiz") raiz else File(raiz, id.removePrefix("raiz/"))
    private fun id(f: File) = "raiz/" + f.relativeTo(raiz).path

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        total.incrementAndGet()
        if (Looper.myLooper() == Looper.getMainLooper()) naTela.incrementAndGet()
        val id = DocumentsContract.getDocumentId(uri)
        val ids = if (uri.lastPathSegment == "children") arquivo(id).listFiles()!!.map { "$id/${it.name}" } else listOf(id)
        return MatrixCursor(projection!!).also { c ->
            ids.forEach { i ->
                val f = arquivo(i)
                c.addRow(projection.map { coluna ->
                    when (coluna) {
                        Document.COLUMN_DOCUMENT_ID -> i
                        Document.COLUMN_DISPLAY_NAME -> f.name
                        Document.COLUMN_MIME_TYPE -> if (f.isDirectory) Document.MIME_TYPE_DIR else "application/octet-stream"
                        Document.COLUMN_SIZE -> f.length()
                        Document.COLUMN_LAST_MODIFIED -> f.lastModified()
                        else -> Document.FLAG_SUPPORTS_DELETE or Document.FLAG_SUPPORTS_WRITE or Document.FLAG_DIR_SUPPORTS_CREATE
                    }
                })
            }
        }
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val uri = @Suppress("DEPRECATION") extras!!.getParcelable<Uri>("uri")!!
        val f = arquivo(DocumentsContract.getDocumentId(uri))
        if (method == "android:createDocument") {
            val novo = File(f, extras.getString(Document.COLUMN_DISPLAY_NAME)!!)
            check(novo.createNewFile())
            return Bundle().apply { putParcelable("uri", DocumentsContract.buildDocumentUriUsingTree(uri, id(novo))) }
        }
        val certo = if (method == "android:deleteDocument") f.delete() else f.renameTo(File(f.parentFile, extras.getString(Document.COLUMN_DISPLAY_NAME)!!))
        check(certo)
        return Bundle()
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val f = arquivo(DocumentsContract.getDocumentId(uri))
        // Cartão cheio, de mentira: a cópia deste arquivo nasce, mas não é gravada.
        if ("w" in mode && f.name == recusa) throw java.io.FileNotFoundException("sem espaço")
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.parseMode(mode))
    }

    override fun onCreate() = true
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
}

/** A abertura dos Ajustes sem esperar pela pasta, e as animações. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "pt-rBR-w411dp-h914dp-420dpi")
class AnimacoesTest {
    @get:Rule(order = 0)
    val preparo = object : ExternalResource() {
        override fun before() {
            relogio = { LocalDate.of(2026, 12, 24) }
            if (!WorkManager.isInitialized()) WorkManager.initialize(ApplicationProvider.getApplicationContext<Context>(), Configuration.Builder().build())
        }

        override fun after() {
            relogio = LocalDate::now
        }
    }

    @get:Rule(order = 1)
    val tela = createAndroidComposeRule<MainActivity>()

    private fun abrir(aba: String): File {
        val atv = tela.activity
        val arquivo = File(atv.filesDir, Banco.NOME_ARQUIVO)
        AnimacoesTest::class.java.getResourceAsStream("/teste.db")!!.use { e -> arquivo.outputStream().use { e.copyTo(it) } }
        App.prefs(atv).edit().putBoolean("pediuNotificacao", true).apply()
        tela.runOnUiThread {
            App.banco = Banco(arquivo)
            App.trocarTema(atv, "claro")
            atv.setContent { Tema { TelaPrincipal(aba) } }
        }
        tela.waitForIdle()
        return arquivo
    }

    /** A tela como está, sem esperar a animação acabar (a imagem do Roborazzi espera). */
    private fun quadro(nome: String) = tela.runOnUiThread {
        val raiz = tela.activity.window.decorView
        val imagem = Bitmap.createBitmap(raiz.width, raiz.height, Bitmap.Config.ARGB_8888)
        raiz.draw(Canvas(imagem))
        File("build/telas").mkdirs()
        File("build/telas/$nome.png").outputStream().use { imagem.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun arvore(id: String): Uri = DocumentsContract.buildTreeDocumentUri(PastaDeTeste.AUTORIDADE, id)

    /** A pasta do app e a de backups, já escolhidas, com [quantos] backups em [onde]. */
    private fun pastaCom(quantos: Int, onde: String = "backups"): File {
        val ctx = tela.activity
        val raiz = File(ctx.cacheDir, "pasta").also { it.deleteRecursively() }
        listOf("app", "backups", onde).forEach { File(raiz, it).mkdirs() }
        val backups = File(raiz, onde)
        val banco = File(ctx.cacheDir, "modelo.db")
        AnimacoesTest::class.java.getResourceAsStream("/teste.db")!!.use { e -> banco.outputStream().use { e.copyTo(it) } }
        for (i in 1..quantos) banco.copyTo(File(backups, "automatico-2027-%02d-%02d-120000%s.db".format((i - 1) / 28 + 1, (i - 1) % 28 + 1, if (i == quantos) "--final" else "")))
        File(backups, "anotacoes.txt").writeText("não é backup")
        PastaDeTeste.raiz = raiz
        PastaDeTeste.recusa = null
        Robolectric.buildContentProvider(PastaDeTeste::class.java).create(PastaDeTeste.AUTORIDADE)
        App.prefs(ctx).edit().remove("arvore").remove("arvoreBackups").remove("backupsMovidos").commit()
        App.guardarAcesso(ctx, "arvore", arvore("raiz/app"))
        Backup.escolherPasta(ctx, arvore("raiz/backups"))
        PastaDeTeste.naTela.set(0)
        PastaDeTeste.total.set(0)
        return raiz
    }

    /** Os backups da subpasta antiga vão para a pasta nova; se uma cópia falha, nada é apagado. */
    @Test
    fun moveOsBackupsAntigos() {
        val antiga = "app/" + BuildConfig.PASTA_BACKUPS
        val raiz = pastaCom(3, antiga)
        val ctx = tela.activity
        val sub = File(raiz, antiga)
        val nova = File(raiz, "backups")
        File(sub, "meu.db").apply { writeText("sem data no nome"); setLastModified(1_800_000_000_000) }
        fun dbs(f: File) = f.list()!!.filter { it.endsWith(".db") }.sorted()
        val antes = dbs(sub)
        val conteudo = File(sub, antes.first()).readBytes()

        // O último não grava: os quatro ficam onde estavam, e a cópia pela metade some.
        PastaDeTeste.recusa = "automatico-2027-01-03-120000--final.db"
        assertTrue(runCatching { Backup.moverAntigos(ctx) }.isFailure)
        assertEquals(antes, dbs(sub))
        assertTrue(PastaDeTeste.recusa!! !in dbs(nova))

        // Na tentativa seguinte, vão todos, sem repetir os já copiados.
        PastaDeTeste.recusa = null
        assertEquals(4, Backup.moverAntigos(ctx))
        assertEquals(emptyList<String>(), dbs(sub))
        assertTrue("o que não é backup fica", File(sub, "anotacoes.txt").exists())
        assertEquals(4, dbs(nova).size)
        assertTrue(dbs(nova).containsAll(antes - "meu.db"))
        assertTrue(dbs(nova).any { Regex("meu-2027-01-15-\\d{6}\\.db").matches(it) })
        assertTrue(File(nova, antes.first()).readBytes().contentEquals(conteudo))
        assertEquals(0, Backup.moverAntigos(ctx))
        assertEquals(4, Backup.listar(ctx).size)
    }

    /** A pasta de backups não pode ser a do app nem ficar dentro dela, e o backup vai para a pasta certa. */
    @Test
    fun pastaDeBackupsFicaForaDaPastaDoApp() {
        val raiz = pastaCom(0)
        val ctx = tela.activity
        listOf("raiz/app", "raiz/app/Backups M3").forEach { assertTrue(runCatching { Backup.escolherPasta(ctx, arvore(it)) }.isFailure) }
        assertEquals(arvore("raiz/backups"), Backup.arvore(ctx))
        // A pasta do app também não pode passar a conter a de backups.
        assertTrue(runCatching { App.escolherPasta(ctx, arvore("raiz")) }.isFailure)
        assertEquals(arvore("raiz/app"), App.arvore(ctx))
        assertTrue(!Backup.dentro(arvore("raiz/app2"), arvore("raiz/app")))
        abrir("form")
        Backup.fazer(ctx)
        assertEquals(1, File(raiz, "backups").list()!!.count { it.startsWith("financas-") })
        assertEquals(null, File(raiz, "app").list()!!.firstOrNull { it.startsWith("financas-2") })
        // Sem acesso à pasta de backups, o reset não apaga nada.
        App.prefs(ctx).edit().remove("arvoreBackups").commit()
        val quantos = App.banco!!.contarLancamentos()
        assertTrue(runCatching { App.resetar(ctx) }.isFailure)
        assertEquals(quantos, App.banco!!.contarLancamentos())
    }

    @Test
    fun telaDaPastaDeBackups() {
        pastaCom(0)
        tela.runOnUiThread { tela.activity.setContent { Tema { TelaPastaBackups {} } } }
        tela.onNodeWithText("Onde guardar os backups?").assertExists()
        captureScreenRoboImage("build/telas/00-pasta-backups.png")
    }

    @Test
    fun ajustesNaoEsperamAPasta() {
        pastaCom(40)
        abrir("form")
        tela.onAllNodesWithText("Ajustes").onLast().performClick()
        tela.waitForIdle()
        tela.waitUntil(10_000) { Backup.lista != null }
        tela.waitForIdle()
        assertEquals("perguntas à pasta que travariam a tela", 0, PastaDeTeste.naTela.get())
        assertTrue("perguntas demais: ${PastaDeTeste.total.get()}", PastaDeTeste.total.get() < 15)
        val lista = Backup.lista!!
        assertEquals(40, lista.size)
        assertEquals("final", lista.first().etiqueta)
        assertTrue(lista.all { it.automatico && it.bytes > 0 && it.lancamentos != null })
        // Todos chegam à tela, do mais novo ao mais antigo.
        tela.onNodeWithText("Backups na pasta (40)").performScrollTo()
        captureScreenRoboImage("build/telas/90-ajustes-backups.png")
        tela.onNodeWithText("Backups na pasta (40)").performScrollTo()
        captureScreenRoboImage("build/telas/90-ajustes-pastas.png")
        tela.onNodeWithText("01/01/2027 às 12:00").performScrollTo().assertExists()
        // O arquivo da lista é o de verdade: dá para excluir.
        assertTrue(Backup.excluir(tela.activity, lista.first()))
        tela.runOnUiThread { App.versao++ }
        tela.waitForIdle()
        tela.waitUntil(10_000) { Backup.lista?.size == 39 }
        tela.runOnUiThread { Backup.esquecer() }
    }

    /** Fechando, a folha desce em vez de sumir, e um segundo toque no botão não repete a ação. */
    @Test
    fun folhaDesceEIgnoraOSegundoToque() {
        var aberta by mutableStateOf(true)
        var toques = 0
        tela.runOnUiThread {
            tela.activity.setContent {
                Tema { Enquanto(aberta) { Folha({ aberta = false }, "Folha de teste") { Text("x"); Botao("Salvar teste") { toques++; aberta = false } } } }
            }
        }
        tela.waitForIdle()
        repeat(2) { vez ->
            tela.mainClock.autoAdvance = false
            tela.onNodeWithText("Salvar teste").performTouchInput { click() }
            tela.mainClock.advanceTimeBy(64)
            tela.onNodeWithText("Folha de teste").assertExists()
            tela.onNodeWithText("Salvar teste").performTouchInput { click() }
            tela.mainClock.autoAdvance = true
            tela.waitForIdle()
            assertEquals(vez + 1, toques)
            tela.onNodeWithText("Folha de teste").assertDoesNotExist()
            aberta = true
            tela.waitForIdle()
            tela.onNodeWithText("Folha de teste").assertExists()
        }
    }

    /** O gráfico cresce só na primeira vez em cada lugar; com as animações desligadas, nem nela. */
    @Test
    fun graficoSoSeAnimaNaPrimeiraVez() {
        var lugar by mutableStateOf<String?>(null)
        var parte = -1f
        tela.runOnUiThread {
            Vistos.esquecer()
            tela.activity.setContent {
                lugar?.let {
                    Lugar(it) {
                        val c = crescer()
                        parte = c.parte
                        Box(Modifier.size(80.dp).then(c.modifier))
                    }
                }
            }
        }
        fun mostrar(onde: String?): Float {
            tela.mainClock.autoAdvance = false
            parte = -1f
            tela.runOnUiThread { lugar = onde; Snapshot.sendApplyNotifications() }
            repeat(4) { tela.mainClock.advanceTimeByFrame() }
            val noComeco = parte
            if (onde != null) assertTrue("$onde precisa estar na tela", noComeco >= 0f)
            tela.mainClock.autoAdvance = true
            tela.waitForIdle()
            if (onde != null) assertEquals("$onde precisa terminar cheio", 1f, parte)
            return noComeco
        }
        assertTrue(mostrar("janeiro") < 0.5f)
        mostrar(null)
        assertEquals("ao voltar para a aba", 1f, mostrar("janeiro"))
        assertTrue("um mês ainda não visto", mostrar("fevereiro") < 0.5f)
        assertEquals("ao voltar para o mês", 1f, mostrar("janeiro"))
        App.trocarAnimar(tela.activity, false)
        try {
            assertEquals("desligadas", 1f, mostrar("março"))
        } finally {
            App.trocarAnimar(tela.activity, true)
        }
        assertTrue("ligadas de novo", mostrar("abril") < 0.5f)
    }

    /** O interruptor dos Ajustes desliga as animações e a escolha fica guardada. */
    @Test
    fun interruptorDesligaAsAnimacoes() {
        abrir("ajustes")
        val nome = "Desligadas, tudo muda na hora"
        tela.onNodeWithText(nome).performScrollTo()
        captureScreenRoboImage("build/telas/96-ajustes-animacoes.png")
        try {
            tela.onNodeWithText(nome).performClick()
            tela.waitForIdle()
            assertTrue(!App.animar)
            App.carregarAnimar(tela.activity)
            assertTrue("a escolha fica guardada", !App.animar)
            assertEquals(0f, Velocidade.scaleFactor)
            // Ao trocar de aba, a tela já entra parada.
            tela.mainClock.autoAdvance = false
            tela.onAllNodesWithText("Indicadores").onLast().performClick()
            repeat(3) { tela.mainClock.advanceTimeByFrame(); quadro("97-desligadas") }
            tela.mainClock.autoAdvance = true
        } finally {
            App.trocarAnimar(tela.activity, true)
        }
    }

    /** Imagens do meio das animações, e o fim delas igual à tela parada. */
    @Test
    fun quadros() {
        abrir("form")
        fun passo(nome: String, acao: () -> Unit) {
            tela.mainClock.autoAdvance = false
            acao()
            // Nos testes a tela só é desenhada quando se pede, e a troca de tema fotografa a tela antiga.
            repeat(3) {
                tela.mainClock.advanceTimeBy(16)
                quadro("9$nome-0")
            }
            listOf(48L, 64L, 96L).forEachIndexed { i, ms ->
                tela.mainClock.advanceTimeBy(ms)
                quadro("9$nome-$i")
            }
            tela.mainClock.autoAdvance = true
            tela.waitForIdle()
            captureScreenRoboImage("build/telas/9$nome-fim.png")
        }
        passo("1-aba") { tela.onAllNodesWithText("Indicadores").onLast().performClick() }
        // Na volta, os gráficos já aparecem cheios.
        tela.onAllNodesWithText("Lista").onLast().performClick()
        tela.waitForIdle()
        passo("5-volta") { tela.onAllNodesWithText("Indicadores").onLast().performClick() }
        tela.onNodeWithText("Gastos por categoria").performScrollTo()
        tela.waitForIdle()
        passo("2-mes") { tela.onAllNodesWithText("Lista").onLast().performClick() }
        tela.onAllNodesWithText("Ajustes").onLast().performClick()
        tela.waitForIdle()
        passo("3-tema") { tela.onAllNodesWithText("Escuro", substring = true).onFirst().performClick() }
        assertTrue(App.escuro)
        passo("4-cor") { tela.onNodeWithText("Violeta").performClick() }
        assertEquals("Violeta", App.destaque.nome)
    }
}

package com.experimentoslcs.financas.basededados

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/** Um backup na pasta de backups: arquivo, data e hora em que foi feito e tamanho. */
class ItemBackup(
    val uri: Uri, val nome: String, val quando: LocalDateTime, val bytes: Long,
    val etiqueta: String?, val lancamentos: Int?
) {
    val automatico get() = nome.startsWith("automatico-")
    val antesDeRestaurar get() = nome.startsWith("antes-de-restaurar-")
    val antesDoReset get() = nome.startsWith("antes-do-reset-")
}

object Backup {
    private const val SEMANA = 7L * 24 * 60 * 60 * 1000
    private val FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss")
    // Até a 1.0.2 o reset punha esta etiqueta sozinho, repetindo o que o tipo do backup já diz.
    private val ETIQUETA_DO_RESET = Regex("antes do reset em \\d{2}-\\d{2}-\\d{4} \\d{2}h\\d{2}")
    private val NO_NOME = Regex("(\\d{4}-\\d{2}-\\d{2}-\\d{6})")

    /** Até a 1.0.14 os backups ficavam nesta subpasta da pasta do app. Hoje ela só é lida para trazer os antigos. */
    private const val SUBPASTA_ANTIGA = BuildConfig.PASTA_BACKUPS

    /** A pasta de backups escolhida pelo usuário, separada da pasta do app. */
    fun arvore(ctx: Context): Uri? = App.prefs(ctx).getString("arvoreBackups", null)?.let(Uri::parse)

    private fun pastaOuNada(ctx: Context): DocumentFile? = arvore(ctx)?.let { App.abrirPasta(ctx, it) }

    fun temPasta(ctx: Context) = pastaOuNada(ctx) != null

    fun pasta(ctx: Context): DocumentFile =
        pastaOuNada(ctx) ?: throw IllegalStateException("Sem acesso à pasta de backups. Escolha a pasta de novo em Ajustes.")

    /** [a] é a própria pasta [b] ou fica dentro dela? */
    fun dentro(a: Uri, b: Uri): Boolean {
        if (a.authority != b.authority) return false
        val filha = DocumentsContract.getTreeDocumentId(a)
        val mae = DocumentsContract.getTreeDocumentId(b)
        return filha == mae || filha.startsWith(if (mae.endsWith(":") || mae.endsWith("/")) mae else "$mae/")
    }

    /** Pasta escolhida no seletor (1ª vez ou troca). Na troca, os backups já feitos ficam na pasta anterior. */
    fun escolherPasta(ctx: Context, uri: Uri): String {
        App.arvore(ctx)?.let { check(!dentro(uri, it)) { "a pasta de backups precisa ficar fora da pasta do app. Crie ou escolha outra." } }
        App.guardarAcesso(ctx, "arvoreBackups", uri)
        esquecer()
        pasta(ctx)
        return "Os backups vão para a pasta ${App.nomePasta(ctx, uri)}."
    }

    /** Cópia datada e consistente do banco (VACUUM INTO), gravada na pasta de backups. */
    fun fazer(ctx: Context, prefixo: String = "financas", contaComoBackup: Boolean = true): DocumentFile {
        val b = App.banco ?: throw IllegalStateException("Banco fechado")
        val nome = prefixo + "-" + LocalDateTime.now().format(FMT) + ".db"
        val temp = File(ctx.cacheDir, nome)
        temp.delete()
        b.db.execSQL("VACUUM INTO '" + temp.path.replace("'", "''") + "'")
        val doc = pasta(ctx).createFile("application/octet-stream", nome)
            ?: throw IllegalStateException("Não consegui criar o arquivo na pasta de backups")
        ctx.contentResolver.openOutputStream(doc.uri, "w")?.use { s -> temp.inputStream().use { it.copyTo(s) } }
            ?: throw IllegalStateException("Não consegui escrever na pasta de backups")
        temp.delete()
        if (contaComoBackup) App.prefs(ctx).edit().putLong("ultimoBackup", System.currentTimeMillis()).apply()
        return doc
    }

    /** Os backups da pasta já lidos, para os Ajustes abrirem sem esperar por ela. null: ainda não lidos. */
    var lista by mutableStateOf<List<ItemBackup>?>(null)
        private set
    private val leitura = Mutex()

    /** Não insiste na mudança dos antigos a cada leitura; tenta de novo na próxima abertura do app. */
    private var falhouAoMover = false

    /**
     * Lê a pasta fora da tela: cada pergunta ao Android sobre um arquivo demora, e travaria a abertura dos Ajustes.
     * Antes, se ainda houver backups na subpasta antiga, traz todos para a pasta nova.
     */
    suspend fun atualizar(ctx: Context) = leitura.withLock {
        if (!falhouAoMover) try {
            val n = withContext(Dispatchers.IO) { moverAntigos(ctx) }
            if (n > 0) aviso(ctx, if (n == 1) "1 backup movido para a pasta nova." else "$n backups movidos para a pasta nova.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            falhouAoMover = true
            aviso(ctx, "Não consegui mover todos os backups antigos (${e.message}). Os que faltam continuam na subpasta $SUBPASTA_ANTIGA.")
        }
        lista = withContext(Dispatchers.IO) { runCatching { listar(ctx) }.getOrDefault(emptyList()) }
    }

    /**
     * Traz os backups da subpasta antiga para a pasta de backups: copia todos, confere cada cópia byte a byte e
     * só então apaga os da subpasta. Se algo falhar antes disso, nada é apagado. Só mexe em arquivos .db.
     * Interrompida no meio, continua de onde parou. Uma vez por pasta do app. Devolve quantos moveu.
     */
    fun moverAntigos(ctx: Context): Int {
        val raiz = App.pasta(ctx) ?: return 0
        val destino = pastaOuNada(ctx) ?: return 0
        val origem = App.arvore(ctx).toString()
        val p = App.prefs(ctx)
        if (p.getString("backupsMovidos", null) == origem) return 0
        val sub = conteudo(ctx, raiz.uri).firstOrNull { it.nome == SUBPASTA_ANTIGA && it.tipo == Document.MIME_TYPE_DIR }
        val antigos = sub?.let { s -> conteudo(ctx, s.uri).filter { it.ehBackup } }.orEmpty()
        if (antigos.isNotEmpty()) {
            val jaLa = conteudo(ctx, destino.uri).associateBy { it.nome }
            antigos.forEach { a ->
                val nome = nomeComData(a)
                val certo = resumo(ctx, a.uri)
                if (jaLa[nome]?.let { resumo(ctx, it.uri).contentEquals(certo) } == true) return@forEach
                val novo = destino.createFile("application/octet-stream", nome) ?: throw IllegalStateException("a pasta nova não aceitou o arquivo")
                try {
                    ctx.contentResolver.openInputStream(a.uri)!!.use { e -> ctx.contentResolver.openOutputStream(novo.uri, "w")!!.use { e.copyTo(it) } }
                    check(resumo(ctx, novo.uri).contentEquals(certo)) { "a cópia de ${a.nome} saiu diferente" }
                } catch (e: Exception) {
                    runCatching { novo.delete() }
                    throw e
                }
            }
            antigos.forEach { check(DocumentsContract.deleteDocument(ctx.contentResolver, it.uri)) { "não deu para apagar ${it.nome}" } }
        }
        p.edit().putString("backupsMovidos", origem).apply()
        return antigos.size
    }

    /** Sem data no nome, vale a de modificação, que a cópia perderia: vai para o nome. */
    private fun nomeComData(a: NaPasta): String {
        if (NO_NOME.containsMatchIn(a.nome)) return a.nome
        val base = a.nome.removeSuffix(".db")
        val data = LocalDateTime.ofInstant(Instant.ofEpochMilli(a.mudou), ZoneId.systemDefault()).format(FMT)
        return base.substringBefore("--") + "-" + data + (if ("--" in base) "--" + base.substringAfter("--") else "") + ".db"
    }

    private fun resumo(ctx: Context, uri: Uri): ByteArray {
        val conta = MessageDigest.getInstance("SHA-256")
        val entrada = ctx.contentResolver.openInputStream(uri) ?: throw IllegalStateException("não deu para ler um arquivo")
        entrada.use { e ->
            val parte = ByteArray(64 * 1024)
            while (true) {
                val n = e.read(parte)
                if (n < 0) break
                conta.update(parte, 0, n)
            }
        }
        return conta.digest()
    }

    /** Ao trocar de pasta, a lista da antiga deixa de valer. */
    fun esquecer() {
        lista = null
        falhouAoMover = false
    }

    private class NaPasta(val uri: Uri, val nome: String, val tipo: String, val bytes: Long, val mudou: Long) {
        val ehBackup get() = tipo != Document.MIME_TYPE_DIR && nome.endsWith(".db")
    }

    /** Tudo o que há numa pasta, com nome, tamanho e data, numa pergunta só ao Android. */
    private fun conteudo(ctx: Context, pasta: Uri): List<NaPasta> {
        val filhos = DocumentsContract.buildChildDocumentsUriUsingTree(pasta, DocumentsContract.getDocumentId(pasta))
        val colunas = arrayOf(
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED
        )
        val saida = ArrayList<NaPasta>()
        val resposta = ctx.contentResolver.query(filhos, colunas, null, null, null) ?: throw IllegalStateException("não deu para ler a pasta")
        resposta.use { c ->
            while (c.moveToNext()) saida.add(
                NaPasta(
                    DocumentsContract.buildDocumentUriUsingTree(pasta, c.getString(0)), c.getString(1) ?: "?", c.getString(2) ?: "",
                    if (c.isNull(3)) 0 else c.getLong(3), if (c.isNull(4)) 0 else c.getLong(4)
                )
            )
        }
        return saida
    }

    /**
     * Backups da pasta, do mais novo para o mais antigo. A data vem do nome; se não houver, da última modificação.
     * Nome: prefixo-AAAA-MM-DD-HHmmss[--etiqueta].db. O nº de lançamentos é guardado no celular para não reler.
     */
    fun listar(ctx: Context): List<ItemBackup> {
        val p = App.prefs(ctx)
        val pasta = pastaOuNada(ctx) ?: return emptyList()
        return conteudo(ctx, pasta.uri).filter { it.ehBackup }.map { d ->
            val nome = d.nome
            val doNome = NO_NOME.find(nome)?.value?.let { runCatching { LocalDateTime.parse(it, FMT) }.getOrNull() }
            val quando = doNome ?: LocalDateTime.ofInstant(Instant.ofEpochMilli(d.mudou), ZoneId.systemDefault())
            val etiqueta = nome.removeSuffix(".db").substringAfter("--", "").ifBlank { null }
                ?.takeUnless { ETIQUETA_DO_RESET.matches(it) }
            val bytes = d.bytes
            val chave = "qtd:" + (doNome?.format(FMT) ?: nome) + ":" + bytes
            var qtd: Int? = p.getInt(chave, -1).takeIf { it >= 0 }
            if (qtd == null) {
                qtd = runCatching {
                    val temp = File(ctx.cacheDir, "contar.db")
                    ctx.contentResolver.openInputStream(d.uri)?.use { e -> temp.outputStream().use { e.copyTo(it) } }
                    Banco.contar(temp).also { temp.delete() }
                }.getOrNull()
                if (qtd != null) p.edit().putInt(chave, qtd).apply()
            }
            ItemBackup(d.uri, nome, quando, bytes, etiqueta, qtd)
        }.sortedByDescending { it.quando }
    }

    /** Põe (ou tira, se vazia) a etiqueta no nome do arquivo. */
    fun etiquetar(ctx: Context, item: ItemBackup, etiqueta: String): Boolean {
        val limpa = etiqueta.replace(Regex("[\\\\/:*?\"<>|]"), " ").replace(Regex("\\s+"), " ").trim().take(40)
        val base = item.nome.removeSuffix(".db").substringBefore("--")
        val novo = base + (if (limpa.isEmpty()) "" else "--$limpa") + ".db"
        return runCatching { DocumentsContract.renameDocument(ctx.contentResolver, item.uri, novo) != null }.getOrDefault(false)
    }

    /** Backup automático: um por dia, ao abrir o app. */
    fun automaticoDoDia(ctx: Context) {
        val p = App.prefs(ctx)
        val hoje = java.time.LocalDate.now().toString()
        if (p.getString("autoDia", null) == hoje) return
        if (App.banco?.temDados() != true) return
        fazer(ctx, "automatico")
        p.edit().putString("autoDia", hoje).apply()
    }

    fun compartilhar(ctx: Context, uri: Uri, nome: String?) {
        val envio = Intent(Intent.ACTION_SEND)
            .setType("application/octet-stream")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, nome)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(envio, "Enviar backup"))
    }

    fun excluir(ctx: Context, item: ItemBackup): Boolean =
        runCatching { DocumentsContract.deleteDocument(ctx.contentResolver, item.uri) }.getOrDefault(false)

    const val MAIS_NOVO = "Esse backup foi feito por uma versão mais nova do app. Atualize este app e restaure de novo."

    /** O backup é de uma versão mais nova? Se for, não dá para restaurar: esta versão não conhece o banco dele. */
    fun maisNovo(ctx: Context, uri: Uri): Boolean = runCatching {
        val temp = baixar(ctx, uri)
        Banco.maisNovo(temp).also { temp.delete() }
    }.getOrDefault(false)

    private fun baixar(ctx: Context, uri: Uri): File {
        val temp = File(ctx.cacheDir, "restaurar.db")
        temp.delete()
        ctx.contentResolver.openInputStream(uri).use { entrada ->
            if (entrada == null) throw IllegalStateException("Não consegui ler o arquivo")
            temp.outputStream().use { entrada.copyTo(it) }
        }
        return temp
    }

    /** Troca o banco atual pelo arquivo escolhido. Antes guarda uma cópia de segurança do atual na pasta de backups. */
    fun restaurar(ctx: Context, uri: Uri): String {
        if (App.banco == null) throw IllegalStateException("Banco fechado")
        val temp = baixar(ctx, uri)
        if (Banco.maisNovo(temp)) {
            temp.delete()
            throw IllegalStateException(MAIS_NOVO)
        }
        if (!Banco.valido(temp)) {
            temp.delete()
            throw IllegalStateException("Esse arquivo não é um backup deste app.")
        }
        val seguranca = fazer(ctx, "antes-de-restaurar", contaComoBackup = false)
        App.usarArquivo(ctx, temp)
        return "Backup restaurado. O banco anterior ficou salvo na pasta de backups como ${seguranca.name}."
    }

    fun ultimo(ctx: Context): Long = App.prefs(ctx).getLong("ultimoBackup", 0)

    /** Dias desde o último backup (ou desde o primeiro uso, se nunca fez). */
    fun diasSem(ctx: Context): Long {
        val p = App.prefs(ctx)
        val ref = maxOf(p.getLong("ultimoBackup", 0), p.getLong("primeiroUso", System.currentTimeMillis()))
        return (System.currentTimeMillis() - ref) / (24L * 60 * 60 * 1000)
    }

    fun agendarLembrete(ctx: Context) {
        val p = App.prefs(ctx)
        if (!p.contains("primeiroUso")) p.edit().putLong("primeiroUso", System.currentTimeMillis()).apply()
        val pedido = PeriodicWorkRequestBuilder<LembreteWorker>(1, TimeUnit.DAYS).build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("lembrete-backup", ExistingPeriodicWorkPolicy.KEEP, pedido)
    }

    fun avisarSePreciso(ctx: Context) {
        val p = App.prefs(ctx)
        if (!p.getBoolean("lembrete", true)) return
        val agora = System.currentTimeMillis()
        if (diasSem(ctx) < 7 || agora - p.getLong("ultimoAviso", 0) < SEMANA) return
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val gerente = ctx.getSystemService(NotificationManager::class.java)
        gerente.createNotificationChannel(
            NotificationChannel("backup", "Lembrete de backup", NotificationManager.IMPORTANCE_DEFAULT)
        )
        val abrir = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(ctx, "backup")
            .setSmallIcon(R.drawable.ic_notificacao)
            .setContentTitle("Hora do backup semanal")
            .setContentText("Abra o app e toque em Fazer backup agora.")
            .setContentIntent(abrir)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(ctx).notify(1, n)
        p.edit().putLong("ultimoAviso", agora).apply()
    }
}

class LembreteWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result {
        Backup.avisarSePreciso(applicationContext)
        return Result.success()
    }
}

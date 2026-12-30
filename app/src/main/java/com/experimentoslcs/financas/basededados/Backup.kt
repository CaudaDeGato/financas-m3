package com.experimentoslcs.financas.basededados

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/** Um backup na subpasta Backups: arquivo, data e hora em que foi feito e tamanho. */
class ItemBackup(
    val doc: DocumentFile, val nome: String, val quando: LocalDateTime, val bytes: Long,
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

    /** Subpasta Backups dentro da pasta do app (criada se faltar). */
    fun pasta(ctx: Context): DocumentFile {
        val p = App.pasta(ctx) ?: throw IllegalStateException("Sem acesso à pasta. Escolha a pasta de novo em Ajustes.")
        return p.findFile(BuildConfig.PASTA_BACKUPS)?.takeIf { it.isDirectory } ?: p.createDirectory(BuildConfig.PASTA_BACKUPS)
            ?: throw IllegalStateException("Não consegui criar a pasta ${BuildConfig.PASTA_BACKUPS}")
    }

    /** Cópia datada e consistente do banco (VACUUM INTO), gravada em Backups. */
    fun fazer(ctx: Context, prefixo: String = "financas", contaComoBackup: Boolean = true): DocumentFile {
        val b = App.banco ?: throw IllegalStateException("Banco fechado")
        val nome = prefixo + "-" + LocalDateTime.now().format(FMT) + ".db"
        val temp = File(ctx.cacheDir, nome)
        temp.delete()
        b.db.execSQL("VACUUM INTO '" + temp.path.replace("'", "''") + "'")
        val doc = pasta(ctx).createFile("application/octet-stream", nome)
            ?: throw IllegalStateException("Não consegui criar o arquivo em ${BuildConfig.PASTA_BACKUPS}")
        ctx.contentResolver.openOutputStream(doc.uri, "w")?.use { s -> temp.inputStream().use { it.copyTo(s) } }
            ?: throw IllegalStateException("Não consegui escrever em ${BuildConfig.PASTA_BACKUPS}")
        temp.delete()
        if (contaComoBackup) App.prefs(ctx).edit().putLong("ultimoBackup", System.currentTimeMillis()).apply()
        return doc
    }

    /** Backups da pasta, do mais novo para o mais antigo. A data vem do nome; se não houver, da última modificação. */
    /**
     * Backups da pasta, do mais novo para o mais antigo. A data vem do nome; se não houver, da última modificação.
     * Nome: prefixo-AAAA-MM-DD-HHmmss[--etiqueta].db. O nº de lançamentos é guardado no celular para não reler.
     */
    fun listar(ctx: Context): List<ItemBackup> {
        val p = App.prefs(ctx)
        return pasta(ctx).listFiles().filter { it.isFile && (it.name ?: "").endsWith(".db") }.map { d ->
            val nome = d.name ?: "?"
            val doNome = NO_NOME.find(nome)?.value?.let { runCatching { LocalDateTime.parse(it, FMT) }.getOrNull() }
            val quando = doNome ?: LocalDateTime.ofInstant(Instant.ofEpochMilli(d.lastModified()), ZoneId.systemDefault())
            val etiqueta = nome.removeSuffix(".db").substringAfter("--", "").ifBlank { null }
                ?.takeUnless { ETIQUETA_DO_RESET.matches(it) }
            val bytes = d.length()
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
            ItemBackup(d, nome, quando, bytes, etiqueta, qtd)
        }.sortedByDescending { it.quando }
    }

    /** Põe (ou tira, se vazia) a etiqueta no nome do arquivo. */
    fun etiquetar(item: ItemBackup, etiqueta: String): Boolean {
        val limpa = etiqueta.replace(Regex("[\\\\/:*?\"<>|]"), " ").replace(Regex("\\s+"), " ").trim().take(40)
        val base = item.nome.removeSuffix(".db").substringBefore("--")
        return item.doc.renameTo(base + (if (limpa.isEmpty()) "" else "--$limpa") + ".db")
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

    fun compartilhar(ctx: Context, doc: DocumentFile) {
        val envio = Intent(Intent.ACTION_SEND)
            .setType("application/octet-stream")
            .putExtra(Intent.EXTRA_STREAM, doc.uri)
            .putExtra(Intent.EXTRA_SUBJECT, doc.name)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(envio, "Enviar backup"))
    }

    fun excluir(doc: DocumentFile): Boolean = doc.delete()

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

    /** Troca o banco atual pelo arquivo escolhido. Antes guarda uma cópia de segurança do atual em Backups. */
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
        return "Backup restaurado. O banco anterior ficou salvo em ${BuildConfig.PASTA_BACKUPS} como ${seguranca.name}."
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

package com.experimentoslcs.financas.basededados

import android.content.Context
import android.content.SharedPreferences
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.documentfile.provider.DocumentFile
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

/**
 * Estado global: o banco aberto e um contador que sobe a cada mudança (as telas releem).
 *
 * Armazenamento: o app só tem acesso a DUAS pastas, escolhidas pelo usuário: a do app e a dos backups (ver Backup).
 * O Android não dá um arquivo de verdade dessa pasta, então o SQLite trabalha numa cópia
 * interna (files/financas.db) e, a cada mudança, a cópia é regravada na pasta. Ao abrir
 * (e ao voltar para o app), se o financas.db da pasta foi trocado por fora, ele é recarregado.
 * Na pasta do app fica só o financas.db (o banco em uso).
 */
object App {
    var banco by mutableStateOf<Banco?>(null)
    var versao by mutableIntStateOf(0)

    /** Tema escuro (escolhido nos Ajustes, guardado no celular). Vale também no AMOLED. */
    var escuro by mutableStateOf(false)

    /** Escuro com fundo preto puro. */
    var amoled by mutableStateOf(false)

    /** Cor de destaque (escolhida nos Ajustes, guardada no celular pelo nome). */
    var destaque by mutableStateOf(DESTAQUE_PADRAO)

    /** Itens dos Indicadores ocultados nos Ajustes, guardados no celular. Só some da tela: nenhuma conta muda. */
    var ocultos by mutableStateOf(emptySet<ItemIndicador>())
        private set

    fun mostra(item: ItemIndicador) = item !in ocultos

    fun carregarOcultos(ctx: Context) {
        val chaves = prefs(ctx).getStringSet("ocultos", null).orEmpty()
        ocultos = ItemIndicador.entries.filter { it.chave in chaves }.toSet()
    }

    fun mostrar(ctx: Context, item: ItemIndicador, sim: Boolean) {
        ocultos = if (sim) ocultos - item else ocultos + item
        prefs(ctx).edit().putStringSet("ocultos", ocultos.map { it.chave }.toSet()).apply()
    }

    /** As animações do app (interruptor nos Ajustes, guardado no celular). */
    var animar by mutableStateOf(true)
        private set

    fun carregarAnimar(ctx: Context) {
        animar = prefs(ctx).getBoolean("animar", true)
    }

    fun trocarAnimar(ctx: Context, sim: Boolean) {
        animar = sim
        prefs(ctx).edit().putBoolean("animar", sim).apply()
    }

    /** A escala das animações nas configurações do Android: 0 com "Remover animações" ligado. */
    fun velocidadeDoAndroid(): Float =
        if (::appCtx.isInitialized) Settings.Global.getFloat(appCtx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) else 1f

    fun carregarTema(ctx: Context) {
        escuro = prefs(ctx).getBoolean("escuro", false)
        amoled = escuro && prefs(ctx).getBoolean("amoled", false)
        destaque = destaqueSalvo(prefs(ctx).getString("destaque", null))
        acertarAbertura(ctx)
    }

    fun trocarDestaque(ctx: Context, c: CorDestaque) {
        destaque = c
        prefs(ctx).edit().putString("destaque", c.nome).apply()
        // O ícone só troca quando o usuário sai do app (MainActivity.onStop): trocar com o app aberto
        // desliga o atalho que abriu a janela, e o Android fecha o app.
        acertarAbertura(ctx)
    }

    /** Liga só o atalho (activity-alias) da cor de destaque, para o fundo do ícone acompanhar a cor.
     *  Chamado só ao sair do app (MainActivity.onStop). */
    fun acertarIcone(ctx: Context) {
        val pm = ctx.packageManager
        (DESTAQUES.map { it.nome } + DESTAQUES_ANTIGOS.keys).forEach { nome ->
            val comp = android.content.ComponentName(ctx.packageName, "com.experimentoslcs.financas.basededados.Icone" + nome)
            val quer = if (nome == destaque.nome) android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            else android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            if (pm.getComponentEnabledSetting(comp) != quer &&
                !(quer == android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED && nome != DESTAQUE_PADRAO.nome &&
                    pm.getComponentEnabledSetting(comp) == android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
            ) {
                runCatching { pm.setComponentEnabledSetting(comp, quer, android.content.pm.PackageManager.DONT_KILL_APP) }
            }
        }
    }

    /** [tema]: "claro", "escuro" ou "amoled". */
    fun trocarTema(ctx: Context, tema: String) {
        escuro = tema != "claro"
        amoled = tema == "amoled"
        prefs(ctx).edit().putBoolean("escuro", escuro).putBoolean("amoled", amoled).apply()
        acertarAbertura(ctx)
    }

    /** Tela de abertura do Android (13+): fundo na cor de destaque no claro, preto no escuro. Vale na próxima abertura. */
    fun acertarAbertura(ctx: Context) {
        val act = ctx as? android.app.Activity ?: return
        if (android.os.Build.VERSION.SDK_INT < 33) return
        val estilo = if (escuro) "AberturaEscuro" else "Abertura" + destaque.nome
        val id = ctx.resources.getIdentifier(estilo, "style", ctx.packageName)
        if (id != 0) runCatching { act.splashScreen.setSplashScreenTheme(id) }
    }

    private lateinit var appCtx: Context

    fun iniciar(ctx: Context) {
        appCtx = ctx.applicationContext
    }

    fun mudou() {
        versao++
        if (::appCtx.isInitialized && banco != null) {
            try {
                subir(appCtx)
            } catch (e: Exception) {
                aviso(appCtx, "Não consegui gravar na pasta: ${e.message}")
            }
        }
    }

    fun prefs(ctx: Context): SharedPreferences = ctx.getSharedPreferences("app", Context.MODE_PRIVATE)

    private fun interno(ctx: Context) = File(ctx.filesDir, Banco.NOME_ARQUIVO)

    fun arvore(ctx: Context): Uri? = prefs(ctx).getString("arvore", null)?.let(Uri::parse)

    /** A pasta do app, se ainda houver permissão para ela. */
    fun pasta(ctx: Context): DocumentFile? = arvore(ctx)?.let { abrirPasta(ctx, it) }

    /** Uma pasta escolhida no seletor, se ainda houver permissão para ela. */
    fun abrirPasta(ctx: Context, u: Uri): DocumentFile? {
        val ok = ctx.contentResolver.persistedUriPermissions.any { it.uri == u && it.isWritePermission }
        if (!ok) return null
        return DocumentFile.fromTreeUri(ctx, u)?.takeIf { it.exists() && it.canWrite() }
    }

    /** Nome legível de uma pasta escolhida (ex.: Documents/Finanças). */
    fun nomePasta(ctx: Context, u: Uri? = arvore(ctx)): String {
        if (u == null) return "nenhuma"
        val id = try {
            DocumentsContract.getTreeDocumentId(u)
        } catch (e: Exception) {
            return u.toString()
        }
        val partes = id.split(":", limit = 2)
        val volume = if (partes[0].equals("primary", true)) "Armazenamento interno" else partes[0]
        return if (partes.size < 2 || partes[1].isEmpty()) volume else partes[1]
    }

    private const val LER_E_GRAVAR = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

    /** Guarda o acesso a uma pasta escolhida e devolve o da anterior, que o app deixa de usar. */
    fun guardarAcesso(ctx: Context, chave: String, nova: Uri) {
        val antiga = prefs(ctx).getString(chave, null)?.let(Uri::parse)
        ctx.contentResolver.takePersistableUriPermission(nova, LER_E_GRAVAR)
        prefs(ctx).edit().putString(chave, nova.toString()).apply()
        if (antiga != null && antiga != nova) runCatching { ctx.contentResolver.releasePersistableUriPermission(antiga, LER_E_GRAVAR) }
    }

    /** Onde abrir o seletor de pastas: Documentos. */
    val inicioSeletor: Uri = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Documents")

    private fun arquivoNaPasta(p: DocumentFile): DocumentFile? =
        p.findFile(Banco.NOME_ARQUIVO)?.takeIf { it.isFile }

    private fun abrirInterno(ctx: Context) {
        val novo = Banco(interno(ctx))
        banco?.fechar()
        banco = novo
        versao++
    }

    private fun fecharBanco(ctx: Context) {
        banco?.fechar()
        banco = null
        File(interno(ctx).path + "-journal").delete()
    }

    /** Copia um arquivo da pasta para um temporário e diz se é um banco deste app. */
    private fun baixarValido(ctx: Context, uri: Uri): File? {
        val temp = File(ctx.cacheDir, "baixado.db")
        temp.delete()
        ctx.contentResolver.openInputStream(uri)?.use { e -> temp.outputStream().use { e.copyTo(it) } } ?: return null
        return if (Banco.valido(temp)) temp else {
            temp.delete(); null
        }
    }

    /** Troca o banco de trabalho pelo arquivo (já validado) e regrava na pasta. */
    fun usarArquivo(ctx: Context, f: File) {
        fecharBanco(ctx)
        f.inputStream().use { e -> interno(ctx).outputStream().use { e.copyTo(it) } }
        f.delete()
        abrirInterno(ctx)
        subir(ctx)
    }

    /** Regrava o banco de trabalho no financas.db da pasta. */
    fun subir(ctx: Context) {
        val p = pasta(ctx) ?: throw IllegalStateException("Sem acesso à pasta. Escolha a pasta de novo em Ajustes.")
        val alvo = arquivoNaPasta(p) ?: p.createFile("application/octet-stream", Banco.NOME_ARQUIVO)
            ?: throw IllegalStateException("Não consegui criar o ${Banco.NOME_ARQUIVO} na pasta")
        ctx.contentResolver.openOutputStream(alvo.uri, "wt")?.use { s -> interno(ctx).inputStream().use { it.copyTo(s) } }
            ?: throw IllegalStateException("Não consegui escrever na pasta")
        prefs(ctx).edit().putLong("sinc", alvo.lastModified()).apply()
    }

    /**
     * Ao abrir o app (e ao voltar para ele): pega o financas.db da pasta se ele mudou por fora,
     * senão usa a cópia interna. Devolve null se deu certo, ou o que falta.
     */
    fun carregar(ctx: Context): String? {
        if (arvore(ctx) == null) return "pasta"
        val p = pasta(ctx) ?: return "semAcesso"
        val f = arquivoNaPasta(p)
        val int = interno(ctx)
        if (f != null && (!int.exists() || f.lastModified() != prefs(ctx).getLong("sinc", -1))) {
            val temp = baixarValido(ctx, f.uri)
            if (temp != null) {
                fecharBanco(ctx)
                temp.inputStream().use { e -> int.outputStream().use { e.copyTo(it) } }
                temp.delete()
                prefs(ctx).edit().putLong("sinc", f.lastModified()).apply()
                abrirInterno(ctx)
                return null
            }
            // Arquivo da pasta estragado (ex.: gravação interrompida): a cópia interna volta para a pasta.
            if (!int.exists()) return "invalido"
        }
        if (banco == null) abrirInterno(ctx)
        if (f == null) subir(ctx)
        return null
    }

    /** Pasta escolhida no seletor (1ª vez ou troca). Se já tiver financas.db, ele passa a ser usado. */
    fun escolherPasta(ctx: Context, uri: Uri): String {
        Backup.arvore(ctx)?.let {
            check(!Backup.dentro(it, uri)) { "a pasta de backups fica dentro dessa. Escolha outra, ou troque antes a pasta de backups." }
        }
        val antiga = arvore(ctx)
        guardarAcesso(ctx, "arvore", uri)
        val p = pasta(ctx) ?: throw IllegalStateException("Sem permissão para essa pasta")
        val f = arquivoNaPasta(p)
        if (f != null) {
            val temp = baixarValido(ctx, f.uri) ?: throw IllegalStateException("O ${Banco.NOME_ARQUIVO} dessa pasta não é um banco deste app.")
            usarArquivo(ctx, temp)
            return "Abri o ${Banco.NOME_ARQUIVO} que estava na pasta."
        }
        if (banco == null) abrirInterno(ctx)
        subir(ctx)
        return if (antiga == null) "Banco criado na pasta ${nomePasta(ctx)}." else "Banco copiado para a pasta ${nomePasta(ctx)}."
    }

    /**
     * Reset: faz antes um backup "antes-do-reset-…", sem etiqueta, e só então
     * recomeça o banco do zero (cadastros iniciais). NUNCA apaga backups.
     * Se o backup falhar, nada é apagado. Tema, cor e pastas continuam.
     */
    fun resetar(ctx: Context): String {
        if (banco == null) throw IllegalStateException("Banco fechado")
        val nome = Backup.fazer(ctx, "antes-do-reset", contaComoBackup = false).name ?: throw IllegalStateException("Backup sem nome")
        fecharBanco(ctx)
        interno(ctx).delete()
        abrirInterno(ctx)
        subir(ctx)
        return "Tudo recomeçado do zero. O banco anterior está na pasta de backups ($nome)."
    }
}

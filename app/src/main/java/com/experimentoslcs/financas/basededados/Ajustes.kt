@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.experimentoslcs.financas.basededados

import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.LaunchedEffect
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId

private val FmtQuando = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy 'às' HH:mm")

private fun quando(b: ItemBackup): String = b.quando.format(FmtQuando)

private fun detalheBackup(b: ItemBackup): String = listOfNotNull(
    "Automático".takeIf { b.automatico },
    "Cópia antes de restaurar".takeIf { b.antesDeRestaurar },
    "Cópia antes do reset".takeIf { b.antesDoReset },
    b.lancamentos?.let { "$it ${if (it == 1) "lançamento" else "lançamentos"}" },
    tamanho(b.bytes)
).joinToString(" · ")

private fun tamanho(bytes: Long): String =
    if (bytes < 1024 * 1024) String.format(LOCAL, "%.0f KB", bytes / 1024.0) else String.format(LOCAL, "%.1f MB", bytes / 1048576.0)

fun tituloCadastro(chave: String): String = when (chave) {
    "catGasto" -> "Categorias de gasto"
    "catGanho" -> "Categorias de ganho"
    else -> "Formas de pagamento"
}

@Composable
private fun Nota(texto: String) = Text(
    texto, style = MaterialTheme.typography.bodyMedium, color = Suave, modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 10.dp)
)

/** Os backups da pasta; a etiqueta aparece num chip na cor de destaque. */
@Composable
fun ListaBackups(backups: List<ItemBackup>, mostrar: Int = backups.size, aoTocar: (ItemBackup) -> Unit) = Lista {
    backups.take(mostrar).forEachIndexed { i, b ->
        ItemLista(
            quando(b), i, backups.size, sub = detalheBackup(b), chip = b.etiqueta, direita = { Seta() },
            esquerda = { EmblemaTema(if (b.etiqueta != null) R.drawable.ic_etiqueta else R.drawable.ic_historico) }
        ) { aoTocar(b) }
    }
}

@Composable
fun TelaAjustes(abrirCadastro: (String) -> Unit) {
    val ctx = LocalContext.current
    val banco = App.banco ?: return
    val v = App.versao
    var arquivoRestaurar by remember { mutableStateOf<Uri?>(null) }
    val trocarCores = LocalTrocaSuave.current
    var pastaTrocada by remember { mutableIntStateOf(0) }
    // A pasta é lida depois que a tela já abriu; até lá, valem os backups lidos da última vez.
    LaunchedEffect(v, pastaTrocada) { Backup.atualizar(ctx) }
    var lembrete by remember { mutableStateOf(App.prefs(ctx).getBoolean("lembrete", true)) }
    var aberto by remember { mutableStateOf<ItemBackup?>(null) }
    var excluir by remember { mutableStateOf<ItemBackup?>(null) }
    var etiquetando by remember { mutableStateOf<ItemBackup?>(null) }
    var editarSaldo by remember { mutableStateOf<Int?>(null) }
    var mudarLiberacao by remember { mutableStateOf(false) }
    var reset by remember { mutableStateOf(false) }
    val trocar = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                aviso(ctx, App.escolherPasta(ctx, uri))
                Backup.esquecer()
                pastaTrocada++
            } catch (e: Exception) {
                aviso(ctx, "Não deu certo: ${e.message}")
            }
        }
    }
    val trocarBackups = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                aviso(ctx, Backup.escolherPasta(ctx, uri))
            } catch (e: Exception) {
                aviso(ctx, "Não deu certo: ${e.message}")
            }
            pastaTrocada++
        }
    }
    val escolherBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) arquivoRestaurar = uri
    }

    val rolagem = rememberScrollState()
    Pagina(rolagem = rolagem) {
        TituloGrupo("Tema")
        Seletor(
            listOf(
                Opcao("claro", "Claro", R.drawable.ic_claro), Opcao("escuro", "Escuro", R.drawable.ic_escuro),
                Opcao("amoled", "AMOLED")
            ),
            if (App.amoled) "amoled" else if (App.escuro) "escuro" else "claro"
        ) { t -> trocarCores { App.trocarTema(ctx, t) } }

        TituloGrupo("Cor de destaque")
        CartaoM3 {
            DESTAQUES.chunked(5).forEach { linha ->
                Row(Modifier.fillMaxWidth()) {
                    linha.forEach { c ->
                        val sel = c.nome == App.destaque.nome
                        Column(
                            Modifier.weight(1f).clip(MaterialTheme.shapes.large).clickable { trocarCores { App.trocarDestaque(ctx, c) } }.padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            BolinhaCor(c.base, sel, 48.dp) { trocarCores { App.trocarDestaque(ctx, c) } }
                            Text(
                                c.nome, maxLines = 1, color = if (sel) MaterialTheme.colorScheme.onSurface else Suave,
                                style = if (sel) MaterialTheme.typography.labelMediumEmphasized else MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                    }
                }
            }
        }

        TituloGrupo("Animações")
        Lista {
            ItemLista(
                "Animações", 0, 1, sub = "Desligadas, tudo muda na hora", esquerda = { EmblemaTema(R.drawable.ic_animacao) },
                direita = { Interruptor(App.animar) { App.trocarAnimar(ctx, it) } }
            ) { App.trocarAnimar(ctx, !App.animar) }
        }

        TituloGrupo("Cadastros")
        val cadastros = listOf(
            "catGasto" to R.drawable.ic_gasto, "catGanho" to R.drawable.ic_ganho, "formas" to R.drawable.ic_cartao
        )
        Lista {
            cadastros.forEachIndexed { i, (chave, icone) ->
                ItemLista(tituloCadastro(chave), i, cadastros.size, esquerda = { EmblemaTema(icone) }, direita = { Seta() }) { abrirCadastro(chave) }
            }
        }

        TituloGrupo("Conta")
        val anos = anosDoApp().toList()
        Lista {
            anos.forEachIndexed { i, ano ->
                ItemLista(
                    "Saldo em 01/01/$ano", i, anos.size, sub = remember(v, ano) { textoDoSaldoInicial(banco, ano) },
                    esquerda = { EmblemaTema(R.drawable.ic_valor) }, direita = { Seta() }
                ) { editarSaldo = ano }
            }
        }

        val novo = proximoAno()
        TituloGrupo("Próximo ano")
        Nota("Antes do mês escolhido, $novo não aparece no app.")
        Lista {
            ItemLista(
                "Liberar a configuração de $novo", 0, 1, sub = "Em ${nomeMesDe(Anos.liberacao(novo))}", linhas = 2,
                esquerda = { EmblemaTema(R.drawable.ic_calendario) }, direita = { Seta() }
            ) { mudarLiberacao = true }
        }

        TituloGrupo("Indicadores")
        Nota("Escolha o que aparece nos Indicadores. Ocultar não muda nenhuma conta.")
        Lista {
            val itens = ItemIndicador.entries
            itens.forEachIndexed { i, item ->
                val ligado = App.mostra(item)
                ItemLista(item.nome, i, itens.size, sub = item.onde, direita = { Interruptor(ligado) { App.mostrar(ctx, item, it) } }) {
                    App.mostrar(ctx, item, !ligado)
                }
            }
        }

        TituloGrupo("Backup")
        val ultimo = remember(v) { Backup.ultimo(ctx) }
        CartaoM3 {
            Row(verticalAlignment = Alignment.CenterVertically) {
                EmblemaTema(R.drawable.ic_salvar_copia, 56.dp)
                Column(Modifier.padding(start = 16.dp)) {
                    Text("Último backup", style = MaterialTheme.typography.bodyMedium, color = Suave)
                    Text(
                        if (ultimo == 0L) "Nunca"
                        else Instant.ofEpochMilli(ultimo).atZone(ZoneId.systemDefault()).toLocalDate().format(FmtData),
                        style = MaterialTheme.typography.titleLargeEmphasized
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Botao("Fazer backup agora", icone = R.drawable.ic_salvar_copia) {
                try {
                    val f = Backup.fazer(ctx)
                    App.mudou()
                    aviso(ctx, "Backup salvo: ${f.name}")
                } catch (e: Exception) {
                    aviso(ctx, "Backup falhou: ${e.message}")
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Lista {
            ItemLista("Fazer backup e enviar para o Drive", 0, 3, esquerda = { EmblemaTema(R.drawable.ic_nuvem) }) {
                try {
                    val f = Backup.fazer(ctx)
                    App.mudou()
                    Backup.compartilhar(ctx, f.uri, f.name)
                } catch (e: Exception) {
                    aviso(ctx, "Não deu certo: ${e.message}")
                }
            }
            ItemLista("Restaurar de outro arquivo", 1, 3, esquerda = { EmblemaTema(R.drawable.ic_historico) }) { escolherBackup.launch(arrayOf("*/*")) }
            val mudarLembrete = { ligado: Boolean ->
                lembrete = ligado
                App.prefs(ctx).edit().putBoolean("lembrete", ligado).apply()
            }
            ItemLista(
                "Lembrete semanal", 2, 3, esquerda = { EmblemaTema(R.drawable.ic_sino) },
                direita = { Interruptor(lembrete, mudarLembrete) }
            ) { mudarLembrete(!lembrete) }
        }

        TituloGrupo("Pasta de backups")
        Nota("Separada da pasta do app. Ao trocar, os backups já feitos continuam na pasta anterior.")
        Lista {
            ItemLista(
                remember(pastaTrocada) { App.nomePasta(ctx, Backup.arvore(ctx)) }, 0, 1, sub = "Toque para trocar a pasta de backups",
                esquerda = { EmblemaTema(R.drawable.ic_salvar_copia) }, direita = { Seta() }
            ) { trocarBackups.launch(App.inicioSeletor) }
        }

        val backups = Backup.lista
        TituloGrupo("Backups na pasta" + if (backups == null) "" else " (${backups.size})")
        if (backups == null) Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
        else if (backups.isEmpty()) CartaoM3 { Vazio("Nenhum backup ainda.") }
        else {
            Nota("Toque num backup para restaurar, enviar ou excluir.")
            // Com a tela já rolada, a lista vem inteira, para voltar ao mesmo lugar.
            ListaBackups(backups, aosPoucos(backups.size, tudo = rolagem.value > 0)) { aberto = it }
        }

        TituloGrupo("Pasta do app")
        Nota("Nela fica o ${Banco.NOME_ARQUIVO} (o banco em uso). O app só acessa esta pasta e a de backups. Dá para ver e copiar tudo pelo app Arquivos.")
        Lista {
            ItemLista(App.nomePasta(ctx), 0, 1, sub = "Toque para trocar de pasta", esquerda = { EmblemaTema(R.drawable.ic_pasta) }, direita = { Seta() }) {
                trocar.launch(App.inicioSeletor)
            }
        }

        TituloGrupo("Recomeçar do zero", MaterialTheme.colorScheme.error)
        Nota("Apaga todos os lançamentos, metas e caixinhas e volta os cadastros ao início. Antes, o app guarda um backup marcado como \"Cópia antes do reset\". A pasta de backups nunca é apagada.")
        Botao("RESET", estilo = Estilo.Perigo, icone = R.drawable.ic_recomecar) { reset = true }

        Text(
            "${ctx.getString(R.string.app_name)} ${BuildConfig.VERSION_NAME}", color = Suave, style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 24.dp)
        )
    }

    Enquanto(editarSaldo) { ano -> FolhaSaldoDaConta(banco, ano) { editarSaldo = null } }
    Enquanto(mudarLiberacao) { FolhaLiberacao(proximoAno()) { mudarLiberacao = false } }

    Enquanto(aberto) { b ->
        Folha({ aberto = null }, "Backup de " + quando(b), detalheBackup(b)) {
            if (b.etiqueta != null) Chip(b.etiqueta, Modifier.padding(start = 8.dp, bottom = 12.dp))
            Lista {
                ItemLista("Restaurar este backup", 0, 4, esquerda = { EmblemaTema(R.drawable.ic_historico) }) {
                    aberto = null
                    arquivoRestaurar = b.uri
                }
                ItemLista("Enviar (Drive e outros)", 1, 4, esquerda = { EmblemaTema(R.drawable.ic_nuvem) }) {
                    aberto = null
                    try {
                        Backup.compartilhar(ctx, b.uri, b.nome)
                    } catch (e: Exception) {
                        aviso(ctx, "Não deu certo: ${e.message}")
                    }
                }
                ItemLista(if (b.etiqueta == null) "Pôr etiqueta" else "Mudar etiqueta", 2, 4, esquerda = { EmblemaTema(R.drawable.ic_etiqueta) }) {
                    aberto = null
                    etiquetando = b
                }
                ItemLista("Excluir", 3, 4, c = MaterialTheme.colorScheme.error, esquerda = { Emblema(R.drawable.ic_apagar, CorGasto) }) {
                    aberto = null
                    excluir = b
                }
            }
        }
    }

    Enquanto(reset) {
        var confirma by remember { mutableStateOf("") }
        Folha(
            { reset = false }, "Recomeçar tudo do zero?",
            "Todos os lançamentos, metas e caixinhas serão apagados e os cadastros voltam ao início. Antes, o app faz um backup, marcado como " +
                "\"Cópia antes do reset\", na pasta de backups (que nunca é apagada). Para confirmar, escreva RESET abaixo."
        ) {
            CampoTexto(
                confirma, { confirma = it.take(10) }, "Escreva RESET", fundo = Cartao,
                teclado = KeyboardOptions(capitalization = KeyboardCapitalization.Characters)
            )
            Spacer(Modifier.height(16.dp))
            Botao("Resetar agora", estilo = Estilo.Perigo, icone = R.drawable.ic_recomecar, ativo = confirma.trim().uppercase() == "RESET") {
                reset = false
                try {
                    aviso(ctx, App.resetar(ctx))
                } catch (e: Exception) {
                    aviso(ctx, "Reset cancelado, nada foi apagado: ${e.message}")
                }
            }
        }
    }

    Enquanto(etiquetando) { et ->
        var texto by remember(et) { mutableStateOf(et.etiqueta ?: "") }
        Folha({ etiquetando = null }, "Etiqueta do backup", "Backup de " + quando(et) + ". Deixe vazio para tirar a etiqueta.") {
            CampoTexto(
                texto, { texto = it.take(40) }, "Etiqueta", dica = "Ex.: antes da limpeza de dezembro", fundo = Cartao,
                teclado = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
            )
            Spacer(Modifier.height(16.dp))
            Botao("Salvar etiqueta", icone = R.drawable.ic_ok) {
                etiquetando = null
                aviso(ctx, if (Backup.etiquetar(ctx, et, texto)) "Etiqueta salva." else "Não consegui mudar o nome do arquivo.")
                App.mudou()
            }
        }
    }

    excluir?.let { x ->
        Confirmar(
            "Excluir este backup?", "Backup de " + quando(x) + ". O arquivo é apagado da pasta de backups e não volta.", "Excluir",
            R.drawable.ic_apagar, aoFechar = { excluir = null }
        ) {
            excluir = null
            aviso(ctx, if (Backup.excluir(ctx, x)) "Backup excluído." else "Não consegui excluir.")
            App.mudou()
        }
    }

    arquivoRestaurar?.let { RestaurarBackup(it) { arquivoRestaurar = null } }
}

/** Confirma antes de trocar o banco pelo do backup; se ele for de uma versão mais nova, só avisa. */
@Composable
fun RestaurarBackup(uri: Uri, aoFechar: () -> Unit) {
    val ctx = LocalContext.current
    val maisNovo = remember(uri) { Backup.maisNovo(ctx, uri) }
    if (maisNovo) AlertDialog(
        onDismissRequest = aoFechar,
        icon = { Icone(R.drawable.ic_aviso) },
        title = { Text("Backup de uma versão mais nova") },
        text = { Text(Backup.MAIS_NOVO + " Nada foi trocado.") },
        confirmButton = { Button(aoFechar) { Text("Entendi") } }
    ) else Confirmar(
        "Restaurar este backup?",
        "Todos os dados atuais serão trocados pelos do backup escolhido. Antes, o app guarda uma cópia do banco atual na pasta de backups.",
        "Restaurar", R.drawable.ic_historico, aoFechar = aoFechar
    ) {
        aoFechar()
        try {
            aviso(ctx, Backup.restaurar(ctx, uri))
        } catch (e: Exception) {
            aviso(ctx, "Não restaurou: ${e.message}")
            if (App.banco == null) runCatching { App.carregar(ctx) }
        }
    }
}

/** Interruptor com ✓ na bolinha quando ligado. */
@Composable
private fun Interruptor(ligado: Boolean, aoMudar: (Boolean) -> Unit) = Switch(
    checked = ligado, onCheckedChange = aoMudar,
    thumbContent = if (ligado) ({ Icone(R.drawable.ic_ok, Modifier.size(SwitchDefaults.IconSize)) }) else null
)

// ---------------- Cadastros ----------------

private data class Edicao(
    val tabela: String,
    val id: Long?,           // null = novo
    val nome: String,
    val cor: String?,        // null = sem cor (subcategoria)
    val ativa: Boolean,
    val categoriaId: Long? = null,
    val tipoCategoria: String? = null
)

@Composable
fun TelaCadastro(chave: String) {
    val ctx = LocalContext.current
    val banco = App.banco ?: return
    val v = App.versao
    var edicao by remember { mutableStateOf<Edicao?>(null) }

    Pagina {
        Nota(
            "Toque num item para renomear, trocar a cor ou ocultar. Só dá para apagar o que nunca foi usado; " +
                "o que já foi usado pode ser ocultado (some das opções, mas fica nos lançamentos antigos)."
        )
        if (chave == "catGasto") {
            val cats = remember(v) { banco.categorias("gasto", todas = true) }
            val subs = remember(v) { banco.subcategorias(todas = true) }
            cats.forEach { c ->
                CartaoM3(Modifier.padding(bottom = 8.dp), interno = PaddingValues(start = 4.dp, end = 4.dp, bottom = 12.dp)) {
                    ItemCadastro(c.nome, c.cor, c.ativa, iconeCategoria(c.nome), 0, 1) {
                        edicao = Edicao("categorias", c.id, c.nome, c.cor, c.ativa, tipoCategoria = "gasto")
                    }
                    FlowRow(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        subs.filter { it.categoriaId == c.id }.forEach { s ->
                            Ficha(if (s.ativa) s.nome else "${s.nome} (oculta)", false) {
                                edicao = Edicao("subcategorias", s.id, s.nome, null, s.ativa, categoriaId = c.id)
                            }
                        }
                        Ficha("Nova", false, icone = R.drawable.ic_mais) {
                            edicao = Edicao("subcategorias", null, "", null, true, categoriaId = c.id)
                        }
                    }
                }
            }
            Botao("Nova categoria de gasto", Modifier.padding(top = 8.dp), icone = R.drawable.ic_mais) {
                edicao = Edicao("categorias", null, "", PALETA[0], true, tipoCategoria = "gasto")
            }
        } else {
            val tabela = if (chave == "catGanho") "categorias" else chave
            val tipoCat = if (chave == "catGanho") "ganho" else null
            val itens = remember(v, chave) {
                if (chave == "catGanho") banco.categorias("ganho", todas = true).map { Item(it.id, it.nome, it.cor, it.ativa) }
                else banco.itens(chave, todas = true)
            }
            Lista {
                itens.forEachIndexed { i, item ->
                    val icone = if (chave == "formas") R.drawable.ic_cartao else iconeCategoria(item.nome)
                    ItemCadastro(item.nome, item.cor, item.ativa, icone, i, itens.size) {
                        edicao = Edicao(tabela, item.id, item.nome, item.cor, item.ativa, tipoCategoria = tipoCat)
                    }
                }
            }
            Botao(
                if (chave == "formas") "Nova forma de pagamento" else "Nova categoria de ganho", Modifier.padding(top = 16.dp),
                icone = R.drawable.ic_mais
            ) { edicao = Edicao(tabela, null, "", PALETA[0], true, tipoCategoria = tipoCat) }
        }
    }

    Enquanto(edicao) { e ->
        val usos = remember(e) { if (e.id == null) 0 else banco.usos(e.tabela, e.id) }
        val ligados = remember(e) { if (e.id == null || usos > 0) null else avisoAoApagar(banco.ligadosA(e.tabela, e.id)) }
        EditorItem(e, usos, ligados, aoFechar = { edicao = null }, aoSalvar = { nome, corNova, ativa ->
            try {
                if (e.id == null) {
                    when (e.tabela) {
                        "subcategorias" -> banco.inserirSub(e.categoriaId!!, nome)
                        "categorias" -> banco.inserirCategoria(e.tipoCategoria!!, nome, corNova!!)
                        else -> banco.inserirItem(e.tabela, nome, corNova!!)
                    }
                } else {
                    banco.atualizar(e.tabela, e.id, nome, corNova, ativa)
                }
                App.mudou()
                edicao = null
            } catch (x: Exception) {
                avisoPorCima(ctx, "Não salvou: ${x.message}")
            }
        }, aoApagar = {
            try {
                banco.apagarCadastro(e.tabela, e.id!!)
                App.mudou()
                edicao = null
            } catch (x: Exception) {
                avisoPorCima(ctx, "Não apagou: ${x.message}")
            }
        })
    }
}

@Composable
private fun ItemCadastro(nome: String, corHex: String, ativa: Boolean, icone: Int, i: Int, total: Int, aoTocar: () -> Unit) = ItemLista(
    nome, i, total, sub = if (ativa) null else "Oculta", c = if (ativa) MaterialTheme.colorScheme.onSurface else Suave,
    esquerda = { Box(Modifier.alpha(if (ativa) 1f else 0.4f)) { Emblema(icone, cor(corHex)) } },
    direita = { Icone(R.drawable.ic_editar, Modifier.size(20.dp), Suave, "Editar") },
    aoTocar = aoTocar
)

@Composable
private fun EditorItem(
    e: Edicao,
    usos: Int,
    ligados: String?,
    aoFechar: () -> Unit,
    aoSalvar: (String, String?, Boolean) -> Unit,
    aoApagar: () -> Unit
) {
    var nome by remember { mutableStateOf(e.nome) }
    var corEsc by remember { mutableStateOf(e.cor) }
    var ativa by remember { mutableStateOf(e.ativa) }
    var confirmar by remember { mutableStateOf(false) }
    val sub = when {
        e.id == null -> null
        usos > 0 -> "Usado em $usos ${if (usos == 1) "lançamento" else "lançamentos"}."
        ligados != null -> "Sem lançamentos. $ligados"
        else -> "Ainda não foi usado."
    }
    Folha(aoFechar, if (e.id == null) "Novo" else "Editar", sub) {
        CampoTexto(nome, { nome = it }, "Nome", fundo = Cartao, teclado = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
        if (corEsc != null) {
            Spacer(Modifier.height(12.dp))
            CartaoM3 {
                Text("Cor", style = MaterialTheme.typography.titleSmallEmphasized, color = Suave)
                PALETA.chunked(6).forEach { linha ->
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        linha.forEach { h -> BolinhaCor(cor(h), h.equals(corEsc, true)) { corEsc = h } }
                    }
                }
            }
        }
        if (e.id != null) {
            Spacer(Modifier.height(12.dp))
            Lista { ItemLista("Aparece nas opções", 0, 1, direita = { Interruptor(ativa) { ativa = it } }) { ativa = !ativa } }
        }
        Spacer(Modifier.height(16.dp))
        Botao("Salvar", icone = R.drawable.ic_ok, ativo = nome.isNotBlank()) { aoSalvar(nome.trim(), corEsc, ativa) }
        if (e.id != null && usos == 0) {
            Spacer(Modifier.height(8.dp))
            Botao(if (confirmar) "Toque de novo para apagar" else "Apagar", estilo = Estilo.Perigo, icone = R.drawable.ic_apagar) {
                if (confirmar) aoApagar() else confirmar = true
            }
        }
    }
}

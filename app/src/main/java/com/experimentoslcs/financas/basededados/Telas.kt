@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.experimentoslcs.financas.basededados

import androidx.compose.foundation.ScrollState
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.time.YearMonth

private class Aba(val chave: String, val rotulo: String, @DrawableRes val icone: Int, @DrawableRes val cheio: Int)

// As abas da barra de baixo.
private val ABAS = listOf(
    Aba("form", "Lançamentos", R.drawable.ic_lancar, R.drawable.ic_lancar_cheio),
    Aba("ind", "Indicadores", R.drawable.ic_indicadores, R.drawable.ic_indicadores_cheio),
    Aba("lista", "Lista", R.drawable.ic_lista, R.drawable.ic_lista_cheio),
    Aba("metas", "Metas", R.drawable.ic_metas, R.drawable.ic_metas_cheio),
    Aba("ajustes", "Ajustes", R.drawable.ic_ajustes, R.drawable.ic_ajustes_cheio)
)

/** Tela principal: título que encolhe ao rolar, conteúdo e as cinco abas embaixo. */
@Composable
fun TelaPrincipal(inicial: String = "form") {
    var vista by rememberSaveable { mutableStateOf(inicial) }
    var editando by remember { mutableStateOf<Lanc?>(null) }
    var mesEscolhido by remember { mutableStateOf(mesPadrao()) }
    // Se o ano voltar a ficar escondido (liberação adiada), as telas passam para o último que aparece.
    val mes = mesEscolhido.withYear(minOf(mesEscolhido.year, anosDoApp().last))
    var categoria by remember { mutableStateOf<Long?>(null) }
    val guardadas = rememberSaveableStateHolder()
    PedirNotificacao()
    // Telas que ficam dentro de outra (edição, cadastro, detalhe de categoria) ganham o voltar no topo.
    val voltar: (() -> Unit)? = when {
        editando != null -> ({ editando = null })
        vista.startsWith("cad:") -> ({ vista = "ajustes" })
        vista == "ind" && categoria != null -> ({ categoria = null })
        else -> null
    }
    BackHandler(enabled = voltar != null || vista != "form") {
        if (voltar != null) voltar() else vista = "form"
    }
    val titulo = when {
        editando != null -> "Editar lançamento"
        vista == "ind" && categoria != null ->
            App.banco?.categorias("gasto", true)?.firstOrNull { it.id == categoria }?.nome ?: "Sem categoria"
        vista == "form" -> "Novo lançamento"
        vista == "lista" -> "Lançamentos do mês"
        vista == "ind" -> "Indicadores"
        vista == "metas" -> "Metas e caixinhas"
        vista == "ajustes" -> "Ajustes"
        else -> tituloCadastro(vista.removePrefix("cad:"))
    }
    val aba = if (editando != null) "lista" else if (vista.startsWith("cad:")) "ajustes" else vista
    val chave = when {
        editando != null -> "editar:${editando?.id}"
        vista == "ind" && categoria != null -> "detalhe:$categoria"
        else -> vista
    }
    // As telas entram do lado em que estão na barra de baixo; as que ficam dentro de outra vêm da direita.
    val lugar = ABAS.indexOfFirst { it.chave == aba } * 2 + if (voltar != null) 1 else 0
    // A barra de baixo fica fora das telas, para a marca da aba correr de uma para a outra.
    Scaffold(
        Modifier.fechaTecladoAoTocarFora(), containerColor = Fundo, contentWindowInsets = WindowInsets(0),
        bottomBar = {
            Abas(aba) {
                editando = null
                categoria = null
                vista = it
            }
        }
    ) { daBarra ->
        Box(Modifier.fillMaxSize().padding(daBarra).consumeWindowInsets(daBarra)) {
            Box(Modifier.deslizando(lugar, aoAbrir = true)) {
                // O título encolhido também é de cada tela, por isso a barra de cima fica aqui dentro.
                TelaGuardada(guardadas, chave, ehAba = voltar == null) {
                    val rolagem = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
                    Scaffold(
                        Modifier.nestedScroll(rolagem.nestedScrollConnection),
                        containerColor = Fundo,
                        topBar = {
                            val nome: @Composable () -> Unit = {
                                Text(titulo, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            val seta: @Composable () -> Unit = {
                                if (voltar != null) FilledTonalIconButton(voltar) { Icone(R.drawable.ic_voltar, descricao = "Voltar") }
                            }
                            val cores = TopAppBarDefaults.topAppBarColors(containerColor = Fundo, scrolledContainerColor = Fundo)
                            // O formulário usa a barra baixa e fixa, para caber inteiro na tela.
                            if (editando != null || vista == "form") TopAppBar(
                                nome, navigationIcon = seta, actions = { AvisoBackup() }, colors = cores, expandedHeight = 56.dp
                            )
                            else MediumFlexibleTopAppBar(nome, navigationIcon = seta, colors = cores, scrollBehavior = rolagem)
                        }
                    ) { margens ->
                        Box(Modifier.fillMaxSize().padding(margens).consumeWindowInsets(margens).imePadding()) {
                            val e = editando
                            when {
                                e != null -> TelaLancar(e) { editando = null }
                                vista == "form" -> TelaLancar(null) {}
                                vista == "lista" -> TelaLista(mes, { mesEscolhido = it }) { editando = it }
                                vista == "ind" -> TelaIndicadores(mes, { mesEscolhido = it }, categoria) { categoria = it }
                                vista == "metas" -> TelaMetas(mes) { mesEscolhido = it }
                                vista == "ajustes" -> TelaAjustes { vista = "cad:$it" }
                                else -> TelaCadastro(vista.removePrefix("cad:"))
                            }
                        }
                    }
                }
            }
            // Aqui, e não no Scaffold, para o aviso subir junto com o teclado e não se mexer com as telas.
            SnackbarHost(Avisos.host, Modifier.align(Alignment.BottomCenter).imePadding())
        }
    }
}

/**
 * Cada aba guarda a posição da rolagem, a parte escolhida e o que estava aberto, e volta assim.
 * As telas que ficam dentro de outra (edição, cadastro, detalhe de categoria) começam sempre no topo.
 */
@Composable
private fun TelaGuardada(guardadas: SaveableStateHolder, chave: String, ehAba: Boolean, conteudo: @Composable () -> Unit) = key(chave) {
    if (ehAba) guardadas.SaveableStateProvider(chave, conteudo) else conteudo()
}

@Composable
private fun Abas(ativa: String, aoEscolher: (String) -> Unit) {
    ShortNavigationBar(containerColor = Cartao) {
        ABAS.forEach { a ->
            val sel = a.chave == ativa
            ShortNavigationBarItem(
                selected = sel, onClick = { aoEscolher(a.chave) },
                icon = { Icone(if (sel) a.cheio else a.icone) },
                // Menor que o padrão, para "Lançamentos" caber com cinco abas.
                label = { Text(a.rotulo, maxLines = 1, softWrap = false, fontSize = 11.sp, letterSpacing = 0.sp) }
            )
        }
    }
}

/** Conteúdo rolável de uma tela, com as margens padrão. */
@Composable
fun Pagina(modifier: Modifier = Modifier, rolagem: ScrollState = rememberScrollState(), conteudo: @Composable ColumnScope.() -> Unit) = Column(
    modifier.fillMaxSize().verticalScroll(rolagem).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
    content = conteudo
)

@Composable
private fun PedirNotificacao() {
    val ctx = LocalContext.current
    val pedir = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        val p = App.prefs(ctx)
        if (!p.getBoolean("pediuNotificacao", false) &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            p.edit().putBoolean("pediuNotificacao", true).apply()
            pedir.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

/** Botão no topo do formulário quando o backup está atrasado; tocar explica e oferece fazer. */
@Composable
fun AvisoBackup() {
    val ctx = LocalContext.current
    val v = App.versao
    val dias = remember(v) { Backup.diasSem(ctx) }
    val nunca = remember(v) { Backup.ultimo(ctx) == 0L }
    val temDados = remember(v) { (App.banco?.contarLancamentos() ?: 0) > 0 }
    var aberto by remember { mutableStateOf(false) }
    if (dias < 7 || !temDados) return
    Button(
        { aberto = true }, Modifier.padding(end = 12.dp), contentPadding = PaddingValues(horizontal = 14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer, contentColor = MaterialTheme.colorScheme.onTertiaryContainer
        )
    ) {
        Icone(R.drawable.ic_aviso, Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text("Backup")
    }
    if (aberto) AlertDialog(
        onDismissRequest = { aberto = false },
        icon = { Icone(R.drawable.ic_aviso) },
        title = { Text("Backup atrasado") },
        text = { Text(if (nunca) "Você ainda não fez backup." else "Último backup há $dias dias.") },
        dismissButton = { TextButton({ aberto = false }) { Text("Depois", color = DestaqueTexto) } },
        confirmButton = {
            Button({
                aberto = false
                try {
                    val f = Backup.fazer(ctx)
                    App.mudou()
                    aviso(ctx, "Backup salvo: ${f.name}")
                } catch (e: Exception) {
                    aviso(ctx, "Backup falhou: ${e.message}")
                }
            }) { Text("Fazer agora") }
        }
    )
}

// ---------------- Lançamentos do mês ----------------

@Composable
fun TelaLista(mes: YearMonth, aoMudarMes: (YearMonth) -> Unit, aoEditar: (Lanc) -> Unit) {
    val banco = App.banco ?: return
    val v = App.versao
    var tipo by rememberSaveable { mutableStateOf("gasto") }
    var escolherMes by remember { mutableStateOf(false) }
    val todos = remember(mes, v) { banco.lancamentos(mes) }
    val cats = remember(v) { (banco.categorias("gasto", true) + banco.categorias("ganho", true)).associateBy { it.id } }
    val lista = todos.filter { it.tipo == tipo }
    PaginaComAno(mes, aoMudarMes) {
        SeletorTipo(tipo, plural = true) { tipo = it }
        Spacer(Modifier.height(12.dp))
        AvisoDoAno(banco, mes.year)
        NavegaMes(mes, aoMudarMes) { escolherMes = true }
        Spacer(Modifier.height(12.dp))
        val n = lista.size
        Column(Modifier.deslizando(mes).deslizando(TIPOS.indexOf(tipo))) {
            Destacado(
                when (tipo) { "gasto" -> "Total de gastos"; "ganho" -> "Total de ganhos"; else -> "Depositado menos resgatado" },
                lista.sumOf { if (it.movimento == "resgate") -it.valor else it.valor },
                comoFundo(corTipo(tipo)), comoTexto(corTipo(tipo)), "$n ${if (n == 1) "lançamento" else "lançamentos"}"
            )
            Spacer(Modifier.height(12.dp))
            if (lista.isEmpty()) CartaoM3 { Vazio("Nada lançado neste mês.") }
            else Lista { lista.forEachIndexed { i, l -> LinhaLanc(l, l.categoriaId?.let { cats[it]?.nome } ?: "", i, n) { aoEditar(l) } } }
        }
    }
    Enquanto(escolherMes) { FolhaMes(mes, anosDoApp(), { escolherMes = false }, aoMudarMes) }
}

/** Um lançamento na lista: categoria no emblema, nome, detalhes e valor. */
@Composable
fun LinhaLanc(l: Lanc, categoria: String, i: Int, total: Int, fundo: Color = Cartao, aoTocar: (() -> Unit)? = null) {
    val parcela = if (l.parcela != null && l.de != null) "${l.parcela}/${l.de}" else null
    val sub = listOfNotNull(
        l.data.format(FmtDiaMes), l.detalhe.ifEmpty { null }, parcela,
        "conta em ${mesDaConta(l)}".takeIf { l.mes != YearMonth.from(l.data) },
        "Assinatura".takeIf { l.assinatura }, "Fixo".takeIf { l.fixo }, "Supérfluo".takeIf { l.superfluo }
    ).joinToString(" · ")
    ItemLista(
        l.descricao, i, total, sub, fundo,
        esquerda = { Emblema(if (l.tipo == "investimento") R.drawable.ic_caixinha else iconeCategoria(categoria), cor(l.cor)) },
        direita = {
            Text((if (l.movimento == "resgate") "−" else "") + Dinheiro.txt(l.valor), style = MaterialTheme.typography.titleMediumEmphasized, color = MaterialTheme.colorScheme.onSurface)
        },
        aoTocar = aoTocar
    )
}

@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.experimentoslcs.financas.basededados

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.YearMonth

/** O mesmo nos temas claro e escuro: o vermelho do tema escuro do Material é quase rosa. */
private val VermelhoAviso = Color(0xFFD0342A)

/** Página rolável com o botão de ano fixo no topo: trocar o ano mantém o mês. Com um ano só, não há botão. */
@Composable
fun PaginaComAno(mes: YearMonth, aoMudarMes: (YearMonth) -> Unit, mostrarAno: Boolean = true, conteudo: @Composable ColumnScope.() -> Unit) {
    val anos = anosDoApp()
    val comBotao = mostrarAno && anos.first < anos.last
    Column(Modifier.fillMaxSize()) {
        if (comBotao) Box(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp)) {
            EscolhaAno(mes.year, anos) { aoMudarMes(mes.withYear(it)) }
        }
        Pagina(Modifier.weight(1f), conteudo = conteudo)
    }
}

/** 2027 | 2028. Com muitos anos, só os cinco em volta do escolhido; tocar no da ponta mostra os seguintes. */
@Composable
fun EscolhaAno(ano: Int, anos: IntRange, aoEscolher: (Int) -> Unit) {
    val primeiro = (ano - 2).coerceIn(anos.first, maxOf(anos.first, anos.last - 4))
    val lista = (primeiro..minOf(anos.last, primeiro + 4)).toList()
    Seletor(lista.map { Opcao("$it", "$it") }, "$ano", altura = 44.dp) { aoEscolher(it.toInt()) }
}

/** Aviso de um ano novo, que abre e fecha: o que configurar e o que vale saber. Fechado, fica vermelho. Some ao ser dispensado, depois que o ano começa. */
@Composable
fun AvisoDoAno(banco: Banco, ano: Int) {
    val ctx = LocalContext.current
    val v = App.versao
    val momento = Anos.momento(ano) ?: return
    val aberto = Anos.aberto(ano)
    var editarSaldo by remember { mutableStateOf(false) }
    val fundo by animateColorAsState(if (aberto) Cartao else VermelhoAviso, Ritmo.cor(), label = "aviso do ano")
    val giro by animateFloatAsState(if (aberto) 180f else 0f, Ritmo.lugar(), label = "setinha")
    Surface(
        Modifier.fillMaxWidth().padding(bottom = 12.dp), shape = MaterialTheme.shapes.extraLarge, color = fundo,
        contentColor = if (aberto) MaterialTheme.colorScheme.onSurface else Color.White
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable { Anos.abrir(ctx, ano, !aberto) }.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (aberto) EmblemaTema(R.drawable.ic_calendario)
                else Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { Icone(R.drawable.ic_calendario, Modifier.size(24.dp), Color.White) }
                Text(tituloDoAviso(ano, momento), Modifier.weight(1f).padding(horizontal = 14.dp), style = MaterialTheme.typography.titleMediumEmphasized)
                Icone(R.drawable.ic_abrir, Modifier.size(24.dp).rotate(giro), if (aberto) Suave else Color.White, if (aberto) "Fechar" else "Abrir")
            }
            AnimatedVisibility(aberto) { Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                Text(aberturaDoAviso(ano, momento), style = MaterialTheme.typography.bodyLarge)

                Parte("Para configurar")
                Item("Saldo em 01/01/$ano", "Confira se bate com o banco e corrija, se for preciso. Agora: ${remember(v, ano) { textoDoSaldoInicial(banco, ano) }}.")
                Botao("Corrigir saldo", estilo = Estilo.Tonal, icone = R.drawable.ic_valor) { editarSaldo = true }
                Spacer(Modifier.height(16.dp))
                Item("Metas e tetos", remember(v, ano, Anos.zerado(ano)) { textoDasMetas(banco, ano) })
                BotoesDasMetas(banco, ano)

                Parte("Bom ter em mente")
                bomTerEmMente(ano).forEach {
                    Row(Modifier.padding(vertical = 4.dp)) {
                        Box(Modifier.padding(top = 7.dp)) { Ponto(MaterialTheme.colorScheme.primary, 6.dp) }
                        Text(it, Modifier.padding(start = 10.dp), style = MaterialTheme.typography.bodyMedium)
                    }
                }

                if (momento == Momento.Comecou) {
                    Spacer(Modifier.height(12.dp))
                    Botao("Entendi, não mostrar mais", estilo = Estilo.Texto) { Anos.dispensar(ctx, ano) }
                }
            } }
        }
    }
    Enquanto(editarSaldo) { FolhaSaldoDaConta(banco, ano) { editarSaldo = false } }
}

@Composable
private fun Parte(texto: String) = Text(
    texto, style = MaterialTheme.typography.titleSmallEmphasized, color = DestaqueTexto, modifier = Modifier.padding(top = 20.dp, bottom = 8.dp)
)

@Composable
private fun Item(titulo: String, texto: String) {
    Text(titulo, style = MaterialTheme.typography.titleMedium)
    Text(texto, style = MaterialTheme.typography.bodyMedium, color = Suave, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))
}

/** "Usar as mesmas" e "Começar do zero"; depois de zerar, só o primeiro. */
@Composable
private fun BotoesDasMetas(banco: Banco, ano: Int) {
    val ctx = LocalContext.current
    val v = App.versao
    if (!remember(v, ano) { podeCopiarMetas(banco, ano) }) return
    Botao("Usar as mesmas de ${ano - 1}", icone = R.drawable.ic_metas) { usarAsMesmasMetas(ctx, banco, ano) }
    if (!Anos.zerado(ano)) {
        Spacer(Modifier.height(8.dp))
        Botao("Começar do zero", estilo = Estilo.Tonal, icone = R.drawable.ic_recomecar) { comecarMetasDoZero(ctx, ano) }
    }
}

/** Na aba Metas, com o aviso fechado ou dispensado: a cópia continua à mão enquanto o ano não tem metas. */
@Composable
fun MetasDoAnoNovo(banco: Banco, ano: Int) {
    val ctx = LocalContext.current
    val v = App.versao
    if (Anos.aberto(ano) || !remember(v, ano) { podeCopiarMetas(banco, ano) }) return
    Botao("Usar as mesmas de ${ano - 1}", estilo = Estilo.Tonal, icone = R.drawable.ic_metas) { usarAsMesmasMetas(ctx, banco, ano) }
    Spacer(Modifier.height(8.dp))
}

/** O mês em que o [ano] passa a aparecer no app. */
@Composable
fun FolhaLiberacao(ano: Int, aoFechar: () -> Unit) {
    val ctx = LocalContext.current
    Folha(aoFechar, "Liberar a configuração de $ano", "A partir do mês de ${ano - 1} escolhido, $ano aparece no app, para configurar e lançar.") {
        GradeMeses(Anos.liberacao(ano).monthValue) {
            Anos.mudarLiberacao(ctx, ano, YearMonth.of(ano - 1, it))
            aoFechar()
        }
    }
}

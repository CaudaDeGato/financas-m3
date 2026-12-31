@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.experimentoslcs.financas.basededados

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        App.iniciar(this)
        Backup.agendarLembrete(this)
        App.carregarTema(this)
        App.carregarOcultos(this)
        Anos.carregar(this)
        setContent {
            Tema {
                // De ponta a ponta: as barras do sistema ficam transparentes, com ícones que contrastam com o tema.
                val escuro = App.escuro
                SideEffect {
                    val nada = Color.Transparent.toArgb()
                    val estilo = if (escuro) SystemBarStyle.dark(nada) else SystemBarStyle.light(nada, nada)
                    enableEdgeToEdge(estilo, estilo)
                }
                Raiz()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Se o banco da pasta foi trocado por fora (ex.: pelo app Arquivos), recarrega.
        if (App.banco != null) runCatching { App.carregar(this) }
    }

    override fun onStop() {
        super.onStop()
        // Troca o ícone só quando o usuário sai do app (com o app aberto o Android fecharia a janela).
        // Não troca ao girar a tela nem ao recriar a tela por mudança de configuração.
        if (!isChangingConfigurations) runCatching { App.acertarIcone(applicationContext) }
    }
}

@Composable
fun Raiz() {
    val ctx = LocalContext.current
    var estado by remember { mutableStateOf<String?>("carregando") }
    MostrarAvisos()
    var temBackups by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        estado = try {
            App.carregar(ctx)
        } catch (e: Exception) {
            "erro:" + e.message
        }
        temBackups = Backup.temPasta(ctx)
    }
    // Com as duas pastas prontas: backup do dia e lista de backups pronta para os Ajustes.
    LaunchedEffect(estado, temBackups) {
        if (estado == null && temBackups) {
            runCatching { Backup.automaticoDoDia(ctx) }
            Backup.atualizar(ctx)
        }
    }
    when {
        App.banco != null && estado == null -> if (temBackups) TelaPrincipal() else TelaPastaBackups { temBackups = true }
        estado == "carregando" -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { ContainedLoadingIndicator(Modifier.size(72.dp)) }
        else -> TelaPasta(estado) { estado = null }
    }
}

/** Escolha da pasta (1ª vez, ou quando o app perdeu o acesso). O app só acessa essa e a de backups. */
@Composable
fun TelaPasta(motivo: String?, aoPronto: () -> Unit) {
    val ctx = LocalContext.current
    val escolher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                aviso(ctx, App.escolherPasta(ctx, uri))
                aoPronto()
            } catch (e: Exception) {
                aviso(ctx, "Não deu certo: ${e.message}")
            }
        }
    }
    Scaffold(
        containerColor = Fundo,
        snackbarHost = { SnackbarHost(Avisos.host) },
        bottomBar = {
            Box(Modifier.navigationBarsPadding().padding(16.dp)) {
                Botao("Escolher a pasta", icone = R.drawable.ic_pasta) { escolher.launch(App.inicioSeletor) }
            }
        }
    ) { margens ->
        Column(
            Modifier.fillMaxSize().padding(margens).deslizando(0, aoAbrir = true).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            EmblemaTema(R.drawable.ic_pasta, 96.dp)
            Text("Onde guardar o banco?", style = MaterialTheme.typography.displaySmallEmphasized)
            when {
                motivo == "semAcesso" -> Alerta("O app perdeu o acesso à pasta ${App.nomePasta(ctx)}. Escolha a pasta de novo.")
                motivo == "invalido" -> Alerta("O ${Banco.NOME_ARQUIVO} da pasta não abre. Escolha outra pasta ou restaure um backup depois.")
                motivo != null && motivo.startsWith("erro:") -> Alerta("Não consegui abrir o banco: " + motivo.removePrefix("erro:"))
            }
            Text(
                "O app guarda o banco numa pasta do celular que você escolhe. Dentro dela fica o arquivo " +
                    "${Banco.NOME_ARQUIVO} (o banco em uso). Em seguida, você escolhe outra pasta para os backups.",
                style = MaterialTheme.typography.bodyLarge
            )
            CartaoM3 {
                Text("Já usa o outro Finanças?", style = MaterialTheme.typography.titleMediumEmphasized)
                Text(
                    "Os dois apps são separados: este tem banco próprio e não mexe nos dados do outro, mesmo que você escolha a mesma pasta. " +
                        "Para trazer seus lançamentos, faça um backup lá e depois use Ajustes › Restaurar de outro arquivo aqui.",
                    style = MaterialTheme.typography.bodyMedium, color = Suave, modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

/** Escolha da pasta de backups (1ª vez, ou quando o app perdeu o acesso). Fica fora da pasta do app. */
@Composable
fun TelaPastaBackups(aoPronto: () -> Unit) {
    val ctx = LocalContext.current
    val perdeu = remember { Backup.arvore(ctx) }
    val escolher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                aviso(ctx, Backup.escolherPasta(ctx, uri))
                aoPronto()
            } catch (e: Exception) {
                aviso(ctx, "Não deu certo: ${e.message}")
            }
        }
    }
    Scaffold(
        containerColor = Fundo,
        snackbarHost = { SnackbarHost(Avisos.host) },
        bottomBar = {
            Box(Modifier.navigationBarsPadding().padding(16.dp)) {
                Botao("Escolher a pasta de backups", icone = R.drawable.ic_pasta) { escolher.launch(App.inicioSeletor) }
            }
        }
    ) { margens ->
        Column(
            Modifier.fillMaxSize().padding(margens).deslizando(0, aoAbrir = true).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            EmblemaTema(R.drawable.ic_salvar_copia, 96.dp)
            Text("Onde guardar os backups?", style = MaterialTheme.typography.displaySmallEmphasized)
            if (perdeu != null) Alerta("O app perdeu o acesso à pasta ${App.nomePasta(ctx, perdeu)}. Escolha a pasta de novo.")
            Text(
                "Os backups ficam numa pasta só deles, fora da pasta do app (${App.nomePasta(ctx)}). Dá para trocar depois em Ajustes.",
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                "Sugestão: em Documentos, crie uma pasta Backups Finanças M3 e escolha ela. Se a pasta do app tiver a subpasta " +
                    "${BuildConfig.PASTA_BACKUPS}, os backups dela são movidos para a pasta nova.",
                style = MaterialTheme.typography.bodyMedium, color = Suave
            )
        }
    }
}

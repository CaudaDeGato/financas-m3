# Finanças M3

App Android nativo (Kotlin + Jetpack Compose, Material 3 Expressive) com banco **SQLite** guardado numa pasta comum do
celular escolhida pelo usuário. O app só tem permissão para essa pasta e para a de backups (seletor do Android); como o Android não entrega um
arquivo de verdade, o SQLite trabalha numa cópia interna que é regravada no `financas-m3.db` da pasta a cada mudança, e
recarregada se o arquivo da pasta for trocado por fora.

- **Baixar o APK:** https://github.com/CaudaDeGato/financas-m3/releases/latest (tocar no arquivo `financas-m3-2.0.X.apk`)
- Backups: pasta própria, escolhida pelo usuário, fora da pasta do app e trocável em Ajustes (sugestão `Documentos/Backups Finanças M3`; cópia via `VACUUM INTO`). Os da antiga subpasta `Backups M3` são movidos para ela: o app copia todos, confere e só então apaga. Ajustes lista os backups e permite restaurar, enviar e excluir.
- Nome interno: `com.financas.m3`, desde a 1.0.15. Pode ficar instalado junto do Finanças ([CaudaDeGato/financas](https://github.com/CaudaDeGato/financas)), do qual é independente: código, banco e backups próprios.

## Versões
O GitHub Actions (`.github/workflows/apk.yml`) testa e compila cada PR, e publica `v2.0.X` em Releases a cada mudança de código na `main`. Para o APK instalar por cima do anterior sem perder dados, não mudar:

- o nome interno (`applicationId`);
- a chave de assinatura, que fica só nos segredos do repositório (`KEYSTORE_B64` e `KEYSTORE_SENHA`), nunca no código;
- o `versionCode` sempre crescente (1000 + nº da compilação).

Os dois apps têm sempre o **mesmo número de versão**, desde a 1.0.15. Ao publicar um, publicar também o outro; se nele nada mudou, basta rodar o workflow na `main` (Actions › Run workflow), que sobe a versão com o mesmo código.

## Banco (`financas-m3.db`, formato 7)
| Tabela | Conteúdo |
|---|---|
| `lancamentos` | gastos, ganhos e investimentos: data, `mes`, descrição, valor em centavos, categoria, subcategoria, forma, parcela, `movimento`, `caixinha_id`, observação e tipos de gasto (assinatura, fixo, supérfluo) |
| `categorias`, `subcategorias`, `formas` | cadastros editáveis |
| `caixinhas` | cadastro das caixinhas |
| `conta` | saldo da conta em 01/01 de cada ano, só se foi informado; senão vale a sobra de dezembro |
| `metas`, `metas_mes`, `emprestimos` | metas e tetos de cada ano, ajustes de um mês só e empréstimos de teto |

O saldo passa de um mês para o outro (saldo anterior + recebido + saques das caixinhas − gasto − guardado); nada disso é gravado, a conta é refeita dos lançamentos (`Saldos`, em `Contas.kt`).

Nos Ajustes, interruptores ocultam seis itens dos Indicadores (saldo em 01/01, em janeiro e no resumo do ano, média por dia, maior gasto, fonte principal, renda livre e comida paga pelos Benefícios). A escolha fica no celular (`ItemIndicador`, em `Comum.kt`), fora do banco e dos backups, e não muda nenhuma conta.

Os gráficos e as barras só se animam na primeira vez em que aparecem desde que o app abriu (cada mês conta como um lugar novo; `Vistos` e `Lugar`, em `Animacoes.kt`). Outro interruptor dos Ajustes desliga todas as animações (`Velocidade`, ligada às telas em `Aplicativo.kt`).

Um backup do Finanças pode ser restaurado aqui, e o do M3 no Finanças: o formato é o mesmo nos dois, e os mais antigos são convertidos.

## Anos
O app começa em 2027. O ano seguinte fica escondido até o mês de liberação: dezembro do ano anterior, ou outro mês dele escolhido nos Ajustes. Daí em diante aparece o botão de ano (2027 | 2028), com um aviso do que configurar. O ano novo começa sem metas; dois botões copiam as do ano anterior (só o valor de todo mês) ou começam do zero. As regras estão em `Anos.kt` e a tela em `AnoNovo.kt`; a liberação e o aviso dispensado ficam no celular, fora do banco e dos backups. Nos testes, `relogio` troca o dia de hoje.

## Desenvolvimento
As cores do Expressive (`Esquemas.kt`) foram geradas com a biblioteca material-color-utilities. `gradle testDebugUnitTest` percorre as telas e salva as imagens em `app/build/telas`; no Actions elas ficam no artefato `telas` da compilação.

## Licenças
O código está aqui só para consulta e não tem licença de reutilização. As fontes Montserrat e Roboto usam a SIL Open Font License (`licencas/`).

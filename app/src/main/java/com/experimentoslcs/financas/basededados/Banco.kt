package com.experimentoslcs.financas.basededados

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

data class Categoria(val id: Long, val tipo: String, val nome: String, val cor: String, val ativa: Boolean)
data class Sub(val id: Long, val categoriaId: Long, val nome: String, val ativa: Boolean)
/** Categoria ou forma nos cadastros. */
data class Item(val id: Long, val nome: String, val cor: String, val ativa: Boolean)

/**
 * Uma caixinha. [prazo] é o mês do alvo; [saldoInicial] é o de 01/01. [saldoReal], se houver, é o saldo conferido em
 * [realEm]: a partir daí a conta segue por ele. A [reserva] tem alvo automático: [mesesReserva] meses de gastos.
 */
data class Caixinha(
    val id: Long = 0,
    val nome: String,
    val alvo: Long? = null,
    val prazo: YearMonth? = null,
    val saldoInicial: Long = 0,
    val saldoReal: Long? = null,
    val realEm: LocalDate? = null,
    val reserva: Boolean = false,
    val mesesReserva: Int = 6,
    val ativa: Boolean = true
)

/**
 * Uma meta. O valor é em centavos; em centésimos de % da renda se [pct]; ou um número de vezes no tipo "vezes".
 * [padrao] vale todo mês; [meses] troca o valor só naquele mês (1 a 12). Cada ano tem as suas metas.
 */
data class Meta(
    val id: Long = 0,
    val tipo: String,
    val categoriaId: Long? = null,
    val sub1: Long? = null,
    val sub2: Long? = null,
    val pct: Boolean = false,
    val padrao: Long? = null,
    val meses: Map<Int, Long> = emptyMap(),
    val ano: Int = PRIMEIRO_ANO
)

/** Teto emprestado de uma categoria para outra, só num mês. */
data class Emprestimo(val id: Long = 0, val mes: YearMonth, val de: Long, val para: Long, val valor: Long)

data class Lanc(
    val id: Long = 0,
    val tipo: String,
    val data: LocalDate,
    val descricao: String,
    val valor: Long,
    val categoriaId: Long? = null,
    val subId: Long? = null,
    val formaId: Long? = null,
    val parcela: Int? = null,
    val de: Int? = null,
    val obs: String? = null,
    val assinatura: Boolean = false,
    val fixo: Boolean = false,
    val superfluo: Boolean = false,
    /** Mês em que o lançamento conta; pode ser diferente do mês da data. */
    val mes: YearMonth = YearMonth.from(data),
    // Só nos investimentos: "deposito" ou "resgate", e a caixinha.
    val movimento: String? = null,
    val caixinhaId: Long? = null,
    // Só para mostrar na lista
    val detalhe: String = "",
    val cor: String = "#78909C"
)

data class Fatia(val nome: String, val cor: String, val valor: Long, val id: Long = 0)

/**
 * O banco é um arquivo SQLite comum (financas.db) numa pasta do celular escolhida pelo usuário.
 * Sem WAL: tudo fica num arquivo só, fácil de copiar.
 */
class Banco(val arquivo: File) {
    val db: SQLiteDatabase = SQLiteDatabase.openDatabase(
        arquivo,
        SQLiteDatabase.OpenParams.Builder()
            .addOpenFlags(SQLiteDatabase.CREATE_IF_NECESSARY)
            .setJournalMode("DELETE")
            .setSynchronousMode("FULL")
            .build()
    )

    init {
        db.execSQL("PRAGMA foreign_keys=ON")
        migrar()
        // As metas mínimas (guardado e depósitos) saíram; um backup antigo ainda pode trazê-las.
        db.delete("metas", "tipo IN('guardado','aporte')", null)
        // Um backup do outro app traz a forma antiga com o nome de lá.
        if (db.version == VERSAO) nomearFormaAntiga("ativa=0 AND nome IN('Cofrinho','Saldo de resgate da caixinha')")
    }

    fun fechar() = db.close()

    private fun migrar() {
        if (db.version >= VERSAO) return
        db.beginTransaction()
        try {
            val v = db.version
            if (v < 1) criar() else if (v < 2) tirarInvestimentos()
            if (v < 3) adicionarMarcas()
            if (v < 4) adicionarMetasECaixinhas()
            if (v < 5) adicionarSaldoDaConta()
            if (v < 6) tirarFormaCaixinha()
            if (v < 7) separarMetasPorAno()
            db.version = VERSAO
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun criar() {
        db.execSQL(
            """CREATE TABLE categorias(id INTEGER PRIMARY KEY, tipo TEXT NOT NULL CHECK(tipo IN('gasto','ganho')),
               nome TEXT NOT NULL, cor TEXT NOT NULL, ordem INTEGER NOT NULL DEFAULT 0, ativa INTEGER NOT NULL DEFAULT 1)"""
        )
        db.execSQL(
            """CREATE TABLE subcategorias(id INTEGER PRIMARY KEY, categoria_id INTEGER NOT NULL REFERENCES categorias(id),
               nome TEXT NOT NULL, ordem INTEGER NOT NULL DEFAULT 0, ativa INTEGER NOT NULL DEFAULT 1)"""
        )
        db.execSQL(
            """CREATE TABLE formas(id INTEGER PRIMARY KEY, nome TEXT NOT NULL, cor TEXT NOT NULL,
               ordem INTEGER NOT NULL DEFAULT 0, ativa INTEGER NOT NULL DEFAULT 1)"""
        )
        criarLancamentos("lancamentos")
        db.execSQL("CREATE INDEX lancamentos_data ON lancamentos(data)")

        // Cadastros iniciais (podem ser editados no app).
        var ordem = 0
        GASTOS.forEach { (nome, cor, subs) ->
            val id = inserirCategoria("gasto", nome, cor, ordem++)
            subs.forEachIndexed { i, s -> inserirSub(id, s, i) }
        }
        ordem = 0
        GANHOS.forEach { (nome, cor) -> inserirCategoria("ganho", nome, cor, ordem++) }
        FORMAS.forEachIndexed { i, (nome, cor) -> inserirItem("formas", nome, cor, i) }
    }

    private fun criarLancamentos(nome: String) {
        db.execSQL(
            """CREATE TABLE $nome(id INTEGER PRIMARY KEY,
               tipo TEXT NOT NULL CHECK(tipo IN('gasto','ganho')),
               data TEXT NOT NULL, descricao TEXT NOT NULL, valor_centavos INTEGER NOT NULL,
               categoria_id INTEGER REFERENCES categorias(id), subcategoria_id INTEGER REFERENCES subcategorias(id),
               forma_id INTEGER REFERENCES formas(id), parcela INTEGER, de INTEGER,
               observacao TEXT, criado_em TEXT NOT NULL DEFAULT (datetime('now','localtime')))"""
        )
    }

    /** Versão 2: sem investimentos nem caixinhas. Bancos da versão 1 são convertidos. */
    private fun tirarInvestimentos() {
        criarLancamentos("lancamentos_novo")
        db.execSQL(
            """INSERT INTO lancamentos_novo(id,tipo,data,descricao,valor_centavos,categoria_id,subcategoria_id,forma_id,parcela,de,observacao,criado_em)
               SELECT id,tipo,data,descricao,valor_centavos,categoria_id,subcategoria_id,forma_id,parcela,de,observacao,criado_em
               FROM lancamentos WHERE tipo IN('gasto','ganho')"""
        )
        db.execSQL("DROP TABLE lancamentos")
        db.execSQL("ALTER TABLE lancamentos_novo RENAME TO lancamentos")
        db.execSQL("CREATE INDEX lancamentos_data ON lancamentos(data)")
        db.execSQL("DROP TABLE IF EXISTS caixinhas")
    }

    /** Versão 3: tipos de gasto assinatura, fixo e supérfluo. */
    private fun adicionarMarcas() {
        listOf("assinatura", "fixo", "superfluo").forEach {
            db.execSQL("ALTER TABLE lancamentos ADD COLUMN $it INTEGER NOT NULL DEFAULT 0")
        }
    }

    /**
     * Versão 4, igual à do Finanças: investimentos, caixinhas, metas, empréstimos de teto, mês do lançamento
     * separado da data. Bancos do Finanças (versões 1 a 3) são convertidos ao restaurar.
     */
    private fun adicionarMetasECaixinhas() {
        db.execSQL(
            """CREATE TABLE caixinhas(id INTEGER PRIMARY KEY, nome TEXT NOT NULL, alvo_centavos INTEGER, prazo TEXT,
               saldo_inicial_centavos INTEGER NOT NULL DEFAULT 0, saldo_real_centavos INTEGER, saldo_real_em TEXT,
               reserva INTEGER NOT NULL DEFAULT 0, meses_reserva INTEGER NOT NULL DEFAULT 6,
               ordem INTEGER NOT NULL DEFAULT 0, ativa INTEGER NOT NULL DEFAULT 1)"""
        )
        db.execSQL("INSERT INTO caixinhas(nome,reserva) VALUES('Reserva de emergência',1)")
        db.execSQL(
            """CREATE TABLE lancamentos_novo(id INTEGER PRIMARY KEY,
               tipo TEXT NOT NULL CHECK(tipo IN('gasto','ganho','investimento')),
               data TEXT NOT NULL, mes TEXT NOT NULL, descricao TEXT NOT NULL, valor_centavos INTEGER NOT NULL,
               categoria_id INTEGER REFERENCES categorias(id), subcategoria_id INTEGER REFERENCES subcategorias(id),
               forma_id INTEGER REFERENCES formas(id), parcela INTEGER, de INTEGER, observacao TEXT,
               assinatura INTEGER NOT NULL DEFAULT 0, fixo INTEGER NOT NULL DEFAULT 0, superfluo INTEGER NOT NULL DEFAULT 0,
               movimento TEXT CHECK(movimento IN('deposito','resgate')), caixinha_id INTEGER REFERENCES caixinhas(id),
               criado_em TEXT NOT NULL DEFAULT (datetime('now','localtime')))"""
        )
        db.execSQL(
            """INSERT INTO lancamentos_novo(id,tipo,data,mes,descricao,valor_centavos,categoria_id,subcategoria_id,forma_id,
                 parcela,de,observacao,assinatura,fixo,superfluo,criado_em)
               SELECT id,tipo,data,substr(data,1,7),descricao,valor_centavos,categoria_id,subcategoria_id,forma_id,
                 parcela,de,observacao,assinatura,fixo,superfluo,criado_em FROM lancamentos"""
        )
        db.execSQL("DROP TABLE lancamentos")
        db.execSQL("ALTER TABLE lancamentos_novo RENAME TO lancamentos")
        db.execSQL("CREATE INDEX lancamentos_mes ON lancamentos(mes)")

        // Sem uso desde a versão 6.
        db.execSQL("ALTER TABLE formas ADD COLUMN caixinha INTEGER NOT NULL DEFAULT 0")

        db.execSQL(
            """CREATE TABLE metas(id INTEGER PRIMARY KEY, tipo TEXT NOT NULL,
               categoria_id INTEGER REFERENCES categorias(id) ON DELETE CASCADE,
               sub1_id INTEGER REFERENCES subcategorias(id) ON DELETE CASCADE,
               sub2_id INTEGER REFERENCES subcategorias(id) ON DELETE SET NULL,
               pct INTEGER NOT NULL DEFAULT 0, padrao INTEGER)"""
        )
        db.execSQL(
            """CREATE TABLE metas_mes(meta_id INTEGER NOT NULL REFERENCES metas(id) ON DELETE CASCADE,
               mes INTEGER NOT NULL, valor INTEGER NOT NULL, PRIMARY KEY(meta_id,mes))"""
        )
        db.execSQL(
            """CREATE TABLE emprestimos(id INTEGER PRIMARY KEY, mes TEXT NOT NULL,
               de_id INTEGER NOT NULL REFERENCES categorias(id) ON DELETE CASCADE,
               para_id INTEGER NOT NULL REFERENCES categorias(id) ON DELETE CASCADE, valor_centavos INTEGER NOT NULL)"""
        )
    }

    /** Versão 5: quanto havia na conta em 01/01, de onde o saldo de janeiro começa. */
    private fun adicionarSaldoDaConta() {
        db.execSQL("CREATE TABLE IF NOT EXISTS conta(ano INTEGER PRIMARY KEY, saldo_inicial_centavos INTEGER NOT NULL)")
    }

    /**
     * Versão 6: o saque da caixinha soma no saldo, e a compra paga com ele é um gasto como os outros.
     * A forma de pagamento especial sai; se já foi usada, fica oculta, com um nome só, para os gastos não a perderem.
     */
    private fun tirarFormaCaixinha() {
        val usada = "id IN(SELECT forma_id FROM lancamentos WHERE forma_id IS NOT NULL)"
        db.execSQL("DELETE FROM formas WHERE caixinha=1 AND NOT $usada")
        nomearFormaAntiga("caixinha=1 AND nome COLLATE NOCASE IN('Caixinha','Cofrinho','Saldo de resgate da caixinha','Saldo de resgate do cofrinho')")
        db.execSQL("UPDATE formas SET ativa=0, caixinha=0 WHERE caixinha=1")
    }

    /** Versão 7: cada ano tem as suas metas. As que já existiam são de 2027. */
    private fun separarMetasPorAno() {
        db.execSQL("ALTER TABLE metas ADD COLUMN ano INTEGER NOT NULL DEFAULT $PRIMEIRO_ANO")
    }

    private fun nomearFormaAntiga(onde: String) = db.execSQL(
        "UPDATE formas SET nome='$FORMA_ANTIGA' WHERE $onde AND NOT EXISTS(SELECT 1 FROM formas WHERE nome='$FORMA_ANTIGA' COLLATE NOCASE)"
    )

    // ---------- Conta ----------

    /** Saldo da conta em 01/01 do [ano], sem as caixinhas; nulo se não foi informado. */
    fun saldoDaConta(ano: Int): Long? =
        db.rawQuery("SELECT saldo_inicial_centavos FROM conta WHERE ano=$ano", null).use { if (it.moveToFirst()) it.getLong(0) else null }

    fun salvarSaldoDaConta(ano: Int, centavos: Long?) {
        if (centavos == null) db.delete("conta", "ano=$ano", null)
        else db.execSQL("INSERT OR REPLACE INTO conta(ano,saldo_inicial_centavos) VALUES($ano,$centavos)")
    }

    // ---------- Cadastros ----------

    fun inserirCategoria(tipo: String, nome: String, cor: String, ordem: Int = proximaOrdem("categorias")): Long =
        db.insertOrThrow("categorias", null, ContentValues().apply {
            put("tipo", tipo); put("nome", nome); put("cor", cor); put("ordem", ordem)
        })

    fun inserirSub(categoriaId: Long, nome: String, ordem: Int = proximaOrdem("subcategorias")): Long =
        db.insertOrThrow("subcategorias", null, ContentValues().apply {
            put("categoria_id", categoriaId); put("nome", nome); put("ordem", ordem)
        })

    fun inserirItem(tabela: String, nome: String, cor: String, ordem: Int = proximaOrdem(tabela)): Long =
        db.insertOrThrow(tabela, null, ContentValues().apply {
            put("nome", nome); put("cor", cor); put("ordem", ordem)
        })

    private fun proximaOrdem(tabela: String): Int =
        db.rawQuery("SELECT COALESCE(MAX(ordem),0)+1 FROM $tabela", null).use { it.moveToFirst(); it.getInt(0) }

    /** Atualiza nome, cor (se houver) e se está ativa, em categorias, formas ou subcategorias. */
    fun atualizar(tabela: String, id: Long, nome: String, cor: String?, ativa: Boolean) {
        db.update(tabela, ContentValues().apply {
            put("nome", nome); if (cor != null) put("cor", cor); put("ativa", if (ativa) 1 else 0)
        }, "id=?", arrayOf(id.toString()))
    }

    /** Quantos lançamentos usam este cadastro (se for 0 pode apagar). */
    fun usos(tabela: String, id: Long): Int {
        val coluna = when (tabela) {
            "categorias" -> "categoria_id"
            "subcategorias" -> "subcategoria_id"
            "caixinhas" -> "caixinha_id"
            else -> "forma_id"
        }
        return db.rawQuery("SELECT COUNT(*) FROM lancamentos WHERE $coluna=?", arrayOf(id.toString()))
            .use { it.moveToFirst(); it.getInt(0) }
    }

    /** Quantas metas e quantos empréstimos de teto somem junto com uma categoria ou subcategoria. */
    fun ligadosA(tabela: String, id: Long): Pair<Int, Int> {
        fun contar(sql: String) = db.rawQuery("SELECT COUNT(*) FROM $sql", null).use { it.moveToFirst(); it.getInt(0) }
        return when (tabela) {
            "categorias" -> contar("metas WHERE categoria_id=$id OR sub1_id IN(SELECT id FROM subcategorias WHERE categoria_id=$id)") to
                contar("emprestimos WHERE de_id=$id OR para_id=$id")
            "subcategorias" -> contar("metas WHERE sub1_id=$id") to 0
            else -> 0 to 0
        }
    }

    fun apagarCadastro(tabela: String, id: Long) {
        db.beginTransaction()
        try {
            if (tabela == "categorias") db.delete("subcategorias", "categoria_id=?", arrayOf(id.toString()))
            db.delete(tabela, "id=?", arrayOf(id.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun categorias(tipo: String, todas: Boolean = false): List<Categoria> =
        db.rawQuery(
            "SELECT id,tipo,nome,cor,ativa FROM categorias WHERE tipo=? ${if (todas) "" else "AND ativa=1"} ORDER BY ordem,id",
            arrayOf(tipo)
        ).use { c -> lista(c) { Categoria(it.getLong(0), it.getString(1), it.getString(2), it.getString(3), it.getInt(4) == 1) } }

    fun subcategorias(todas: Boolean = false): List<Sub> =
        db.rawQuery(
            "SELECT id,categoria_id,nome,ativa FROM subcategorias ${if (todas) "" else "WHERE ativa=1"} ORDER BY ordem,id",
            null
        ).use { c -> lista(c) { Sub(it.getLong(0), it.getLong(1), it.getString(2), it.getInt(3) == 1) } }

    fun itens(tabela: String, todas: Boolean = false): List<Item> =
        db.rawQuery(
            "SELECT id,nome,cor,ativa FROM $tabela ${if (todas) "" else "WHERE ativa=1"} ORDER BY ordem,id",
            null
        ).use { c -> lista(c) { Item(it.getLong(0), it.getString(1), it.getString(2), it.getInt(3) == 1) } }

    // ---------- Caixinhas ----------

    /** A Reserva vem primeiro, depois as outras na ordem em que foram criadas. */
    fun caixinhas(todas: Boolean = false): List<Caixinha> =
        db.rawQuery(
            """SELECT id,nome,alvo_centavos,prazo,saldo_inicial_centavos,saldo_real_centavos,saldo_real_em,reserva,meses_reserva,ativa
               FROM caixinhas ${if (todas) "" else "WHERE ativa=1"} ORDER BY reserva DESC,ordem,id""", null
        ).use { c ->
            lista(c) {
                Caixinha(
                    it.getLong(0), it.getString(1), longo(it, 2), texto(it, 3)?.let(YearMonth::parse), it.getLong(4),
                    longo(it, 5), texto(it, 6)?.let(LocalDate::parse), it.getInt(7) == 1, it.getInt(8), it.getInt(9) == 1
                )
            }
        }

    fun salvarCaixinha(x: Caixinha): Long {
        val v = ContentValues().apply {
            put("nome", x.nome)
            put("alvo_centavos", x.alvo)
            put("prazo", x.prazo?.toString())
            put("saldo_inicial_centavos", x.saldoInicial)
            put("saldo_real_centavos", x.saldoReal)
            put("saldo_real_em", x.realEm?.toString())
            put("meses_reserva", x.mesesReserva)
            put("ativa", if (x.ativa) 1 else 0)
        }
        if (x.id != 0L) {
            db.update("caixinhas", v, "id=?", arrayOf(x.id.toString()))
            return x.id
        }
        v.put("ordem", proximaOrdem("caixinhas"))
        return db.insertOrThrow("caixinhas", null, v)
    }

    // ---------- Metas ----------

    /** As metas de um ano. */
    fun metas(ano: Int): List<Meta> {
        val porMeta = HashMap<Long, MutableMap<Int, Long>>()
        db.rawQuery("SELECT meta_id,mes,valor FROM metas_mes", null).use {
            while (it.moveToNext()) porMeta.getOrPut(it.getLong(0)) { mutableMapOf() }[it.getInt(1)] = it.getLong(2)
        }
        return db.rawQuery("SELECT id,tipo,categoria_id,sub1_id,sub2_id,pct,padrao,ano FROM metas WHERE ano=$ano ORDER BY id", null).use { c ->
            lista(c) {
                Meta(
                    it.getLong(0), it.getString(1), longo(it, 2), longo(it, 3), longo(it, 4), it.getInt(5) == 1, longo(it, 6),
                    porMeta[it.getLong(0)] ?: emptyMap(), it.getInt(7)
                )
            }
        }
    }

    /** Grava a meta e os ajustes de cada mês. Sem nenhum valor, a meta é apagada. */
    fun salvarMeta(m: Meta) {
        if (m.padrao == null && m.meses.isEmpty()) {
            if (m.id != 0L) apagarMeta(m.id)
            return
        }
        db.beginTransaction()
        try {
            val v = ContentValues().apply {
                put("tipo", m.tipo)
                put("categoria_id", m.categoriaId)
                put("sub1_id", m.sub1)
                put("sub2_id", m.sub2)
                put("pct", if (m.pct) 1 else 0)
                put("padrao", m.padrao)
                put("ano", m.ano)
            }
            val id = if (m.id == 0L) db.insertOrThrow("metas", null, v) else {
                db.update("metas", v, "id=?", arrayOf(m.id.toString()))
                m.id
            }
            db.delete("metas_mes", "meta_id=?", arrayOf(id.toString()))
            m.meses.forEach { (mes, valor) ->
                db.insertOrThrow("metas_mes", null, ContentValues().apply { put("meta_id", id); put("mes", mes); put("valor", valor) })
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Metas do ano anterior que valem todo mês: são as que podem ser copiadas para o [ano]. */
    fun metasParaCopiar(ano: Int): List<Meta> = metas(ano - 1).filter { it.padrao != null }

    /**
     * Copia para o [ano] o valor de todo mês das metas do ano anterior, sem os ajustes de um mês só.
     * Só funciona enquanto o ano não tem metas. Devolve quantas copiou.
     */
    fun copiarMetas(ano: Int): Int {
        if (metas(ano).isNotEmpty()) return 0
        val copias = metasParaCopiar(ano)
        db.beginTransaction()
        try {
            copias.forEach { salvarMeta(it.copy(id = 0, meses = emptyMap(), ano = ano)) }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return copias.size
    }

    fun apagarMeta(id: Long) {
        db.delete("metas", "id=?", arrayOf(id.toString()))
    }

    fun emprestimos(mes: YearMonth): List<Emprestimo> =
        db.rawQuery("SELECT id,mes,de_id,para_id,valor_centavos FROM emprestimos WHERE mes=? ORDER BY id", arrayOf(mes.toString())).use { c ->
            lista(c) { Emprestimo(it.getLong(0), YearMonth.parse(it.getString(1)), it.getLong(2), it.getLong(3), it.getLong(4)) }
        }

    fun salvarEmprestimo(e: Emprestimo) {
        val v = ContentValues().apply {
            put("mes", e.mes.toString()); put("de_id", e.de); put("para_id", e.para); put("valor_centavos", e.valor)
        }
        if (e.id == 0L) db.insertOrThrow("emprestimos", null, v) else db.update("emprestimos", v, "id=?", arrayOf(e.id.toString()))
    }

    fun apagarEmprestimo(id: Long) {
        db.delete("emprestimos", "id=?", arrayOf(id.toString()))
    }

    // ---------- Lançamentos ----------

    fun salvar(l: Lanc): Long {
        val v = ContentValues().apply {
            put("tipo", l.tipo)
            put("data", l.data.toString())
            put("mes", l.mes.toString())
            put("movimento", l.movimento)
            put("caixinha_id", l.caixinhaId)
            put("descricao", l.descricao)
            put("valor_centavos", l.valor)
            put("categoria_id", l.categoriaId)
            put("subcategoria_id", l.subId)
            put("forma_id", l.formaId)
            put("parcela", l.parcela)
            put("de", l.de)
            put("assinatura", if (l.assinatura) 1 else 0)
            put("fixo", if (l.fixo) 1 else 0)
            put("superfluo", if (l.superfluo) 1 else 0)
            put("observacao", l.obs)
        }
        return if (l.id == 0L) db.insertOrThrow("lancamentos", null, v)
        else {
            db.update("lancamentos", v, "id=?", arrayOf(l.id.toString())); l.id
        }
    }

    fun apagar(id: Long) {
        db.delete("lancamentos", "id=?", arrayOf(id.toString()))
    }

    /** Lançamentos que contam no mês; com [antesDe], só os de data anterior a ela. */
    fun lancamentos(mes: YearMonth, antesDe: LocalDate? = null): List<Lanc> =
        ler("WHERE l.mes=?" + if (antesDe == null) "" else " AND l.data<?", listOfNotNull(mes.toString(), antesDe?.toString()))

    fun lancamentosDoAno(ano: Int): List<Lanc> = lancamentosEntre(ano, ano)

    /** Do ano [de] ao ano [ate], os dois inclusive. */
    fun lancamentosEntre(de: Int, ate: Int): List<Lanc> = ler("WHERE l.mes BETWEEN ? AND ?", listOf("$de-01", "$ate-12"))

    /** Os lançamentos de todos os anos. */
    fun todosOsLancamentos(): List<Lanc> = ler("", emptyList())

    /** Já existe um lançamento do mesmo tipo, com o mesmo valor e a mesma data? */
    fun repetido(tipo: String, valor: Long, data: LocalDate): Boolean =
        db.rawQuery(
            "SELECT 1 FROM lancamentos WHERE tipo=? AND valor_centavos=$valor AND data=? LIMIT 1", arrayOf(tipo, data.toString())
        ).use { it.moveToFirst() }

    private fun ler(onde: String, valores: List<String>): List<Lanc> =
        db.rawQuery(
            """SELECT l.id,l.tipo,l.data,l.descricao,l.valor_centavos,l.categoria_id,l.subcategoria_id,l.forma_id,
                      l.parcela,l.de,l.observacao,
                      c.nome,c.cor,s.nome,f.nome,l.assinatura,l.fixo,l.superfluo,l.mes,l.movimento,l.caixinha_id,x.nome
               FROM lancamentos l
               LEFT JOIN categorias c ON c.id=l.categoria_id
               LEFT JOIN subcategorias s ON s.id=l.subcategoria_id
               LEFT JOIN formas f ON f.id=l.forma_id
               LEFT JOIN caixinhas x ON x.id=l.caixinha_id
               $onde ORDER BY l.data DESC, l.id DESC""",
            valores.toTypedArray()
        ).use { c ->
            lista(c) {
                val tipo = it.getString(1)
                val movimento = texto(it, 19)
                val partes = when (tipo) {
                    "gasto" -> listOfNotNull(texto(it, 13), texto(it, 14))
                    "ganho" -> listOfNotNull(texto(it, 11))
                    else -> listOfNotNull(movimento?.let(::nomeMovimento), texto(it, 21))
                }
                Lanc(
                    id = it.getLong(0), tipo = tipo, data = LocalDate.parse(it.getString(2)),
                    descricao = it.getString(3), valor = it.getLong(4),
                    categoriaId = longo(it, 5), subId = longo(it, 6), formaId = longo(it, 7),
                    parcela = longo(it, 8)?.toInt(), de = longo(it, 9)?.toInt(), obs = texto(it, 10),
                    assinatura = it.getInt(15) == 1, fixo = it.getInt(16) == 1, superfluo = it.getInt(17) == 1,
                    mes = YearMonth.parse(it.getString(18)), movimento = movimento, caixinhaId = longo(it, 20),
                    detalhe = partes.joinToString(" · "),
                    cor = if (tipo == "investimento") COR_INVESTIMENTO else texto(it, 12) ?: "#78909C"
                )
            }
        }

    fun contarLancamentos(): Int =
        db.rawQuery("SELECT COUNT(*) FROM lancamentos", null).use { it.moveToFirst(); it.getInt(0) }

    private fun contar(tabela: String): Int = db.rawQuery("SELECT COUNT(*) FROM $tabela", null).use { it.moveToFirst(); it.getInt(0) }

    /** Há algo que valha um backup? (Metas podem existir antes do primeiro lançamento.) */
    fun temDados(): Boolean =
        contarLancamentos() > 0 || contar("metas") > 0 || contar("conta") > 0 ||
            caixinhas(true).any { !it.reserva || it.saldoInicial != 0L || it.saldoReal != null }

    private fun <T> lista(c: Cursor, f: (Cursor) -> T): List<T> {
        val out = ArrayList<T>()
        while (c.moveToNext()) out.add(f(c))
        return out
    }

    private fun texto(c: Cursor, i: Int): String? = if (c.isNull(i)) null else c.getString(i)
    private fun longo(c: Cursor, i: Int): Long? = if (c.isNull(i)) null else c.getLong(i)

    companion object {
        const val VERSAO = 7
        /** Nome da forma que existiu até a versão 5, para os gastos que já a usavam. */
        const val FORMA_ANTIGA = "Saldo de resgate da caixinha"
        const val COR_INVESTIMENTO = "#7B1E57"
        /** Nome próprio, diferente do financas.db do app de interface clássica (ver build.gradle.kts). */
        const val NOME_ARQUIVO = BuildConfig.ARQUIVO_BANCO

        val GASTOS = listOf(
            Triple("Alimentação", "#FF6B1A", listOf("Supermercado", "Restaurante", "Delivery", "Outros (alimentação)")),
            Triple("Transporte", "#1E88E5", listOf("App de corrida", "Ônibus", "Outros (transporte)")),
            Triple("Casa e contas", "#8E44EC", listOf("Água", "Energia", "Internet", "Telefonia", "Móvel", "Eletrodoméstico", "Outros (casa)")),
            Triple("Entretenimento", "#E91E63", listOf("Streaming", "Clube de membros", "Jogo", "Outros (entretenimento)")),
            Triple("Moda e beleza", "#F5B400", listOf("Roupa", "Acessório", "Perfumaria", "Outros (moda e beleza)")),
            Triple("Saúde", "#00BFA5", listOf("Farmácia", "Consultas", "Exames", "Plano de saúde", "Academia", "Outros (saúde)")),
            Triple("Educação", "#1A2A80", listOf("Mensalidades", "Cursos", "Livros", "Material escolar", "Outros (educação)")),
            Triple("Presentes/doações", "#A0522D", listOf("Presentes", "Doações", "Outros (presentes/doações)")),
            Triple("Viagem", "#8DC21F", listOf("Passagens", "Hospedagem", "Passeios", "Outros (viagem)")),
            Triple("Outros tipos de gastos", "#78909C", listOf("Empréstimos a 3º", "Não categorizado"))
        )
        val GANHOS = listOf(
            "Salário" to "#00897B", "Benefícios" to "#B58500", "Renda extra" to "#1E88E5", "Rendimentos" to "#7B1E57",
            "Reembolso" to "#3F51B5", "Presentes recebidos" to "#A0522D", "Outros" to "#78909C"
        )
        val FORMAS = listOf(
            "Pix" to "#0B4F3C", "Crédito" to "#1E8A69", "Débito" to "#6CC2A1",
            "Transf Bancária" to "#B9E3D2", "Dinheiro" to "#45A685"
        )

        /** Quantos lançamentos um arquivo de banco tem (null se não abrir). */
        fun contar(f: File): Int? = try {
            SQLiteDatabase.openDatabase(f.path, null, SQLiteDatabase.OPEN_READONLY).use { d ->
                d.rawQuery("SELECT COUNT(*) FROM lancamentos", null).use { it.moveToFirst(); it.getInt(0) }
            }
        } catch (e: Exception) {
            null
        }

        /** O arquivo foi gravado por uma versão mais nova do app, com um banco que esta ainda não conhece? */
        fun maisNovo(f: File): Boolean = try {
            SQLiteDatabase.openDatabase(f.path, null, SQLiteDatabase.OPEN_READONLY).use { it.version > VERSAO }
        } catch (e: Exception) {
            false
        }

        /** Confere se um arquivo é um banco deste app (para restaurar). */
        fun valido(f: File): Boolean = try {
            SQLiteDatabase.openDatabase(f.path, null, SQLiteDatabase.OPEN_READONLY).use { d ->
                d.rawQuery("SELECT COUNT(*) FROM lancamentos", null).use { it.moveToFirst() }
            }
        } catch (e: Exception) {
            false
        }
    }
}

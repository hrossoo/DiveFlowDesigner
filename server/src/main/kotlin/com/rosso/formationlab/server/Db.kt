package com.rosso.formationlab.server

import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet

/** One SQLite file. Every call takes the same lock, which is plenty for a service this size. */
class Db(path: String) : AutoCloseable {
    private val conn: Connection = DriverManager.getConnection("jdbc:sqlite:$path")

    init {
        conn.createStatement().use { st ->
            st.execute("PRAGMA foreign_keys = ON")
            if (path != ":memory:") st.execute("PRAGMA journal_mode = WAL")
            SCHEMA.split(";").map { it.trim() }.filter { it.isNotEmpty() }.forEach { st.execute(it) }
        }
    }

    @Synchronized
    fun <T> query(sql: String, vararg args: Any?, row: (ResultSet) -> T): List<T> =
        conn.prepareStatement(sql).use { ps ->
            args.forEachIndexed { i, a -> ps.setObject(i + 1, a) }
            ps.executeQuery().use { rs -> buildList { while (rs.next()) add(row(rs)) } }
        }

    @Synchronized
    fun update(sql: String, vararg args: Any?): Int =
        conn.prepareStatement(sql).use { ps ->
            args.forEachIndexed { i, a -> ps.setObject(i + 1, a) }
            ps.executeUpdate()
        }

    /** Several changes that must all happen or none. */
    @Synchronized
    fun <T> transaction(block: () -> T): T {
        conn.autoCommit = false
        try {
            return block().also { conn.commit() }
        } catch (e: Throwable) {
            conn.rollback()
            throw e
        } finally {
            conn.autoCommit = true
        }
    }

    @Synchronized
    override fun close() = conn.close()

    private companion object {
        const val SCHEMA = """
            CREATE TABLE IF NOT EXISTS users (
                id TEXT PRIMARY KEY, google_sub TEXT NOT NULL UNIQUE, email TEXT NOT NULL, name TEXT NOT NULL, created INTEGER NOT NULL);
            CREATE TABLE IF NOT EXISTS sessions (
                token_hash TEXT PRIMARY KEY, user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE, expires INTEGER NOT NULL);
            CREATE TABLE IF NOT EXISTS jumps (
                id TEXT PRIMARY KEY, owner_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE, title TEXT NOT NULL,
                data TEXT NOT NULL, jumpers INTEGER NOT NULL, points INTEGER NOT NULL, visibility TEXT NOT NULL,
                created INTEGER NOT NULL, updated INTEGER NOT NULL);
            CREATE INDEX IF NOT EXISTS jumps_owner ON jumps(owner_id);
            CREATE INDEX IF NOT EXISTS jumps_public ON jumps(visibility, updated);
            CREATE TABLE IF NOT EXISTS jump_shares (
                jump_id TEXT NOT NULL REFERENCES jumps(id) ON DELETE CASCADE, email TEXT NOT NULL, PRIMARY KEY (jump_id, email));
            CREATE INDEX IF NOT EXISTS shares_email ON jump_shares(email);
            CREATE TABLE IF NOT EXISTS collections (
                id TEXT PRIMARY KEY, owner_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE, title TEXT NOT NULL,
                visibility TEXT NOT NULL, created INTEGER NOT NULL, updated INTEGER NOT NULL);
            CREATE TABLE IF NOT EXISTS collection_jumps (
                collection_id TEXT NOT NULL REFERENCES collections(id) ON DELETE CASCADE,
                jump_id TEXT NOT NULL REFERENCES jumps(id) ON DELETE CASCADE, position INTEGER NOT NULL,
                PRIMARY KEY (collection_id, jump_id))
        """
    }
}

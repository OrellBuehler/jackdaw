package ch.orellbuehler.jackdaw

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement

internal class CursorWindowDriver(
    private val driver: SqlDriver = SdkFixture.newDriver(),
) : SqlDriver by driver {
    override fun <R> executeQuery(
        identifier: Int?,
        sql: String,
        mapper: (SqlCursor) -> QueryResult<R>,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<R> = driver.executeQuery(identifier, sql, { mapper(CursorWindow(it)) }, parameters, binders)
}

private class CursorWindow(
    private val cursor: SqlCursor,
) : SqlCursor by cursor {
    private var rowBytes = 0

    override fun next(): QueryResult<Boolean> {
        rowBytes = 0
        return cursor.next()
    }

    override fun getString(index: Int): String? = cursor.getString(index)?.also { fit(it.encodeToByteArray().size) }

    override fun getBytes(index: Int): ByteArray? = cursor.getBytes(index)?.also { fit(it.size) }

    private fun fit(bytes: Int) {
        rowBytes += bytes
        check(rowBytes <= WINDOW_BYTES) { "Row too big to fit into CursorWindow" }
    }

    private companion object {
        const val WINDOW_BYTES = 2 * 1024 * 1024
    }
}

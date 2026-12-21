package com.bagelorb.dudepark.core.data

/**
 * Reads a table in pages of at most [chunkSize] rows, each query starting after the last `id` of the previous page (keyset
 * paging: no offset to skip, and the cost of a page doesn't grow). Only one page is held at a time. Rows are handed to [consume]
 * as models, in `id` order.
 */
internal suspend fun <Row, Model> readKeysetChunks(
    chunkSize: Int,
    idOf: (Row) -> Long,
    page: suspend (afterId: Long, limit: Int) -> List<Row>,
    toModel: (Row) -> Model,
    consume: suspend (List<Model>) -> Unit,
) {
    require(chunkSize > 0) { "chunkSize must be positive" }
    var afterId = Long.MIN_VALUE
    while (true) {
        val rows = page(afterId, chunkSize)
        if (rows.isEmpty()) return
        consume(rows.map(toModel))
        if (rows.size < chunkSize) return
        afterId = idOf(rows.last())
    }
}

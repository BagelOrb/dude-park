package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.model.Loc

/**
 * The segments of the blocks fitted before, for runs over a log that grows: a block with exactly the same locs and priors is not fitted
 * again. The segments of a block depend on nothing else, so the outcome is that of fitting every block. For one run at a time.
 */
class FittedBlocks {
    private data class Block(val locs: List<Loc>, val priors: SegmentationPriors)

    private val segments = mutableMapOf<Block, List<TrackSegment>>()

    /**
     * The segments of all [blocks], those of an unknown one by [fit]. Each is kept as soon as it is fitted, so an abandoned run leaves what
     * it finished; a run that gets to the end leaves only its own blocks.
     */
    internal fun segmentsOf(
        blocks: List<List<Loc>>,
        priors: SegmentationPriors,
        fit: (List<Loc>) -> List<TrackSegment>,
    ): List<TrackSegment> {
        val wanted = blocks.map { Block(it, priors) }
        val all = wanted.flatMap { block -> segments.getOrPut(block) { fit(block.locs) } }
        segments.keys.retainAll(wanted.toSet())
        return all
    }
}

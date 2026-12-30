package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.exits.ExitHistory
import com.bagelorb.dudepark.core.exits.PastExits

/** The past exits the test wants. */
class FakeExitHistory(var past: PastExits = PastExits(emptyList(), emptyList())) : ExitHistory {
    override suspend fun read() = past
}

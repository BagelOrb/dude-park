package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.backup.BackupCopy
import com.bagelorb.dudepark.core.backup.BackupEntries
import com.bagelorb.dudepark.core.backup.BackupState
import com.bagelorb.dudepark.core.backup.NewBackupEntry
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.time.Instant

/** In-memory stand-in for the MediaStore entries. [failWrites] makes every new entry's stream fail, like a full disk. */
class FakeBackupEntries : BackupEntries {
    val contents = mutableMapOf<String, ByteArrayOutputStream>()
    val createdNames = mutableListOf<String>()
    var failWrites = false

    override fun delete(uri: String) {
        contents.remove(uri)
    }

    override fun create(displayName: String): NewBackupEntry {
        createdNames += displayName
        val uri = "content://fake/${createdNames.size}"
        val buffer = ByteArrayOutputStream().also { contents[uri] = it }
        val stream = object : OutputStream() {
            override fun write(b: Int) {
                if (failWrites) throw java.io.IOException("disk full")
                buffer.write(b)
            }
        }
        return NewBackupEntry(uri, stream)
    }
}

class FakeBackupState(
    override var installId: String = "install-1",
    override var copies: List<BackupCopy> = emptyList(),
    override var lastBackupAt: Instant? = null,
) : BackupState {
    override fun addCopy(copy: BackupCopy, keep: (older: List<BackupCopy>) -> List<BackupCopy>): List<BackupCopy> {
        val older = copies
        copies = listOf(copy) + keep(older)
        return older - copies.toSet()
    }
}

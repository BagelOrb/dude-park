package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.backup.BackupCopy
import com.bagelorb.dudepark.core.backup.BackupEntries
import com.bagelorb.dudepark.core.backup.BackupKind
import com.bagelorb.dudepark.core.backup.BackupState
import com.bagelorb.dudepark.core.backup.NewBackupEntry
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.time.Instant

/**
 * In-memory stand-in for the MediaStore entries. [failWrites] makes every new entry's stream fail, like a full disk; [canDelete],
 * [failCompleting] and [knowsSizes] do so for the other steps.
 */
class FakeBackupEntries : BackupEntries {
    val contents = mutableMapOf<String, ByteArrayOutputStream>()
    val createdNames = mutableListOf<String>()
    val pending = mutableSetOf<String>()
    var failWrites = false
    var failCompleting = false
    var canDelete = true
    var knowsSizes = true

    override fun delete(uri: String) {
        if (!canDelete) return
        contents.remove(uri)
        pending -= uri
    }

    override fun complete(uri: String) {
        if (failCompleting) throw java.io.IOException("not completed")
        pending -= uri
    }

    override fun sizeOf(uri: String): Long? = contents[uri]?.size()?.toLong()?.takeIf { knowsSizes }

    override fun create(displayName: String): NewBackupEntry {
        createdNames += displayName
        val uri = "content://fake/${createdNames.size}"
        val buffer = ByteArrayOutputStream().also { contents[uri] = it }
        pending += uri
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
    copies: List<BackupCopy> = emptyList(),
    override var lastBackupAt: Instant? = null,
) : BackupState {
    /** Of both kinds. */
    var copies: List<BackupCopy> = copies
    override var smallContent: String? = null

    override fun copies(kind: BackupKind) = copies.filter { it.kind == kind }

    override fun addCopy(copy: BackupCopy, keep: (older: List<BackupCopy>) -> List<BackupCopy>): List<BackupCopy> {
        val older = copies(copy.kind)
        copies = listOf(copy) + keep(older) + (copies - older.toSet())
        return older.filter { dropped -> copies.none { it.uri == dropped.uri } }
    }
}

package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.backup.BackupEntries
import com.bagelorb.dudepark.core.backup.NewBackupEntry
import java.io.ByteArrayOutputStream
import java.io.OutputStream

/** In-memory stand-in for the MediaStore entries: [gone] entries can't be opened again, like deleted or foreign files. */
class FakeBackupEntries : BackupEntries {
    val contents = mutableMapOf<String, ByteArrayOutputStream>()
    val gone = mutableSetOf<String>()
    val createdNames = mutableListOf<String>()
    var openedForOverwrite = 0
        private set

    override fun openExisting(uri: String): OutputStream? {
        if (uri in gone || uri !in contents) return null
        openedForOverwrite++
        return ByteArrayOutputStream().also { contents[uri] = it }
    }

    override fun create(displayName: String): NewBackupEntry {
        createdNames += displayName
        val uri = "content://fake/${createdNames.size}"
        return NewBackupEntry(uri, ByteArrayOutputStream().also { contents[uri] = it })
    }
}

class FakeBackupState(override var installId: String = "install-1", override var fileUri: String? = null) : com.bagelorb.dudepark.core.backup.BackupState

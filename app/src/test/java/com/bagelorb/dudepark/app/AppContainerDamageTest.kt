package com.bagelorb.dudepark.app

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.testing.TestKind
import java.io.File
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** App start on a damaged database: the app's own is the one that is set aside, and the user will be told. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class) // the real one would build a second container on the same files
@Category(TestKind.Database::class)
class AppContainerDamageTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun aDamagedDatabaseIsKeptAndTold() = runBlocking {
        Room.databaseBuilder(context, DudeParkDatabase::class.java, DudeParkDatabase.FILE_NAME).build().run {
            locDao().getAll()
            close()
        }
        val file = context.getDatabasePath(DudeParkDatabase.FILE_NAME)
        val damaged = file.readBytes().also { it.fill(7, 0, 200) }
        file.writeBytes(damaged)

        val container = AppContainer(context)

        withTimeout(10_000) { container.backupState.damage.filterNotNull().first() }
        container.locRepository.observeCount().first() // once it answers, the new one is there
        assertArrayEquals(damaged, File(file.path + ".corrupt").readBytes())
    }
}

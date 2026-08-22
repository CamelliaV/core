package com.maxrave.data.dataStore

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.maxrave.domain.manager.DataStoreManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okio.Path.Companion.toPath
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals

class DataStoreManagerImplTest {
    @Test
    fun autoCheckForUpdatesDefaultsToOff() =
        runBlocking {
            val settingsFile = Files.createTempFile("simpmusic-settings", ".preferences_pb")
            Files.deleteIfExists(settingsFile)
            val store =
                PreferenceDataStoreFactory.createWithPath(
                    produceFile = { settingsFile.toString().toPath() },
                )
            val manager = DataStoreManagerImpl(store)

            assertEquals(DataStoreManager.FALSE, manager.autoCheckForUpdates.first())
        }
}

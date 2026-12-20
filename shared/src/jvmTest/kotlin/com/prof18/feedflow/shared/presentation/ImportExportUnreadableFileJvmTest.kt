package com.prof18.feedflow.shared.presentation

import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.Logger
import co.touchlab.kermit.Severity
import co.touchlab.kermit.StaticConfig
import com.prof18.feedflow.core.model.FeedImportExportState
import com.prof18.feedflow.core.model.ImportExportOperation
import com.prof18.feedflow.shared.domain.csv.CsvInput
import com.prof18.feedflow.shared.test.KoinTestBase
import com.prof18.feedflow.shared.test.TestDispatcherProvider.testDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.koin.core.module.Module
import org.koin.dsl.module
import org.koin.test.inject
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ImportExportUnreadableFileJvmTest : KoinTestBase() {
    private val logWriter = RecordingLogWriter()
    private val viewModel: ImportExportViewModel by inject()

    override fun getTestModules(): List<Module> = super.getTestModules() + module {
        single { Logger(StaticConfig(minSeverity = Severity.Verbose, logWriterList = listOf(logWriter))) }
    }

    @Test
    fun `importing a CSV path that does not exist shows an error without reporting it as an app error`() =
        runTest(testDispatcher) {
            val folder = createTempDirectory(prefix = "csv-import-").toFile().apply { deleteOnExit() }
            val missingFile = File(folder, "Downloads")

            viewModel.importArticles(CsvInput(missingFile))
            advanceUntilIdle()

            assertEquals(
                FeedImportExportState.Error(ImportExportOperation.ImportArticles),
                viewModel.importExportState.value,
            )
            assertTrue(logWriter.errors.isEmpty(), "Unexpected error logs: ${logWriter.errors}")
        }

    @Test
    fun `importing a folder instead of a CSV file shows an error without reporting it as an app error`() =
        runTest(testDispatcher) {
            val folder = createTempDirectory(prefix = "csv-import-").toFile().apply { deleteOnExit() }

            viewModel.importArticles(CsvInput(folder))
            advanceUntilIdle()

            assertEquals(
                FeedImportExportState.Error(ImportExportOperation.ImportArticles),
                viewModel.importExportState.value,
            )
            assertTrue(logWriter.errors.isEmpty(), "Unexpected error logs: ${logWriter.errors}")
        }
}

private class RecordingLogWriter : LogWriter() {
    val errors = mutableListOf<Throwable?>()

    override fun log(severity: Severity, message: String, tag: String, throwable: Throwable?) {
        if (severity >= Severity.Error) errors += throwable
    }
}

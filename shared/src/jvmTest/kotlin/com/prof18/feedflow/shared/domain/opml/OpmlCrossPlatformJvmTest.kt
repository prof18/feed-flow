package com.prof18.feedflow.shared.domain.opml

import com.prof18.feedflow.shared.test.TestDispatcherProvider
import com.prof18.feedflow.shared.test.createOpmlOutput

internal class OpmlCrossPlatformJvmTest : OpmlCrossPlatformTestBase(
    handler = OpmlFeedHandlerJvm(TestDispatcherProvider),
    ownFixture = DESKTOP_FIXTURE,
) {
    override suspend fun export(write: suspend (OpmlOutput) -> Unit): String {
        val output = createOpmlOutput()
        write(output)
        return output.file.readText()
    }
}

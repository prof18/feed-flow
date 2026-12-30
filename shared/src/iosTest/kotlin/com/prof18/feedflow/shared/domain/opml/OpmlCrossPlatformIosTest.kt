package com.prof18.feedflow.shared.domain.opml

import com.prof18.feedflow.shared.test.TestDispatcherProvider
import com.prof18.feedflow.shared.test.createOpmlOutput
import platform.Foundation.NSFileManager
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.stringWithContentsOfURL

internal class OpmlCrossPlatformIosTest : OpmlCrossPlatformTestBase(
    handler = OpmlFeedHandlerIos(TestDispatcherProvider),
    ownFixture = IOS_FIXTURE,
) {
    override suspend fun export(write: suspend (OpmlOutput) -> Unit): String {
        val output = createOpmlOutput()
        write(output)
        val text = NSString.stringWithContentsOfURL(output.url, NSUTF8StringEncoding, null)
        NSFileManager.defaultManager.removeItemAtURL(output.url, error = null)
        return requireNotNull(text)
    }
}

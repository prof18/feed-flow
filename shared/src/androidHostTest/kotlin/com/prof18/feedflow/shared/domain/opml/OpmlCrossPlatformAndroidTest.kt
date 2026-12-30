package com.prof18.feedflow.shared.domain.opml

import com.prof18.feedflow.shared.test.TestDispatcherProvider
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
internal class OpmlCrossPlatformAndroidTest : OpmlCrossPlatformTestBase(
    handler = OpmlFeedHandlerAndroid(TestDispatcherProvider),
    ownFixture = ANDROID_FIXTURE,
) {
    override suspend fun export(write: suspend (OpmlOutput) -> Unit): String {
        val stream = ByteArrayOutputStream()
        write(OpmlOutput { stream })
        return stream.toString(Charsets.UTF_8.name())
    }
}

package com.prof18.feedflow.shared.presentation

import app.cash.turbine.test
import com.prof18.feedflow.core.model.AccountConnectionUiState
import com.prof18.feedflow.core.model.NetworkFailure
import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.feedsync.test.di.getFeedSyncTestModules
import com.prof18.feedflow.feedsync.test.feedbin.configureFeedbinMocks
import com.prof18.feedflow.feedsync.test.greader.GReaderMockEngineBuilder
import com.prof18.feedflow.feedsync.test.greader.configureBazquxMocks
import com.prof18.feedflow.feedsync.test.greader.configureFreshRssMocks
import com.prof18.feedflow.feedsync.test.greader.configureMinifluxMocks
import com.prof18.feedflow.shared.presentation.model.ServerAccountError
import com.prof18.feedflow.shared.presentation.model.ServerLoginField
import com.prof18.feedflow.shared.test.KoinTestBase
import com.prof18.feedflow.shared.test.TestDispatcherProvider.testDispatcher
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.koin.core.module.Module
import org.koin.test.get
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.seconds

abstract class ServerAccountErrorTest : KoinTestBase() {

    protected abstract val loginPath: String
    protected abstract val firstSyncPath: String

    protected abstract fun modulesWithFailure(path: String, method: String, status: HttpStatusCode): List<Module>
    protected abstract fun createAccount(): TestAccount

    protected open val loginMethod = "POST"

    @Test
    fun `rejected credentials are reported as a login error on the credentials`() = runTest(testDispatcher) {
        getKoin().loadModules(modulesWithFailure(loginPath, loginMethod, HttpStatusCode.Unauthorized))
        val account = createAccount()

        account.errorState.test(timeout = 10.seconds) {
            account.login()

            assertEquals(
                ServerAccountError.Login(NetworkFailure.Unauthorised, ServerLoginField.Credentials),
                awaitItem(),
            )
        }
    }

    @Test
    fun `a failed first sync is reported as a sync error on a connected account`() = runTest(testDispatcher) {
        getKoin().loadModules(modulesWithFailure(firstSyncPath, "GET", HttpStatusCode.InternalServerError))
        val account = createAccount()

        account.errorState.test(timeout = 10.seconds) {
            account.login()

            assertIs<ServerAccountError.Sync>(awaitItem())
        }
        account.uiState.first { it is AccountConnectionUiState.Linked }
    }

    @Test
    fun `a second login is ignored while the first one runs`() = runTest(testDispatcher) {
        // Both calls arrive before the first login can finish
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        getKoin().loadModules(modulesWithFailure(loginPath, loginMethod, HttpStatusCode.Unauthorized))
        val account = createAccount()

        account.errorState.test(timeout = 10.seconds) {
            account.login()
            account.login()

            advanceUntilIdle()
            awaitItem()
            expectNoEvents()
        }
    }

    @Test
    fun `the form stays busy until the account is linked`() = assertLinkedWhenLoadingEnds(failingPath = NO_PATH)

    @Test
    fun `the form stays busy until the account is linked when the first sync fails`() =
        assertLinkedWhenLoadingEnds(failingPath = firstSyncPath)

    private fun assertLinkedWhenLoadingEnds(failingPath: String) = runTest(testDispatcher) {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        getKoin().loadModules(modulesWithFailure(failingPath, "GET", HttpStatusCode.InternalServerError))
        val account = createAccount()
        val statesWhenLoadingEnds = mutableListOf<AccountConnectionUiState>()
        backgroundScope.launch {
            account.loginLoading.dropWhile { !it }.filter { !it }.collect {
                statesWhenLoadingEnds += account.uiState.value
            }
        }

        account.login()
        advanceUntilIdle()

        assertIs<AccountConnectionUiState.Linked>(statesWhenLoadingEnds.single())
    }

    protected class TestAccount(
        val errorState: Flow<ServerAccountError>,
        val uiState: StateFlow<AccountConnectionUiState>,
        val loginLoading: StateFlow<Boolean>,
        val login: () -> Unit,
    )

    private companion object {
        const val NO_PATH = "/matches-no-request"
    }
}

abstract class GReaderAccountErrorTest(
    private val provider: SyncAccounts,
    private val baseUrl: String,
    private val configureMocks: GReaderMockEngineBuilder.() -> Unit,
) : ServerAccountErrorTest() {
    override val loginPath = "/accounts/ClientLogin"
    override val firstSyncPath = "/reader/api/0/subscription/list"

    override fun modulesWithFailure(path: String, method: String, status: HttpStatusCode): List<Module> =
        getFeedSyncTestModules(
            gReaderProvider = provider,
            gReaderBaseURL = baseUrl,
            gReaderConfig = {
                dispatcher = testDispatcher
                // The first matching response wins
                addMockResponse(urlPattern = path, method = method, statusCode = status, responseContent = "")
                configureMocks()
            },
        )
}

class FreshRssAccountErrorTest : GReaderAccountErrorTest(
    provider = SyncAccounts.FRESH_RSS,
    baseUrl = "https://freshrss.example.com/api/greader.php/",
    configureMocks = { configureFreshRssMocks() },
) {
    override fun createAccount(): TestAccount {
        val viewModel = get<FreshRssSyncViewModel>()
        return TestAccount(viewModel.errorState, viewModel.uiState, viewModel.loginLoading) {
            viewModel.login("user", "password", "https://freshrss.example.com/api/greader.php")
        }
    }
}

class MinifluxAccountErrorTest : GReaderAccountErrorTest(
    provider = SyncAccounts.MINIFLUX,
    baseUrl = "https://miniflux.example.com/",
    configureMocks = { configureMinifluxMocks() },
) {
    override fun createAccount(): TestAccount {
        val viewModel = get<MinifluxSyncViewModel>()
        return TestAccount(viewModel.errorState, viewModel.uiState, viewModel.loginLoading) {
            viewModel.login("user", "password", "https://miniflux.example.com")
        }
    }
}

class BazquxAccountErrorTest : GReaderAccountErrorTest(
    provider = SyncAccounts.BAZQUX,
    baseUrl = "https://bazqux.com/",
    configureMocks = { configureBazquxMocks() },
) {
    override fun createAccount(): TestAccount {
        val viewModel = get<BazquxSyncViewModel>()
        return TestAccount(viewModel.errorState, viewModel.uiState, viewModel.loginLoading) {
            viewModel.login("user", "password")
        }
    }
}

class FeedbinAccountErrorTest : ServerAccountErrorTest() {
    override val loginPath = "/v2/authentication.json"
    override val loginMethod = "GET"
    override val firstSyncPath = "/v2/subscriptions.json"

    override fun modulesWithFailure(path: String, method: String, status: HttpStatusCode): List<Module> =
        getFeedSyncTestModules(
            feedbinConfig = {
                dispatcher = testDispatcher
                configureFeedbinMocks()
                // The last matching response wins
                addMockResponse(urlPattern = path, method = method, statusCode = status, responseContent = "")
            },
        )

    override fun createAccount(): TestAccount {
        val viewModel = get<FeedbinSyncViewModel>()
        return TestAccount(viewModel.errorState, viewModel.uiState, viewModel.loginLoading) {
            viewModel.login("user", "password")
        }
    }
}

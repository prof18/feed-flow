package com.prof18.feedflow.desktop.purchases

import com.prof18.feedflow.core.utils.DispatcherProvider
import com.sun.jna.Callback
import com.sun.jna.Library
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Calls the Swift library built from `store-macos`. */
internal class RevenueCatPurchaseStore(
    private val libraryFile: File,
    private val apiKey: String,
    private val dispatcherProvider: DispatcherProvider,
) : PurchaseStore {

    private val startMutex = Mutex()
    private var library: NativeLibrary? = null

    // Native code crashes when it calls or returns from a collected callback. There are only a few per session, so
    // they are never removed.
    private val callbacks = ConcurrentHashMap.newKeySet<StoreReplyCallback>()

    override suspend fun start() {
        startedLibrary()
    }

    override suspend fun loadPackages(offeringId: String?): List<StorePackage> {
        val reply = request("feedflow_store_load", offeringId.orEmpty())
        return reply?.packages.orEmpty().map { StorePackage(id = it.id, title = it.title, price = it.price) }
    }

    override suspend fun buy(offeringId: String?, packageId: String): PurchaseResult =
        when (request("feedflow_store_buy", offeringId.orEmpty(), packageId)?.status) {
            "purchased" -> PurchaseResult.PURCHASED
            "pending" -> PurchaseResult.PENDING
            "cancelled" -> PurchaseResult.CANCELLED
            "unavailable" -> PurchaseResult.UNAVAILABLE
            else -> PurchaseResult.FAILED
        }

    private suspend fun request(function: String, vararg arguments: String): StoreReply? {
        val library = startedLibrary() ?: return null
        val reply = CompletableDeferred<String>()
        val callback = object : StoreReplyCallback {
            override fun invoke(json: Pointer) {
                reply.complete(json.getString(0, UTF_8))
            }
        }
        callbacks.add(callback)
        return try {
            withContext(dispatcherProvider.io) {
                library.getFunction(function).invokeVoid(arrayOf(*arguments, callback))
            }
            json.decodeFromString<StoreReply>(reply.await())
        } catch (e: UnsatisfiedLinkError) {
            System.err.println("The purchase library has no $function: ${e.message}")
            null
        } catch (_: SerializationException) {
            null
        }
    }

    private suspend fun startedLibrary(): NativeLibrary? = withContext(dispatcherProvider.io) {
        startMutex.withLock {
            library ?: try {
                NativeLibrary.getInstance(libraryFile.absolutePath, mapOf(Library.OPTION_STRING_ENCODING to UTF_8))
                    .also { it.getFunction("feedflow_store_start").invokeVoid(arrayOf(apiKey)) }
                    .also { library = it }
            } catch (e: UnsatisfiedLinkError) {
                System.err.println("Failed to load the purchase library: ${e.message}")
                null
            }
        }
    }

    private interface StoreReplyCallback : Callback {
        fun invoke(json: Pointer)
    }

    @Serializable
    private data class StoreReply(val status: String, val packages: List<Package> = emptyList())

    @Serializable
    private data class Package(val id: String, val title: String, val price: String)

    private companion object {
        const val UTF_8 = "UTF-8"
        val json = Json { ignoreUnknownKeys = true }
    }
}

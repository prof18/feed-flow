#if !DEBUG
    import FirebaseCrashlytics

    @MainActor private var reportedObjects: Set<String> = []
#endif

/// Called when a view reads a shared object that no view above it injected.
@MainActor
func reportMissingEnvironmentObject(_ name: String) {
    #if DEBUG
        assertionFailure("\(name) is missing from the environment: inject it where this screen is presented")
    #else
        guard reportedObjects.insert(name).inserted else { return }
        Crashlytics.crashlytics().record(error: NSError(domain: "MissingEnvironmentObject.\(name)", code: 0))
    #endif
}

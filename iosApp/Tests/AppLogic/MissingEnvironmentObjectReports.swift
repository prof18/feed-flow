@MainActor
enum MissingEnvironmentObjectReports {
    /// A set, because SwiftUI can read a key path more than once per render, and the app reports each type once.
    static var names: Set<String> = []
}

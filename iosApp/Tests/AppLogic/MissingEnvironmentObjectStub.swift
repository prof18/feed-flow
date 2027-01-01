/// Stands in for the app's report, whose debug assertion would end the test run.
@MainActor
func reportMissingEnvironmentObject(_ name: String) {
    MissingEnvironmentObjectReports.names.insert(name)
}

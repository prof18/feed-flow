extension WebContent {
    func applyTheme(_ colors: ReaderThemeColors) {
        let script = """
            document.documentElement.style.setProperty("--reader-text", "\(colors.textColor)");
            document.documentElement.style.setProperty("--reader-link", "\(colors.linkColor)");
            document.documentElement.style.setProperty("--reader-bg", "\(colors.backgroundColor)");
            document.documentElement.style.setProperty("--reader-border", "\(colors.borderColor)");
        """
        evaluateJavaScript(script)
    }

    /// Runs the script now and again every time the page becomes ready.
    func applyStateUpdate(_ script: String?) {
        onContentReady = { [weak self] in
            if let script {
                self?.evaluateJavaScript(script)
            }
        }
        if let script {
            evaluateJavaScript(script)
        }
    }
}

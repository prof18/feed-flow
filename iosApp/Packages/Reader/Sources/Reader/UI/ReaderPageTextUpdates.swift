/// Applies a text setting to the page the reader web view has loaded.
struct ReaderPageTextUpdates {
    let fontSize: (Double) -> Void
    let lineHeight: (Double) -> Void
    let titleFontSize: (Double) -> Void
    let fontFamily: (_ bodyFontId: String, _ headlineFontId: String) -> Void
}

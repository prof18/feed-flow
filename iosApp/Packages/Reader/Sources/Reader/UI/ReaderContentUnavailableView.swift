import SwiftUI

struct ReaderContentUnavailableView: View {
    let strings: ReaderViewStrings

    var body: some View {
        VStack(spacing: 8) {
            Text(strings.contentUnavailableTitle)
                .font(.headline)
                .multilineTextAlignment(.center)

            Text(strings.contentUnavailableMessage)
                .font(.body)
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)
        }
        .padding(.horizontal, 24)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}

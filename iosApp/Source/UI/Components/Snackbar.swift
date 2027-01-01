//
//  Snackbar.swift
//  FeedFlow
//
//  Created by Marco Gomiero on 29/03/23.
//  Copyright © 2023 FeedFlow. All rights reserved.
//

import SwiftUI

struct Snackbar: View {
    let message: SnackbarData
    let isExiting: Bool
    let onDismiss: () -> Void

    @State private var dismissDirection: SnackbarDismissDirection = .vertical
    @State private var snackbarSize = CGSize.zero

    var body: some View {
        VStack(alignment: .trailing, spacing: 0) {
            HStack(spacing: Spacing.medium) {
                VStack(alignment: .leading, spacing: Spacing.xsmall) {
                    Text(message.title)
                        .font(.system(.body, design: .rounded, weight: .semibold))
                        .foregroundStyle(.primary)
                        .fixedSize(horizontal: false, vertical: true)

                    if let subtitle = message.subtitle {
                        Text(subtitle)
                            .font(.system(.footnote, design: .rounded))
                            .foregroundStyle(.secondary)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                }

                Spacer(minLength: Spacing.small)

                if let action = message.action, !action.isOnNewLine {
                    actionButton(action)
                }
            }

            if let action = message.action, action.isOnNewLine {
                actionButton(action)
            }
        }
        .padding(.vertical, message.action == nil ? Spacing.medium : Spacing.small)
        .padding(.leading, Spacing.medium)
        .padding(.trailing, message.action == nil ? Spacing.medium : Spacing.small)
        .modifier(SnackbarBackground())
        .transition(AnyTransition.move(edge: .bottom).combined(with: .opacity))
        .gesture(
            DragGesture()
                .onEnded { value in
                    let horizontalDismissThreshold: CGFloat = 40
                    let horizontalSwipe = abs(value.translation.width) > horizontalDismissThreshold &&
                        abs(value.translation.width) > abs(value.translation.height)

                    if horizontalSwipe, !isExiting {
                        let direction: CGFloat = value.translation.width >= 0 ? 1 : -1
                        withAnimation {
                            dismissDirection = .horizontal(direction: direction)
                            onDismiss()
                        }
                    }
                }
        )
        .onGeometryChange(for: CGSize.self) { proxy in
            proxy.size
        } action: { newSize in
            if snackbarSize != newSize {
                snackbarSize = newSize
            }
        }
        .padding(.bottom, Spacing.regular)
        .zIndex(100)
        .opacity(isExiting ? 0 : 1)
        .allowsHitTesting(!isExiting)
        .accessibilityElement(children: message.action == nil ? .combine : .contain)
        .accessibilityHidden(isExiting)
        .accessibilityIdentifier(SnackbarAccessibilityIdentifiers.banner)
        .offset(isExiting ? hiddenOffset : .zero)
        .padding(.horizontal, Spacing.medium)
    }

    private func actionButton(_ action: SnackbarAction) -> some View {
        Button {
            action.handler()
            onDismiss()
        } label: {
            Text(action.label)
                .font(.system(.body, design: .rounded, weight: .semibold))
                .foregroundStyle(Color.accentColor)
                .padding(.horizontal, Spacing.small)
                .frame(minHeight: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier(action.accessibilityIdentifier ?? SnackbarAccessibilityIdentifiers.action)
    }

    private var hiddenOffset: CGSize {
        switch dismissDirection {
        case let .horizontal(direction):
            return CGSize(width: direction * (snackbarSize.width + Spacing.medium), height: 0)
        case .vertical:
            return CGSize(width: 0, height: snackbarSize.height + Spacing.regular)
        }
    }
}

private enum SnackbarDismissDirection {
    case horizontal(direction: CGFloat)
    case vertical
}
